package app.notetaking.data.onedrive

import app.notetaking.application.*
import app.notetaking.data.files.HashedFiles
import app.notetaking.data.onedrive.FakeGraph.Trouble
import app.notetaking.domain.model.*
import app.notetaking.testkit.*
import io.ktor.client.*
import io.ktor.client.engine.java.*
import kotlinx.coroutines.*
import java.io.File
import java.nio.file.Files
import kotlin.random.Random
import kotlin.test.*

/** HTTP/1.1, because the small server of Java does not understand the offer to switch to HTTP/2. */
fun client() = HttpClient(Java) { engine { protocolVersion = java.net.http.HttpClient.Version.HTTP_1_1 } }

class TestAccount(private val g: FakeGraph) : Account {
    var known = "token-1"; var signedOut = false
    override suspend fun token(fresh: Boolean): String? { if (fresh) known = g.token; return if (signedOut) null else known }
    override suspend fun signIn() = Unit
    override suspend fun signOut() { signedOut = true }
}

/** The real HTTP client against a server that misbehaves. */
class GraphTest {
    private val folder = Files.createTempDirectory("graph").toFile(); private val g = FakeGraph(); private val account = TestAccount(g); private val secrets = MemorySecrets()
    private val graph = Graph(::client, account, secrets, Dispatchers.IO, g.base, silenceMs = 1500)
    @AfterTest fun clean() { g.close(); folder.deleteRecursively() }
    private fun test(run: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(60_000) { run() } }
    private fun file(size: Int) = File(folder, "f$size").also { it.writeBytes(Random(size).nextBytes(size)) }

    @Test fun `SYNC-1 listing, reading, writing and deleting, with several pages of names`() = test {
        assertEquals(emptyList(), graph.list("v1/ops")); assertNull(graph.read("v1/x.bin"))
        g.pageSize = 3; repeat(10) { graph.write("v1/ops/d $it+ü/a.bin", byteArrayOf(it.toByte())) }
        assertEquals(List(10) { "d $it+ü" }.toSet(), graph.list("v1/ops").map { it.name }.toSet()); assertTrue(graph.list("v1/ops").all { it.isFolder })
        assertContentEquals(byteArrayOf(4), graph.read("v1/ops/d 4+ü/a.bin")); graph.delete("v1/ops/d 4+ü/a.bin"); graph.delete("v1/ops/d 4+ü/a.bin"); assertNull(graph.read("v1/ops/d 4+ü/a.bin"))
    }

    @Test fun `SYNC-6 a file that exists is never replaced by accident`() = test {
        graph.write("a", byteArrayOf(1)); graph.write("a", byteArrayOf(2)); assertContentEquals(byteArrayOf(1), graph.read("a"))
        graph.write("a", byteArrayOf(3), true); assertContentEquals(byteArrayOf(3), graph.read("a"))
    }

    @Test fun `SYNC-8 a connection that went silent is given up soon, and the next try works`() = test {
        graph.write("v1/a", ByteArray(5000)); g.trouble = { Trouble.Silent }; val start = System.nanoTime()
        for (ask in listOf<suspend () -> Unit>({ graph.list("v1") }, { graph.read("v1/a") }, { graph.write("v1/b", byteArrayOf(1)) }, { graph.upload("v1/big", file(5_000_000).path) }, { graph.download("v1/a", File(folder, "d").path) })) assertFailsWith<RemoteProblem.Offline> { ask() }
        val ms = (System.nanoTime() - start) / 1_000_000; assertTrue(ms < 5 * 4000, "Took $ms ms"); g.trouble = { null }; assertEquals(listOf("a"), graph.list("v1").map { it.name })
    }

