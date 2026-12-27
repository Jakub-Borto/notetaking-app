package app.notetaking.data.quicksync

import app.notetaking.application.*
import app.notetaking.domain.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.selects.select
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.*

@Serializable
class Message(
    @ProtoNumber(1) val kind: Int, @ProtoNumber(2) val note: String = "", @ProtoNumber(3) val seen: Seen? = null, @ProtoNumber(4) val ops: List<Op> = emptyList(), @ProtoNumber(5) val has: Boolean = false,
    @ProtoNumber(6) val name: String = "", @ProtoNumber(7) val hash: String = "", @ProtoNumber(8) val from: Long = 0, @ProtoNumber(9) val total: Long = 0, @ProtoNumber(10) val bytes: ByteArray = ByteArray(0),
) { companion object { const val HELLO = 1; const val COMPARE = 2; const val ANSWER = 3; const val OPS = 4; const val WANT = 5; const val PART = 6; const val PING = 7 } }

/**
 * Both ends of quick sync. It uses the same operations and the same merging as OneDrive, so a change that arrives both
 * ways counts once. Only what happens inside notes goes this way (QS-3, QS-4).
 */
class DirectSync(
    private val store: Store, private val files: FileStore, secrets: Secrets, private val prefs: Prefs, private val scope: CoroutineScope, override val listens: Boolean, private val ownName: String,
    private val tmp: String, private val onFile: (String) -> Unit, private val onError: (Throwable) -> Unit, private val port: Int = Finder.PORT + 1, private val find: (ByteArray) -> InetSocketAddress? = { Finder.find(it, 1500) }, private val finderPort: Int = Finder.PORT, private val retryMs: Long = 3000, /** Until it is certain that these notes are not an old copy. */ private val ready: suspend () -> Unit = {},
) : QuickSync {
    private val saved = Peers(secrets)
    override val state = MutableStateFlow<QuickState>(QuickState.Off)
    override val peers = MutableStateFlow(emptyList<PairedDevice>())
    override val address = MutableStateFlow("")
    private var inUse = false; private var note: Id? = null; private var pairing: Peer? = null
    /** The last run, which may still be giving back its port. */
    private var last: Job? = null
    private var work: Job? = null; private var link: Link? = null; private val nudge = Channel<Unit>(Channel.CONFLATED)

    fun start() {
        refresh()
        scope.launch { address.value = store.setting("quick-address").orEmpty(); prefs.settings.collect { decide() } }
    }
    private fun refresh() { peers.value = saved.all().filter { it.id.isNotEmpty() || listens }.map { PairedDevice(it.id, it.name) } }
    private fun known(): List<Peer> = saved.all() + listOfNotNull(pairing)

    /** Runs only when it is switched on, something is paired and the app is in use. */
    @Synchronized private fun decide() {
        val on = prefs.settings.value.quickSync || pairing != null; val should = on && inUse && known().isNotEmpty()
        if (!should) { work?.cancel(); work = null; link?.close(); link = null; state.value = if (!prefs.settings.value.quickSync) QuickState.Off else if (known().isEmpty()) QuickState.NotPaired else QuickState.Searching }
        else if (work?.isActive != true) { state.value = QuickState.Searching; val before = last; work = scope.launch(Dispatchers.IO) { before?.join(); try { if (listens) listen() else search() } catch (e: CancellationException) { throw e } catch (e: Exception) { state.value = QuickState.Unreachable; onError(e) } }; last = work }
        else nudge.trySend(Unit)
    }

    override fun inUse(yes: Boolean) { inUse = yes; decide() }
    override fun opened(note: Id?) { this.note = note; val l = link; if (l != null) l.opened(note) else nudge.trySend(Unit) }

    // ---- pairing (QS-7)

    override fun newCode(): String { val c = PairCode.create(); pairing = Peer("", "", PairCode.key(c)); link?.close(); decide(); nudge.trySend(Unit); return PairCode.pretty(c) }
    override fun picture(code: String) = PairCode.draw(PairCode.inQr(PairCode.parse(code)!!))
    override fun stopPairing() { pairing = null; decide() }
    override fun read(photo: Pixels) = PairCode.read(photo.width, photo.height, photo.argb)?.let(PairCode::parse)
    override suspend fun enter(code: String): Boolean { val c = PairCode.parse(code) ?: return false; withContext(Dispatchers.IO) { saved.put(Peer("new-" + c.take(4), "Windows laptop", PairCode.key(c))); refresh() }; prefs.update { it.copy(quickSync = true) }; decide(); return true }
    override suspend fun remove(id: String) { withContext(Dispatchers.IO) { saved.remove(id); refresh() }; link?.let { if (it.peer.id == id) it.close() }; decide() }
    override suspend fun setAddress(address: String) { this.address.value = address.trim(); store.setSetting("quick-address", address.trim()); nudge.trySend(Unit) }
    override fun ownAddresses() = Finder.ownAddresses()

    // ---- the tablet

    private suspend fun listen() = coroutineScope {
        val server = withContext(Dispatchers.IO) { bound() }
        val udp = DatagramSocket(null).apply { reuseAddress = true; bind(InetSocketAddress(finderPort)) }
        val stop = coroutineContext.job.invokeOnCompletion { server.close(); udp.close() }
        try {
            launch(Dispatchers.IO) { Finder.answer(udp, server.localPort, saved::all) }
            launch { delay(20_000); if (state.value == QuickState.Searching) state.value = QuickState.Unreachable }
            while (isActive) {
                val s = try { runInterruptible(Dispatchers.IO) { server.accept() } } catch (e: SocketException) { if (!isActive || server.isClosed) break; throw e }
                launch(Dispatchers.IO) { closedOnCancel(s) { try { val (c, p) = SecureChannel.accept(s, saved.all()) ?: run { s.close(); return@closedOnCancel }; run(c, p) } catch (e: IOException) { s.close() } } }
            }
        } finally { stop.dispose(); server.close(); udp.close() }
    }

    /** The usual port, so that a typed address stays right. If another program keeps it, any other: the search says which. */
    private suspend fun bound(): ServerSocket {
        repeat(10) { val s = ServerSocket(); s.reuseAddress = true; try { s.bind(InetSocketAddress(port)); return s } catch (e: BindException) { s.close(); delay(200) } }
        return ServerSocket(0)
    }

    // ---- the laptop

    private suspend fun search() {
        var misses = 0
        while (currentCoroutineContext().isActive) {
            var met = false
            for (p in known()) { val (c, s) = reach(p) ?: continue; met = true; misses = 0; closedOnCancel(s) { run(c, p) }; s.close() }
            // After a lost connection it is tried again at once, then with pauses.
            if (!met) { if (++misses >= 2 && pairing == null) state.value = QuickState.Unreachable; withTimeoutOrNull(retryMs) { nudge.receive() } } else delay(300)
        }
    }

    private suspend fun reach(p: Peer): Pair<SecureChannel, Socket>? {
        suspend fun attempt(a: InetSocketAddress, wait: Int): Pair<SecureChannel, Socket>? { val s = Socket(); return closedOnCancel(s) { try { withContext(Dispatchers.IO) { s.connect(a, wait); SecureChannel.connect(s, p.key)?.let { it to s } }.also { if (it == null) s.close() } } catch (e: IOException) { s.close(); null } } }
        // All ways at the same time: the first one that works wins, and the others are closed.
        val ways = buildList<suspend () -> Pair<SecureChannel, Socket>?> {
            add { runInterruptible(Dispatchers.IO) { find(p.key) }?.let { attempt(it, 2000) } }
            for (a in listOf(p.address, address.value).filter { it.isNotBlank() }.distinct()) add { withContext(Dispatchers.IO) { parse(a) }?.let { attempt(it, 2000) } }
            for (a in Finder.guesses()) add { attempt(InetSocketAddress(a, port), 1000) }
        }
        return coroutineScope {
            val results = Channel<Pair<SecureChannel, Socket>?>(Channel.UNLIMITED); val jobs = ways.map { w -> launch { results.send(w()) } }
            var best: Pair<SecureChannel, Socket>? = null; for (x in ways) { best = results.receive(); if (best != null) break }
            jobs.forEach { it.cancel() }; jobs.joinAll(); while (true) (results.tryReceive().getOrNull() ?: if (results.isEmpty) break else continue).second.close()
            best
        }
    }
    private fun parse(a: String): InetSocketAddress? { val host = a.substringBefore(':').trim(); if (host.isEmpty() || !Regex("[0-9A-Za-z.-]+").matches(host)) return null; return InetSocketAddress(host, a.substringAfter(':', "").toIntOrNull() ?: port).takeIf { !it.isUnresolved } }

    // ---- both

    /** Waiting for a socket does not notice that it should stop. Closing the socket ends it at once. */
    private suspend fun <T> closedOnCancel(s: Socket, block: suspend () -> T): T = coroutineScope {
        var done = false; val watch = launch(start = CoroutineStart.UNDISPATCHED) { try { awaitCancellation() } finally { if (!done) s.close() } }
        try { block().also { done = true } } finally { watch.cancel() }
    }

    private suspend fun run(c: SecureChannel, p: Peer) {
        val l = Link(c, p)
        try { l.work() } catch (e: IOException) { /* The other device went away. That is expected and shown as a state (QS-8). */ } finally {
            c.close(); synchronized(this) { if (link === l) { link = null; if (state.value is QuickState.Connected) state.value = QuickState.Searching } }
        }
    }

    private inner class Link(val channel: SecureChannel, var peer: Peer) {
        private val urgent = Channel<Message>(Channel.UNLIMITED); private val slow = Channel<Message>(Channel.UNLIMITED); private val events = Channel<Any>(Channel.UNLIMITED)
        /** Notes that both devices have. */
        private val shared = HashSet<Id>(); private val pointed = HashSet<Id>(); private val coming = HashMap<String, File>()
        private inner class Opened(val note: Id?); private inner class Local(val ops: List<Op>)

        fun opened(n: Id?) { events.trySend(Opened(n)) }
        fun close() = channel.close()

        suspend fun work() = coroutineScope {
            ready()
            // Listening starts before anything is compared, so that no change can fall between the two.
            val local = launch(start = CoroutineStart.UNDISPATCHED) { store.commits.collect { c -> if (!c.fromOther) c.changes.ops.filter { it.note.isNotEmpty() }.let { if (it.isNotEmpty()) events.trySend(Local(it)) } } }
            launch(Dispatchers.IO) { while (true) { val m = select { urgent.onReceive { it }; slow.onReceive { it } }; channel.send(ProtoBuf.encodeToByteArray(Message.serializer(), m)) } }
            launch(Dispatchers.IO) { while (true) events.trySend(ProtoBuf.decodeFromByteArray(Message.serializer(), channel.receive())) }
            launch { while (true) { delay(4000); urgent.trySend(Message(Message.PING)) } }
            urgent.trySend(Message(Message.HELLO, name = ownName, hash = store.device)); opened(note)
            try { for (e in events) when (e) { is Opened -> e.note?.let { if (store.library.value[it] != null) urgent.trySend(Message(Message.COMPARE, it, store.seen)) }; is Local -> e.ops.groupBy { it.note }.forEach { (n, ops) -> if (n in shared) sendOps(n, ops) }; is Message -> receive(e) } } finally { local.cancel() }
        }

        private fun sendOps(n: Id, ops: List<Op>) { for (part in ops.chunked(400)) urgent.trySend(Message(Message.OPS, n, ops = part)) }

        private suspend fun receive(m: Message) { when (m.kind) {
            Message.HELLO -> {
                // Only a connection that really talks replaces an older one.
                synchronized(this@DirectSync) { if (link !== this) { link?.close(); link = this } }
                // The first contact after pairing tells both sides who the other one is.
                val now = Peer(m.hash, m.name, peer.key, if (listens) "" else channel.address); saved.put(now); peer = now
                if (pairing?.key?.contentEquals(now.key) == true) { pairing = null; prefs.update { it.copy(quickSync = true) } }
                refresh(); state.value = QuickState.Connected(m.name)
            }
            Message.COMPARE, Message.ANSWER -> {
                // The other device knows changes with this device's name that are not here: these notes are an old copy.
                if (m.seen?.devices?.get(store.device)?.minus(store.seen.devices[store.device] ?: app.notetaking.domain.Ranges.EMPTY)?.isEmpty == false) store.newIdentity()
                val has = store.library.value[m.note] != null
                if (m.kind == Message.COMPARE) urgent.trySend(Message(Message.ANSWER, m.note, store.seen, has = has))
                if (has && (m.kind == Message.COMPARE || m.has)) { shared += m.note; sendOps(m.note, store.noteOps(m.note, m.seen ?: Seen())); wantFiles(store.pages(m.note).flatMap { p -> store.objects(p.id) }.mapNotNull { it.content?.image?.file }) }
            }
            Message.OPS -> {
                val new = m.ops.filter { it.note == m.note && it.id !in store.seen }; if (new.isEmpty() || store.library.value.all[m.note] == null) return
                if (pointed.add(m.note)) store.addHistory(m.note, HistoryPoint.Reason.BeforeSync)
                store.merge(new); wantFiles(new.mapNotNull { (it.change as? Change.ObjectAdd)?.content?.image?.file })
            }
            // Pictures follow after the ink, in small pieces (QS-5).
            Message.WANT -> files.path(m.hash)?.let { path -> withContext(Dispatchers.IO) { val f = File(path); val total = f.length(); var at = m.from; f.inputStream().use { i -> i.skip(at); val b = ByteArray(200_000); while (true) { val n = i.readNBytes(b, 0, b.size); if (n <= 0) break; slow.send(Message(Message.PART, hash = m.hash, from = at, total = total, bytes = b.copyOf(n))); at += n } } } }
            Message.PART -> {
                val f = coming[m.hash] ?: return
                withContext(Dispatchers.IO) { RandomAccessFile(f, "rw").use { it.seek(m.from); it.write(m.bytes) } }
                if (m.from + m.bytes.size >= m.total) { coming -= m.hash; if (files.accept(f.path, m.hash)) onFile(m.hash) else f.delete() }
            }
        } }

        private fun wantFiles(list: List<FileRef>) { for (f in list.distinctBy { it.hash }) if (files.path(f.hash) == null && f.hash !in coming) { coming[f.hash] = File(tmp, "quick-${f.hash}").apply { parentFile.mkdirs(); delete() }; urgent.trySend(Message(Message.WANT, hash = f.hash)) } }
    }
}
