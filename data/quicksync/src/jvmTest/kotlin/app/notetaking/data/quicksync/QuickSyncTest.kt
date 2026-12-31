package app.notetaking.data.quicksync

import app.notetaking.application.*
import app.notetaking.data.files.HashedFiles
import app.notetaking.data.storage.JdbcConnections
import app.notetaking.data.storage.StoreFiles
import app.notetaking.domain.edit.Edits
import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.model.*
import app.notetaking.testkit.stroke
import kotlinx.coroutines.*
import java.io.File
import java.net.*
import java.nio.file.Files
import java.util.concurrent.Executors
import kotlin.concurrent.thread
import kotlin.random.Random
import kotlin.test.*

/** A wire between the two devices that can be cut, slowed down, changed and recorded. */
class Wire(private val to: () -> Int) : AutoCloseable {
    private val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress()); val port = server.localPort; private val open = java.util.concurrent.ConcurrentLinkedQueue<Socket>()
    @Volatile var blocked = false; @Volatile var change: (Boolean, ByteArray) -> ByteArray = { _, b -> b }; val firstUp = java.io.ByteArrayOutputStream(); @Volatile var count = 0
    init { thread(isDaemon = true) { while (!server.isClosed) { val a = try { server.accept() } catch (e: SocketException) { break }; if (blocked) { a.close(); continue }; val b = try { Socket(InetAddress.getLoopbackAddress(), to()) } catch (e: java.io.IOException) { a.close(); continue }; open += a; open += b; val record = count++ == 0; pump(a, b, true, record); pump(b, a, false, false) } } }
    private fun pump(a: Socket, b: Socket, up: Boolean, record: Boolean) = thread(isDaemon = true) { val x = ByteArray(8192); try { while (true) { val n = a.getInputStream().read(x); if (n < 0) break; val d = change(up, x.copyOf(n)); if (record) firstUp.write(d); b.getOutputStream().write(d); b.getOutputStream().flush() } } catch (e: java.io.IOException) { /* cut */ }; a.close(); b.close() }
    fun cut() { while (true) (open.poll() ?: break).close() }
    override fun close() { server.close(); cut() }
}