    @Test fun `SYNC-8 ORG-1 a new folder reaches the other device although the connection went silent in between`() = test {
        val scope = CoroutineScope(Dispatchers.Default + Job()); var now = 1_800_000_000_000
        try {
            fun device(n: String) = SyncDevice(n, Graph(::client, account, MemorySecrets(), Dispatchers.IO, g.base, silenceMs = 1500), scope, { now })
            val laptop = device("laptop"); val tablet = device("tablet"); laptop.sync(); tablet.sync()
            laptop.d.act(nodeDraft("f", Change.NodeCreate(NodeType.Folder, null, "New", "blue"))); g.trouble = { if (it.startsWith("PUT")) Trouble.Silent else null }
            // The automatic sync hangs, and the user presses "Sync all" meanwhile.
            val first = async { laptop.sync() }; delay(300); g.trouble = { null }; val pressed = async { laptop.sync() }
            assertEquals(SyncState.Offline, first.await().state); assertIs<SyncState.UpToDate>(pressed.await().state); tablet.sync(); assertEquals("New", tablet.d.nodes().singleOrNull { it.id == "f" }?.name)
        } finally { scope.cancel() }
    }

    @Test fun `SYNC-9 pressing the button cuts off a sync that is stuck, and works at once when OneDrive answers again`() = test {
        val scope = CoroutineScope(Dispatchers.Default + Job()); val s = SyncDevice("s", Graph(::client, account, MemorySecrets(), Dispatchers.IO, g.base, silenceMs = 40_000), scope, { 1_800_000_000_000 })
        try {
            // Also when the stuck one has only just begun.
            for (before in listOf(4500L, 200L)) {
                g.trouble = { Trouble.Silent }; val stuck = async { s.sync() }; delay(before); g.trouble = { null }; val start = System.nanoTime()
                assertIs<SyncState.UpToDate>(s.sync().state); assertTrue((System.nanoTime() - start) / 1e9 < 6, "Took ${(System.nanoTime() - start) / 1e9} s"); assertEquals(SyncState.Offline, stuck.await().state)
            }
        } finally { scope.cancel() }
    }

    @Test fun `SYNC-8 a slow connection that still moves is not given up`() = test {
        val b = Random(1).nextBytes(8000); graph.write("v1/slow", b); g.trouble = { if ("content" in it || it.startsWith("GET /download")) Trouble.Drip(8, 400) else null }
        assertContentEquals(b, graph.read("v1/slow")); assertTrue(graph.download("v1/slow", File(folder, "s").path)); assertContentEquals(b, File(folder, "s").readBytes())
    }

    @Test fun `SYNC-7 a large upload continues where it stopped, also after the app was closed`() = test {
        val f = file(20_000_000); var parts = 0
        g.trouble = { if (it.startsWith("PUT /upload") && ++parts == 2) Trouble.CutBefore else null }
        assertFailsWith<RemoteProblem.Offline> { graph.upload("v1/files/big", f.path) }
        // A new app with the same secrets.
        var from = -1L; Graph(::client, account, secrets, Dispatchers.IO, g.base).upload("v1/files/big", f.path) { if (from < 0) from = it }
        assertEquals(Graph.CHUNK.toLong(), from); assertContentEquals(f.readBytes(), g.files["v1/files/big"]); assertNull(secrets.get(SecretNames.UPLOADS))
        assertEquals(1, g.log.count { "createUploadSession" in it })
    }

    @Test fun `SYNC-12 an upload tells how far it is, also within a part and for smaller files`() = test {
        for (size in listOf(3_500_000, 12_000_000)) { val at = ArrayList<Long>(); graph.upload("p$size", file(size).path) { synchronized(at) { at += it } }; assertEquals(size.toLong(), at.last()); assertEquals(at.sorted(), at); assertTrue(at.toSet().size > 4, "$size: only ${at.toSet()}"); assertTrue(at.all { it <= size }) }
    }

    @Test fun `SYNC-7 an answer that got lost and a forgotten upload are handled`() = test {
        val f = file(18_000_000); var parts = 0
        g.trouble = { if (it.startsWith("PUT /upload") && ++parts == 1) Trouble.CutAfter else null }
        assertFailsWith<RemoteProblem.Offline> { graph.upload("x", f.path) }; g.trouble = { null }; graph.upload("x", f.path); assertContentEquals(f.readBytes(), g.files["x"])
        g.files.clear(); parts = 0; g.trouble = { if (it.startsWith("PUT /upload") && ++parts == 2) Trouble.CutBefore else null }
        assertFailsWith<RemoteProblem.Offline> { graph.upload("y", f.path) }; g.forgetUploads(); graph.upload("y", f.path); assertContentEquals(f.readBytes(), g.files["y"])
    }