class QuickSyncTest {
    private val folder = Files.createTempDirectory("quick").toFile(); private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob()); private val errors = java.util.concurrent.ConcurrentLinkedQueue<Throwable>(); private val closing = ArrayList<() -> Unit>()
    private fun freePort(): Int { while (true) try { return ServerSocket(Random.nextInt(15_000, 30_000)).use { it.localPort } } catch (e: BindException) { continue } }
    private inner class Device(val name: String, listens: Boolean, val port: Int, val secrets: MemorySecrets = MemorySecrets(), find: (ByteArray) -> InetSocketAddress? = { null }) {
        private val one = Executors.newSingleThreadExecutor().asCoroutineDispatcher(); private val two = Executors.newSingleThreadExecutor().asCoroutineDispatcher(); private val home = File(folder, "$name-${closing.size}")
        val store = StoreFiles(home, ::JdbcConnections, one, two, System::currentTimeMillis).open().store; val files = HashedFiles(File(home, "files"), Dispatchers.IO); val prefs = Prefs(store); val arrived = ArrayList<String>()
        val quick = DirectSync(store, files, secrets, prefs, scope, listens, name, File(home, "tmp").path, { arrived += it }, { errors += it }, port, find, freePort(), 300)
        init { closing += { runBlocking { store.close() }; one.close(); two.close() } }
        suspend fun on() { prefs.update { it.copy(quickSync = true) }; quick.start(); quick.inUse(true) }
        fun ids(page: Id = "p") = runBlocking { store.objects(page).filter { it.isShown }.map { it.id }.toSet() }
        fun picture() = runBlocking { store.pages("n").joinToString { "${it.id} ${it.rect} ${it.isBinned}" } + store.pages("n").flatMap { store.objects(it.id) }.filter { it.isShown }.sortedBy { it.id }.joinToString { "${it.id} ${it.transform} ${it.erased}" } }
    }
    private val note = listOf(nodeDraft("n", Change.NodeCreate(NodeType.Note, null, "Note")), Draft("n", "p", "p", Change.PageCreate("i", PageType.Custom, Edits.firstRect(PageType.Custom))))
    private fun line(id: Id, y: Int) = Draft("n", "p", id, Change.ObjectAdd(y.toLong(), stroke(0, y, 40, 5000, y, 40)))
    private suspend fun until(what: String, ms: Long = 15_000, ok: () -> Boolean) { val end = System.currentTimeMillis() + ms; while (!ok()) { if (System.currentTimeMillis() > end) fail("Waited too long for: $what. $errors"); delay(5) } }
    private fun test(run: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(90_000) { run() }; assertEquals(emptyList(), errors.toList()) }
    @AfterTest fun clean() { scope.cancel(); Thread.sleep(100); closing.forEach { it() }; folder.deleteRecursively() }

    /** Two paired devices that both have the note. */
    private suspend fun pair(wire: Wire? = null, port: Int = freePort()): Pair<Device, Device> {
        val tablet = Device("Tablet", true, port); val laptop = Device("Laptop", false, freePort()) { InetSocketAddress("127.0.0.1", wire?.port ?: port) }
        laptop.store.merge(tablet.store.commit(note)); tablet.quick.start(); laptop.quick.start(); tablet.quick.inUse(true); laptop.quick.inUse(true)
        val code = laptop.quick.newCode(); assertTrue(tablet.quick.enter(code)); until("connected") { tablet.quick.state.value is QuickState.Connected && laptop.quick.state.value is QuickState.Connected }; return tablet to laptop
    }

    /** Every code is a different picture. A few of them could not be read from a photo. */
    @Test fun `QS-7 every code can be read from its picture, also turned, small or large`() {
        val r = Random(7); val signs = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"; val bad = ArrayList<String>()
        for (s in listOf(3, 5, 7, 12)) for (turn in 0..3) repeat(150) {
            val code = String(CharArray(24) { signs[r.nextInt(signs.length)] }); val squares = PairCode.draw(PairCode.inQr(code)); val n = squares.size * s + 80
            val photo = IntArray(n * n) { i -> val a = i / n; val b = i % n; val (x, y) = when (turn) { 0 -> b to a; 1 -> a to n - 1 - b; 2 -> n - 1 - b to n - 1 - a; else -> n - 1 - a to b }; if (squares.getOrNull((y - 40).floorDiv(s))?.getOrNull((x - 40).floorDiv(s)) == true) 0xFF303038.toInt() else 0xFFD8D4C8.toInt() }
            if (PairCode.read(n, n, photo) != PairCode.inQr(code)) bad += "size $s turned $turn"
        }
        assertEquals(emptyMap(), bad.groupingBy { it }.eachCount())
    }

    /** The tablet's side of the search, with a socket that does what the test wants before it sends. */
    private fun answering(before: DatagramSocket.() -> Unit, block: (InetSocketAddress, DatagramSocket) -> Unit): Throwable? {
        val s = object : DatagramSocket(0, InetAddress.getLoopbackAddress()) { override fun send(p: DatagramPacket) { before(); super.send(p) } }; var error: Throwable? = null
        val t = kotlin.concurrent.thread { try { Finder.answer(s, 1234) { listOf(Peer("l", "Laptop", key)) } } catch (e: Throwable) { error = e } }
        try { block(InetSocketAddress(InetAddress.getLoopbackAddress(), s.localPort), s) } finally { s.close(); t.join(5000) }; assertFalse(t.isAlive); return error
    }
    private val key = PairCode.key(PairCode.create())

    @Test fun `QS-8 stopping while the tablet answers a search is no error`() { assertNull(answering({ close() }) { at, _ -> assertNull(Finder.find(key, 300, listOf(at))) }) }

    @Test fun `QS-8 an answer that the network does not take is no error, and the next one arrives`() {
        var tries = 0; assertNull(answering({ if (tries++ == 0) throw java.io.IOException("Network is unreachable") }) { at, _ -> assertEquals(1234, Finder.find(key, 3000, listOf(at))?.port) }); assertEquals(2, tries)
    }

    @Test fun `QS-7 pairing with the picture of the code, and removing a device`() = test {
        val port = freePort(); val tablet = Device("Tablet", true, port); val laptop = Device("Laptop", false, port) { InetSocketAddress("127.0.0.1", port) }
        for (d in listOf(tablet, laptop)) { d.quick.start(); d.quick.inUse(true) }
        val code = laptop.quick.newCode(); assertEquals(29, code.length); val squares = laptop.quick.picture(code)
        // A photo: larger, with a border, a bit grey, turned to its side.
        val s = 7; val n = squares.size * s + 80; val photo = Pixels(n, n, IntArray(n * n) { i -> val x = (i / n - 40).floorDiv(s); val y = (n - 1 - i % n - 40).floorDiv(s); if (squares.getOrNull(y)?.getOrNull(x) == true) 0xFF303038.toInt() else 0xFFD8D4C8.toInt() })
        val read = tablet.quick.read(photo); assertEquals(PairCode.parse(code), read); assertNull(tablet.quick.read(Pixels(50, 50, IntArray(2500) { -1 })))
        assertFalse(tablet.quick.enter("1234")); assertTrue(tablet.quick.enter(read!!)); until("connected") { laptop.quick.state.value == QuickState.Connected("Tablet") && tablet.quick.state.value == QuickState.Connected("Laptop") }
        assertEquals("Tablet", laptop.quick.peers.value.single().name); assertEquals("Laptop", tablet.quick.peers.value.single().name); assertTrue(laptop.prefs.settings.value.quickSync); laptop.quick.stopPairing()
        // After a restart they find each other without pairing.
        laptop.quick.inUse(false); until("apart") { tablet.quick.state.value !is QuickState.Connected }; laptop.quick.inUse(true); until("again") { laptop.quick.state.value is QuickState.Connected }
        tablet.quick.remove(tablet.quick.peers.value.single().id); assertEquals(emptyList(), tablet.quick.peers.value); until("not connected") { laptop.quick.state.value == QuickState.Unreachable }; delay(500); assertTrue(laptop.quick.state.value !is QuickState.Connected)
        assertEquals("ABCD-EFGH", PairCode.pretty("ABCDEFGH")); assertEquals("0123456789ABCDEFGH111100", PairCode.parse("notes1:o123 4567-89ab-cdef gh iLl1OO"))
    }

    @Test fun `QS-3 QS-5 finished strokes, pictures and pages arrive in under a second`() = test {
        val (tablet, laptop) = pair(); tablet.quick.opened("n"); laptop.quick.opened("n"); delay(300)
        val t0 = System.nanoTime(); tablet.store.commit(listOf(line("a", 100))); until("the stroke", 1000) { "a" in laptop.ids() }; laptop.store.commit(listOf(line("b", 200))); until("the other way", 1000) { "b" in tablet.ids() }; println("RESULT two strokes: ${(System.nanoTime() - t0) / 1_000_000} ms")
        val t1 = System.nanoTime(); repeat(200) { tablet.store.commit(listOf(line("s$it", 300 + it * 10))) }; val t2 = System.nanoTime(); until("200 strokes") { laptop.ids().size == 202 }; println("RESULT 200 strokes: ${(System.nanoTime() - t1) / 1_000_000} ms, writing alone ${(t2 - t1) / 1_000_000} ms")
        val pic = File(folder, "pic").apply { writeBytes(Random(1).nextBytes(3_000_000)) }; val ref = tablet.files.add(pic.path, "png")
        tablet.store.commit(listOf(Draft("n", "p", "i", Change.ObjectAdd(9, Content(image = Image(ref, IntRect(0, 0, 3000, 2000))))), Draft("n", "p2", "p2", Change.PageCreate("j", PageType.A4, Edits.firstRect(PageType.A4))))); tablet.store.commit(listOf(line("after", 50)))
        until("the picture") { laptop.files.path(ref.hash) != null }; assertContentEquals(pic.readBytes(), File(laptop.files.path(ref.hash)!!).readBytes()); until("told") { laptop.arrived == listOf(ref.hash) }; until("all") { "after" in laptop.ids() }
        tablet.store.commit(listOf(Edits.delete(tablet.store.objects("p").first { it.id == "a" }))); until("deleted") { "a" !in laptop.ids() }; assertEquals(tablet.picture(), laptop.picture()); assertTrue(laptop.store.history("n").any { it.reason == HistoryPoint.Reason.BeforeSync })
    }

    @Test fun `QS-3 QS-4 what was written before connecting is compared, and other things wait for OneDrive`() = test {
        val (tablet, laptop) = pair(); tablet.quick.inUse(false); until("apart") { laptop.quick.state.value !is QuickState.Connected }
        repeat(30) { tablet.store.commit(listOf(line("t$it", 100 + it))); laptop.store.commit(listOf(line("l$it", 1000 + it))) }; val hidden = tablet.store.commit(listOf(nodeDraft("m", Change.NodeCreate(NodeType.Note, null, "Only here")), Draft("m", "mp", "mp", Change.PageCreate("i", PageType.A4, Edits.firstRect(PageType.A4))))); tablet.store.commit(listOf(nodeDraft("n", Change.NodeName("New name"))))
        tablet.quick.opened("n"); laptop.quick.opened("n"); tablet.quick.inUse(true); until("the same") { laptop.ids().size == 60 && tablet.ids().size == 60 }
        // The new note, its page and the name go through OneDrive only.
        tablet.quick.opened("m"); tablet.store.commit(listOf(Draft("m", "mp", "x", Change.ObjectAdd(1, stroke(0, 0, 40, 100, 0, 40))))); delay(400); assertNull(laptop.store.library.value.all["m"]); assertEquals("Note", laptop.store.library.value.all["n"]!!.name); assertNull(laptop.store.page("mp"))
        // Later everything arrives once more through OneDrive. It counts once.
        val before = laptop.picture(); laptop.store.merge(tablet.store.ownOps(1, 100_000)); assertEquals(before, laptop.picture()); assertEquals("New name", laptop.store.library.value.all["n"]!!.name); assertFalse(laptop.store.seen.hasGaps); assertTrue(hidden.isNotEmpty())
    }

    @Test fun `QS-8 lost connections and restarts lose nothing, and being unreachable is said quietly`() = test {
        val port = freePort(); Wire { port }.use { wire ->
            val (tablet, laptop) = pair(wire, port); tablet.quick.opened("n"); laptop.quick.opened("n"); val rnd = Random(4)
            repeat(60) { i -> val d = if (rnd.nextBoolean()) tablet else laptop; d.store.commit(listOf(line("x$i", 100 + i * 20))); if (rnd.nextInt(6) == 0) wire.cut(); if (rnd.nextInt(15) == 0) { d.quick.inUse(false); d.quick.inUse(true) }; delay(rnd.nextLong(0, 60)) }
            until("the same in the end") { tablet.ids().size == 60 && laptop.ids().size == 60 }; assertEquals(tablet.picture(), laptop.picture())
            wire.blocked = true; wire.cut(); until("unreachable") { laptop.quick.state.value == QuickState.Unreachable }; laptop.store.commit(listOf(line("later", 9))); wire.blocked = false; until("again") { "later" in tablet.ids() }
        }
    }

    @Test fun `QS-7 nobody else can read, change or repeat anything`() = test {
        val port = freePort(); Wire { port }.use { wire ->
            val seen = java.io.ByteArrayOutputStream(); wire.change = { _, b -> synchronized(seen) { seen.write(b) }; b }
            val (tablet, laptop) = pair(wire, port); tablet.quick.opened("n"); laptop.quick.opened("n"); laptop.store.commit(listOf(Draft("n", "p", "t", Change.ObjectAdd(1, app.notetaking.testkit.textBox(100, 100, "MySecretWords"))))); until("the text") { "t" in tablet.ids() }
            assertFalse(String(seen.toByteArray(), Charsets.ISO_8859_1).contains("MySecretWords"))
            // The recorded connection is played to the tablet again: it answers the greeting, but takes nothing.
            laptop.quick.inUse(false); val before = tablet.store.seen.devices.toString(); val before2 = tablet.picture(); Socket("127.0.0.1", port).use { s -> s.getOutputStream().write(wire.firstUp.toByteArray()); s.getOutputStream().flush(); s.soTimeout = 3000; val answer = s.getInputStream().readAllBytes(); assertTrue(answer.size < 400) }; assertEquals(before, tablet.store.seen.devices.toString()); assertEquals(before2, tablet.picture())
            // A stranger gets no answer at all.
            Socket("127.0.0.1", port).use { s -> s.soTimeout = 3000; assertNull(SecureChannel.connect(s, PairCode.key(PairCode.create()))) }
            // One changed bit ends the connection, and nothing wrong gets in.
            laptop.quick.inUse(true); until("connected") { laptop.quick.state.value is QuickState.Connected }; delay(200); wire.change = { up, b -> if (up && b.size > 50) b.also { it[b.size - 3] = (it[b.size - 3].toInt() xor 1).toByte() } else b }
            laptop.store.commit(listOf(line("bad", 700))); delay(800); assertFalse("bad" in tablet.ids()); wire.change = { _, b -> b }; until("sent again") { "bad" in tablet.ids() }; assertEquals(tablet.picture(), laptop.picture())
        }
    }

    @Test fun `QS-1 the laptop finds the tablet in the network, and only its own`() {
        val key = PairCode.key(PairCode.create()); val s = DatagramSocket(0, InetAddress.getLoopbackAddress()); val t = thread { Finder.answer(s, 1234) { listOf(Peer("a", "A", key)) } }; val at = listOf(InetSocketAddress("127.0.0.1", s.localPort))
        assertEquals(1234, Finder.find(key, 2000, at)!!.port); assertNull(Finder.find(PairCode.key(PairCode.create()), 500, at)); s.close(); t.join(2000); assertFalse(t.isAlive); assertNull(Finder.find(key, 300, at))
    }
}