    @Test fun `SYNC-7 a download continues where it stopped`() = test {
        val b = Random(1).nextBytes(9_000_000); g.files["big"] = b; val to = File(folder, "down"); var cut = false
        g.trouble = { if (it.startsWith("GET /raw") && !cut) { cut = true; Trouble.CutDuring } else null }
        assertFailsWith<RemoteProblem.Offline> { graph.download("big", to.path) }; assertTrue(to.length() in 1_000_000..4_600_000, "${to.length()}")
        var first = -1L; graph.download("big", to.path) { if (first < 0) first = it }; assertTrue(first > 1_000_000); assertContentEquals(b, to.readBytes()); assertFalse(graph.download("nothing", File(folder, "n").path))
    }

    @Test fun `SYNC-6 limits, full storage, no connection and an expired sign-in are told apart`() = test {
        g.trouble = { Trouble.Answer(429, 7) }; assertEquals(7000, assertFailsWith<RemoteProblem.Busy> { graph.list("a") }.waitMs)
        g.trouble = { Trouble.Answer(503) }; assertFailsWith<RemoteProblem.Busy> { graph.read("a") }
        g.trouble = { null }; g.capacity = 10; assertFailsWith<RemoteProblem.Full> { graph.write("a", ByteArray(100)) }
        // A new token is fetched once, without anyone noticing.
        g.capacity = Long.MAX_VALUE; g.token = "token-2"; graph.write("a", ByteArray(5)); assertEquals(5, g.files["a"]!!.size)
        account.signedOut = true; assertFailsWith<RemoteProblem.SignIn> { graph.read("a") }; account.signedOut = false
        // The user is told the real reason (SYNC-9).
        val scope = CoroutineScope(Dispatchers.Default + Job()); val d = SyncDevice("d", graph, scope, { 1_800_000_000_000 }); suspend fun why(t: Trouble): String { g.trouble = { t }; d.sync(); return d.sync.problem.value!!.text }
        assertEquals("OneDrive is busy right now.", why(Trouble.Answer(503))); assertEquals("The connection to OneDrive was cut.", why(Trouble.CutBefore)); assertEquals("OneDrive doesn’t answer.", why(Trouble.Silent)); assertTrue("WentSilent" in d.sync.problem.value!!.exact); assertEquals("Your OneDrive is full.", why(Trouble.Answer(507)))
        g.trouble = { null }; d.sync(); assertNull(d.sync.problem.value); scope.cancel()
        g.close(); assertFailsWith<RemoteProblem.Offline> { graph.read("a") }
        g.trouble = { null }
    }

    @Test fun `IMG-2 PDF-1 pictures and PDFs reach the other device unchanged, over a bad connection`() = test {
        val scope = CoroutineScope(Dispatchers.Default + Job()); val rnd = Random(5); var now = 1_800_000_000_000
        try {
            fun device(n: String): Pair<SyncDevice, HashedFiles> { val files = HashedFiles(File(folder, n), Dispatchers.IO); return SyncDevice(n, Graph(::client, account, MemorySecrets(), Dispatchers.IO, g.base), scope, { now }, files = files) to files }
            val (a, af) = device("a"); val (b, bf) = device("b"); val big = file(9_000_000); val small = file(300_000)
            val r1 = af.add(big.path, "pdf"); val r2 = bf.add(small.path, "png")
            a.d.act(nodeDraft("pdf", Change.NodeCreate(NodeType.Pdf, null, "Slides", file = r1))); b.d.act(nodeDraft("pic", Change.NodeCreate(NodeType.Pdf, null, "Other", file = r2)))
            g.trouble = { when (rnd.nextInt(12)) { 0 -> Trouble.CutBefore; 1 -> Trouble.CutAfter; 2 -> Trouble.CutDuring; 3 -> Trouble.Answer(429, 1); 4 -> Trouble.Slow(30); else -> null } }
            repeat(25) { a.sync(); b.sync() }; g.trouble = { null }; a.sync(); b.sync(); a.sync()
            assertContentEquals(big.readBytes(), File(bf.path(r1.hash)!!).readBytes()); assertContentEquals(small.readBytes(), File(af.path(r2.hash)!!).readBytes()); assertEquals(a.d.picture(), b.d.picture())
            assertEquals(1, g.log.filter { "/content" in it && it.startsWith("PUT") && r2.hash in it }.size.coerceAtMost(1))
            // BIN-3: after deleting for good, the file is gone from OneDrive as well.
            a.d.act(nodeDraft("pdf", Change.Bin(true, now))); a.d.act(nodeDraft("pdf", Change.Purge(a.d.seen))); repeat(3) { now += 700_000; a.sync(); b.sync() }
            assertTrue("v1/files/${r1.hash}" !in g.files); assertTrue("v1/files/${r2.hash}" in g.files)
        } finally { scope.cancel() }
    }

    @Test fun `SET-2 the client ID is checked, kept encrypted, and only its end is shown`() = test {
        val a = OneDriveAccount(secrets, ::client, Dispatchers.IO, null, { account }, "${g.root}/login", g.base)
        assertFalse(a.test().first); assertFailsWith<app.notetaking.application.errors.ExpectedProblem> { a.setClientId("hello") }; assertFailsWith<app.notetaking.application.errors.ExpectedProblem> { a.signIn() }
        a.setClientId("00000000-0000-0000-0000-000000000000"); assertTrue("doesn’t know" in a.test().second)
        a.setClientId(" ${"11111111-2222-3333-4444-555555555555".dropLast(4)}ABCD "); assertEquals("••••abcd", a.clientId.value); assertTrue(a.test().first)
        var on = false; a.onChange = { on = it }; a.signIn(); assertTrue(on && a.isConnected.value && a.test().first)
        // The next start is still connected. Another ID signs out.
        val b = OneDriveAccount(secrets, ::client, Dispatchers.IO, null, { account }, "${g.root}/login", g.base); assertTrue(b.isConnected.value); b.setClientId("11111111-2222-3333-4444-555555555555"); assertFalse(b.isConnected.value); account.signedOut = false
        g.close(); assertEquals(false to "No internet connection.", b.test())
    }

    @Test fun `SYNC-5 SYNC-2 changes go up by themselves after a pause, and an interrupted sync tries again`() = test {
        val scope = CoroutineScope(Dispatchers.Default + Job())
        try {
            val d = SyncDevice("a", graph, scope, System::currentTimeMillis, OneDriveSync.Limits(quietMs = 1500, latestMs = 3000, retryMs = 100)); d.sync.start()
            suspend fun until(what: String, ok: () -> Boolean) { val end = System.currentTimeMillis() + 15_000; while (!ok()) { check(System.currentTimeMillis() < end) { "Waited too long for: $what" }; delay(20) } }
            until("the first sync") { d.sync.state.value is SyncState.UpToDate }
            suspend fun edit(i: Int) { d.store.commits.emit(Committed(app.notetaking.domain.merge.Changes().also { c -> c.ops += d.d.act(nodeDraft("n$i", Change.NodeName("$i"))) }, false)) }
            edit(1); delay(200); assertEquals(SyncState.Waiting(1), d.sync.state.value); val ops = { g.files.keys.count { it.startsWith("v1/ops/a/") } }; assertEquals(0, ops()); until("the upload") { ops() == 1 }
            // A round that is still running takes new changes with it.
            until("the end of the round") { d.sync.state.value is SyncState.UpToDate }
            // Writing without a pause: it does not wait for the end.
            val start = System.currentTimeMillis(); var i = 2; while (ops() == 1 && System.currentTimeMillis() < start + 20_000) { edit(i++); delay(100) }; assertTrue(ops() > 1, "Nothing was uploaded while writing"); assertTrue(i > 5, "Not every change is uploaded alone")
            until("the rest") { d.sync.state.value is SyncState.UpToDate }
            g.trouble = { Trouble.CutBefore }; edit(500); until("no connection") { d.sync.state.value == SyncState.Offline }; g.trouble = { null }; until("the next try") { d.sync.state.value is SyncState.UpToDate }
            assertEquals(d.d.made.size, g.files.filterKeys { it.startsWith("v1/ops/a/") }.values.sumOf { OpFiles.unpack(it)!!.size }); assertEquals(emptyList(), d.errors)
        } finally { scope.cancel() }
    }
}
