package app.notetaking.data.onedrive

import app.notetaking.application.*
import app.notetaking.domain.Ranges
import app.notetaking.domain.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.math.min

/**
 * Keeps this device and OneDrive the same. Only one round runs at a time, and it can stop at any point: everything is
 * derived from what the server lists and from what the database has, so the next round simply continues.
 *
 * ```
 * v1/devices/<device>.json   name, version, what it has received
 * v1/ops/<device>/<from>-<to>.bin
 * v1/files/<hash>
 * v1/snapshots/<time>-<device>.json and its parts
 * ```
 */
class OneDriveSync(
    private val store: Store, private val files: FileStore, private val remote: Remote, private val signedIn: () -> Boolean, private val scope: CoroutineScope,
    private val tmp: String, private val deviceName: () -> String, private val appVersion: String, private val nowMs: () -> Long, private val onError: (Throwable, String) -> Unit, private val onFile: (String) -> Unit = {}, private val limits: Limits = Limits(),
) : SyncControl {
    /** Smaller in tests. */
    class Limits(val opsPerFile: Int = 2000, val filesBeforeSnapshot: Int = 150, val quietMs: Long = 30_000, val latestMs: Long = 120_000, val quickLatestMs: Long = 300_000, val placeMs: Long = 10_000, val retryMs: Long = 2_000)

    override val state = MutableStateFlow<SyncState>(SyncState.NotConnected)
    override val notices = MutableSharedFlow<SyncNotice>(extraBufferCapacity = 20)
    /** Quick sync is connected right now. When it is only switched on, OneDrive keeps its normal pace (QS-8). */
    var directly: () -> Boolean = { false }
    override val devices = MutableStateFlow<List<OtherDevice>>(emptyList())
    override val lastSyncMs = MutableStateFlow(0L)
    override val problem = MutableStateFlow<SyncProblem?>(null)
    override fun silentMs() = remote.silentMs()
    override var account: CloudAccount? = null
    private val json = Json { ignoreUnknownKeys = true }
    private val running = Mutex()
    private var firstChange = 0L; private var lastChange = 0L; private var failures = 0
    private var timer: Job? = null
    /** Files that OneDrive is known to have. */
    private var there: MutableSet<String>? = null

    // ---- when to sync (SYNC-2, SYNC-5)

    fun start() {
        scope.launch { lastSyncMs.value = store.setting("synced")?.toLongOrNull() ?: 0 }
        scope.launch { store.commits.collect { c -> if (!c.fromOther) { changed(c.changes.ops.any { it.change is Change.NodeCreate }) } } }
        connected()
    }
    /** After signing in, and when the app starts. */
    fun connected() { if (signedIn()) { state.value = SyncState.Waiting(0); background(0) } else state.value = SyncState.NotConnected }
    fun disconnected() { timer?.cancel(); there = null; ownFiles = null; uploaded = Ranges.EMPTY; lastReport = ""; state.value = SyncState.NotConnected }

    private fun changed(atOnce: Boolean) {
        if (state.value == SyncState.NotConnected) return
        val now = nowMs(); if (firstChange == 0L) firstChange = now; lastChange = now
        if (state.value !is SyncState.Downloading && state.value != SyncState.Uploading && state.value != SyncState.Offline) state.value = SyncState.Waiting(ownLeft().toInt().coerceAtLeast(1))
        // Half a minute of quiet, but never later than two minutes after the first change. With quick sync on, OneDrive is only the backup.
        val wait = if (atOnce) 1500 else if (directly()) limits.quickLatestMs - (now - firstChange) else min(limits.quietMs, limits.latestMs - (now - firstChange))
        background(wait.coerceAtLeast(0))
    }

    private fun background(wait: Long) {
        timer?.cancel()
        timer = scope.launch { delay(wait); withContext(NonCancellable) { round(null) } }
    }

    private val entered = HashMap<Id?, Long>()
    override fun entered(place: Id?) {
        if (state.value == SyncState.NotConnected) return
        val now = nowMs(); if (now - (entered[place] ?: 0) < limits.placeMs) return
        entered[place] = now; wanted = place ?: wanted
        scope.launch { round(place) }
    }
    /** What the user looks at. Its files go first. */
    private var wanted: Id? = null

    override suspend fun sync(scope: Id?): SyncResult {
        if (!signedIn()) return SyncResult(SyncState.NotConnected)
        wanted = scope ?: wanted; timer?.cancel()
        // An automatic sync that is stuck must not make the user wait (SYNC-9).
        if (running.isLocked) remote.hurry()
        return round(scope, true)
    }

    /** Leaving the app: send what is left. */
    override suspend fun waitingNotes(): List<Id> = own().minus(uploaded).pairs().flatMap { (a, b) -> store.ownOps(a, 5000).filter { it.id.seq <= b } }.map { it.note.ifEmpty { it.target } }.distinct().filter { store.library.value.all[it]?.type == NodeType.Note }

    override suspend fun leaving() { if (firstChange > 0) round(null) }

    private suspend fun round(place: Id?, byUser: Boolean = false): SyncResult = running.withLock {
        val collected = Collected(place)
        val now = try {
            withContext(Dispatchers.Default) { exchange(collected) }
            failures = 0; problem.value = null; lastSyncMs.value = nowMs(); store.setSetting("synced", "${nowMs()}"); SyncState.UpToDate(nowMs())
        } catch (e: CancellationException) { throw e } catch (e: RemoteProblem) {
            failures++; val why = reason(e); problem.value = SyncProblem(nowMs(), why, exact(e))
            when (e) {
                is RemoteProblem.Offline -> SyncState.Offline; is RemoteProblem.SignIn -> SyncState.Failed(needsSignIn = true)
                is RemoteProblem.Busy, is RemoteProblem.Full -> SyncState.Failed(reason = why)
            }.also { if (e !is RemoteProblem.SignIn) background(maxOf((e as? RemoteProblem.Busy)?.waitMs ?: 0, limits.retryMs * (1L shl failures.coerceAtMost(8)))) }
        } catch (e: Exception) { failures++; onError(e, "syncing with OneDrive"); background(limits.retryMs * (1L shl failures.coerceIn(3, 9))); SyncState.Failed(reason = "An error stopped the sync.").also { problem.value = SyncProblem(nowMs(), it.reason, exact(e)) } }
        state.value = now
        if (now is SyncState.UpToDate && lastChange > 0 && ownLeft() > 0) state.value = SyncState.Waiting(1)
        collected.report(now, byUser)
    }

    private fun reason(e: RemoteProblem) = when (e) {
        is RemoteProblem.Full -> "Your OneDrive is full."; is RemoteProblem.SignIn -> "Microsoft wants you to sign in again."; is RemoteProblem.Busy -> "OneDrive is busy right now."
        is RemoteProblem.Offline -> { val all = generateSequence<Throwable>(e) { it.cause }.toList(); when {
            all.any { it is WentSilent } -> "OneDrive doesn’t answer."
            all.any { it is java.nio.channels.UnresolvedAddressException || it is java.net.UnknownHostException || it is java.net.ConnectException || it is java.net.NoRouteToHostException } -> "No internet connection."
            else -> "The connection to OneDrive was cut."
        } }
    }
    private fun exact(e: Throwable) = generateSequence(e) { it.cause }.take(5).joinToString(", caused by ") { "${it::class.simpleName}: ${it.message.orEmpty().take(200)}" }

    private fun own() = store.seen.devices[store.device] ?: Ranges.EMPTY
    private var uploaded = Ranges.EMPTY
    private fun ownLeft() = own().minus(uploaded).size

    // ---- one round

    private suspend fun exchange(c: Collected) = coroutineScope {
        firstChange = 0
        // Asked at the same time, so that a check is short.
        val infoJob = async { others() }
        val snapshotJob = async { snapshots() }
        val filesJob = async { remote.list("v1/ops").filter { it.isFolder && it.name != store.device }.map { d -> async { d.name to remote.list("v1/ops/${d.name}").mapNotNull { f -> OpFiles.range(f.name)?.let { f.name to it } } } }.awaitAll().toMap() }
        val infos = infoJob.await(); known = infos; devices.value = infos.filter { !it.removed }.map { OtherDevice(it.id, it.name, it.syncedMs) }
        val snapshots = snapshotJob.await(); val opFiles = filesJob.await()
        ownFiles = ownFiles ?: remote.list("v1/ops/${store.device}").mapNotNullTo(LinkedHashSet()) { f -> OpFiles.range(f.name)?.let { f.name to it } }
        // Own operations that are only left in a snapshot are uploaded too.
        uploaded = (ownFiles!!.map { Ranges(longArrayOf(it.second.first, it.second.second)) } + snapshots.mapNotNull { seenOf(it.second.seen).devices[store.device] }).fold(uploaded, Ranges::union)
        c.unsent = own().minus(uploaded)
        upload()
        fromSnapshot(snapshots, opFiles, c)
        download(opFiles, c)
        // Operations that were brought back or made meanwhile.
        upload()
        transferFiles()
        report()
        tidy(infos.filter { !it.removed }, snapshots)
    }

    private suspend fun others(): List<DeviceInfo> = coroutineScope { remote.list("v1/devices").map { it.name.removeSuffix(".json") }.filter { it != store.device }.map { n -> async { remote.read("v1/devices/$n.json")?.let { json.decodeFromString(DeviceInfo.serializer(), it.decodeToString()) } } }.awaitAll().filterNotNull() }
    private var known = emptyList<DeviceInfo>()

    /** The lists of all snapshots, newest first. They never change, so each is read once. */
    private suspend fun snapshots(): List<Pair<String, SnapshotInfo>> {
        val names = remote.list("v1/snapshots").map { it.name }.filter { it.endsWith(".json") }.sortedDescending()
        lists.keys.retainAll(names.toSet())
        return names.mapNotNull { n -> (lists[n] ?: remote.read("v1/snapshots/$n")?.let { json.decodeFromString(SnapshotInfo.serializer(), it.decodeToString()) }?.also { lists[n] = it })?.let { n to it } }
    }
    private val lists = java.util.concurrent.ConcurrentHashMap<String, SnapshotInfo>()
    /** This device's own operation files. Nobody else writes them, so they are listed once. */
    private var ownFiles: MutableSet<Pair<String, Pair<Long, Long>>>? = null

    private suspend fun upload() {
        for ((from, to) in own().minus(uploaded).pairs()) {
            var at = from
            while (at <= to) {
                state.value = SyncState.Uploading
                val all = store.ownOps(at, limits.opsPerFile); val ops = all.filter { it.id.seq <= to }
                // Numbers without an operation were deleted for good before they were ever uploaded.
                val end = if (all.size < limits.opsPerFile || ops.size < all.size) to else ops.last().id.seq
                val name = OpFiles.name(at, end); remote.write("v1/ops/${store.device}/$name", OpFiles.pack(ops))
                ownFiles!! += name to (at to end); uploaded = uploaded.plus(at, end); at = end + 1
            }
        }
        if (state.value == SyncState.Uploading) state.value = SyncState.Uploaded(nowMs())
    }

    private suspend fun fromSnapshot(snapshots: List<Pair<String, SnapshotInfo>>, opFiles: Map<String, List<Pair<String, Pair<Long, Long>>>>, c: Collected) {
        for ((_, info) in snapshots) {
            val has = seenOf(info.seen)
            // Only needed when something in it is neither here nor in an operation file.
            val missing = has.devices.any { (d, r) -> val files = opFiles[d].orEmpty().fold(Ranges.EMPTY) { x, f -> x.plus(f.second.first, f.second.second) }; !r.minus(store.seen.devices[d] ?: Ranges.EMPTY).minus(files).isEmpty }
            if (!missing) continue
            var ok = true
            for ((i, p) in info.parts.withIndex()) {
                state.value = SyncState.Downloading(i, info.parts.size)
                val ops = remote.read("v1/snapshots/${p.name}")?.takeIf { hex(OpFiles.sha(it)) == p.sha }?.let(OpFiles::unpack)
                if (ops == null) { ok = false; break }
                val new = ops.filter { it.id !in store.seen }; c.before(new); c.merged(store.mergeSnapshot(new, null))
            }
            if (ok) { store.mergeSnapshot(emptyList(), has); return }
        }
    }

    private suspend fun download(opFiles: Map<String, List<Pair<String, Pair<Long, Long>>>>, c: Collected) {
        val need = opFiles.flatMap { (d, list) -> val have = store.seen.devices[d] ?: Ranges.EMPTY; list.filter { (_, r) -> !have.containsAll(Ranges(longArrayOf(r.first, r.second))) }.sortedBy { it.second.first }.map { d to it } }
        for ((i, f) in need.withIndex()) {
            state.value = SyncState.Downloading(i, need.size)
            val (d, file) = f
            // Tidied up since it was listed: the next round finds it in a snapshot.
            val b = remote.read("v1/ops/$d/${file.first}") ?: throw RemoteProblem.Busy(0)
            // Not complete yet or damaged on the way: the next round tries again.
            val ops = (OpFiles.unpack(b) ?: throw RemoteProblem.Busy(0)).filter { it.id !in store.seen }
            c.before(ops); c.merged(store.merge(ops))
            // Numbers in the range without an operation will never come: they were deleted for good before the upload.
            store.mergeSnapshot(emptyList(), Seen(mapOf(d to Ranges(longArrayOf(file.second.first, file.second.second)))))
        }
    }

    // ---- images, PDFs and recordings (SYNC-7: every file is sent once)

    private suspend fun transferFiles() {
        val used = store.usedFiles(); val isNew = used.keys != lastUsed; lastUsed = used.keys
        if (used.isEmpty()) return
        val there = there?.takeIf { !isNew } ?: remote.list("v1/files").mapTo(HashSet()) { it.name }.also { there = it }
        val first = wantedFiles(); val order = used.values.sortedWith(compareBy({ it.hash !in first }, { it.size }))
        for (f in order) { val path = files.path(f.hash); if (path != null && f.hash !in there) { state.value = SyncState.Uploading; remote.upload("v1/files/${f.hash}", path); there += f.hash } }
        val missing = order.filter { files.path(it.hash) == null }; if (missing.isEmpty()) return
        // The other device may have uploaded them since the last look.
        if (missing.any { it.hash !in there }) there += remote.list("v1/files").map { it.name }
        for ((i, f) in missing.filter { it.hash in there }.withIndex()) {
            state.value = SyncState.Downloading(i, missing.size)
            val part = "$tmp/file-${f.hash}"
            if (!remote.download("v1/files/${f.hash}", part)) { there -= f.hash; continue }
            if (files.accept(part, f.hash)) onFile(f.hash) else File(part).delete()
        }
    }
    private var lastUsed = emptySet<String>()
    private suspend fun wantedFiles(): Set<String> {
        val id = wanted ?: return emptySet(); val library = store.library.value; val n = library.all[id] ?: return emptySet()
        val nodes = listOf(n) + library.inside(n) + listOfNotNull(library.parentOf(n)).flatMap { library.children(it.id, NodeType.Pdf) }
        return nodes.mapNotNullTo(HashSet()) { it.file?.hash } + nodes.filter { it.type == NodeType.Note }.flatMap { store.pages(it.id) }.mapNotNull { it.slide?.file }
    }

    // ---- telling the others, and cleaning up

    private suspend fun report() {
        // Only when something is different, so that a quiet sync writes nothing. Once a day anyway, to show that the device is in use.
        val now = nowMs(); val text = "${store.seen.toMap()} ${deviceName()} $appVersion ${now / 86_400_000}"; if (text == lastReport) return
        remote.write("v1/devices/${store.device}.json", json.encodeToString(DeviceInfo.serializer(), DeviceInfo(store.device, deviceName(), appVersion, store.seen.toMap(), now)).encodeToByteArray(), true); lastReport = text
    }
    private var lastReport = ""

    /** A device that is not used any more must not keep old files alive forever. It counts again as soon as it syncs. */
    override suspend fun removeDevice(id: String) {
        val d = known.firstOrNull { it.id == id } ?: return
        remote.write("v1/devices/$id.json", json.encodeToString(DeviceInfo.serializer(), d.copy(removed = true)).encodeToByteArray(), true); devices.value = devices.value.filter { it.id != id }
    }

    private suspend fun tidy(others: List<DeviceInfo>, before: List<Pair<String, SnapshotInfo>>) {
        val mine = ownFiles!!; var all = before
        val purges = store.purges(); val newest = before.firstOrNull()
        // What was deleted for good has to disappear from OneDrive too (BIN-3), but not with a full copy for every single thing.
        val outdated = purges.isNotEmpty() && (newest == null || seenOf(newest.second.seen).let { s -> purges.any { it !in s } } && nowMs() - newest.first.take(13).toLong() > 86_400_000)
        if (mine.size >= limits.filesBeforeSnapshot || outdated) { makeSnapshot(); all = snapshots() }
        // Every file that goes away has to be in a snapshot, and every device in use must have received it.
        val best = all.firstOrNull()?.second ?: return; val has = seenOf(best.seen)
        for (f in mine.toList()) { val r = Ranges(longArrayOf(f.second.first, f.second.second)); if ((has.devices[store.device] ?: Ranges.EMPTY).containsAll(r) && others.all { (seenOf(it.seen).devices[store.device] ?: Ranges.EMPTY).containsAll(r) }) { remote.delete("v1/ops/${store.device}/${f.first}"); mine -= f } }
        // One older snapshot stays as a second copy, unless it still has something that was deleted for good.
        for ((i, s) in all.withIndex().drop(1)) { val old = seenOf(s.second.seen); if (has.containsAll(old) && (i > 1 || purges.any { it in has && it !in old })) { remote.delete("v1/snapshots/${s.first}"); s.second.parts.forEach { remote.delete("v1/snapshots/${it.name}") } } }
        removeUnusedFiles(others)
    }

    /**
     * Files that nothing refers to any more, on any device (BIN-3). Operations are uploaded before the files they name,
     * so a file that is still unused some minutes after it was first noticed really is.
     */
    private suspend fun removeUnusedFiles(others: List<DeviceInfo>) {
        val used = store.usedFiles().keys
        if (firstRound) { firstRound = false; files.deleteUnused(used) }
        val there = there ?: return; val unused = there.filter { it !in used }; noticed.keys.retainAll(unused.toSet())
        for (h in unused) if (nowMs() - noticed.getOrPut(h) { nowMs() } > 600_000 && others.all { store.seen.containsAll(seenOf(it.seen)) }) { remote.delete("v1/files/$h"); there -= h; noticed -= h }
    }
    /** Files on this device are only cleaned up right after the start, when no undo and no copied picture can need them. */
    private var firstRound = true
    private val noticed = HashMap<String, Long>()

    /** Everything in a few files, so that a device that was away for months does not need thousands (SYNC, snapshots). */
    private suspend fun makeSnapshot() {
        val id = "%013d-%s".format(nowMs(), store.device); val seen = store.seen; val parts = ArrayList<SnapshotInfo.Part>(); var row = 0L
        while (true) {
            val (all, last) = store.allOps(row, 5000); if (all.isEmpty()) break; row = last
            // Operations that arrive while this is written are not promised in the list.
            val b = OpFiles.pack(all.filter { it.id in seen }); val name = "$id-${parts.size}.bin"
            remote.write("v1/snapshots/$name", b)
            // Read back before anything relies on it.
            val back = remote.read("v1/snapshots/$name"); if (back == null || !back.contentEquals(b)) throw RemoteProblem.Busy(0)
            parts += SnapshotInfo.Part(name, hex(OpFiles.sha(b)))
        }
        // The list comes last: without it the parts do not count.
        remote.write("v1/snapshots/$id.json", json.encodeToString(SnapshotInfo.serializer(), SnapshotInfo(seen.toMap(), parts)).encodeToByteArray())
    }

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    // ---- what was new

    private inner class Collected(val place: Id?) {
        private val ops = ArrayList<Op>(); private val marked = HashSet<Id>(); private val back = ArrayList<String>()
        var unsent = Ranges.EMPTY

        /** A point in the history before anything is added to a note (MERGE-8). */
        suspend fun before(new: List<Op>) { val library = store.library.value; for (n in new.mapNotNullTo(HashSet()) { it.note.ifEmpty { null } }) if (library.all.containsKey(n) && marked.add(n)) store.addHistory(n, HistoryPoint.Reason.BeforeSync) }
        fun merged(c: app.notetaking.domain.merge.Changes) { ops += c.ops.filter { it.id.device != store.device }; back += c.revivals.map { it.name } }

        suspend fun report(state: SyncState, byUser: Boolean): SyncResult {
            val library = store.library.value; val device = known.firstOrNull { d -> ops.any { it.id.device == d.id } }?.name.orEmpty()
            val scopeNotes = place?.let { p -> val n = library.all[p]; if (n == null) emptySet() else (listOf(n) + library.inside(n)).mapTo(HashSet()) { it.id } }
            val here = if (scopeNotes == null) ops else ops.filter { it.note in scopeNotes || it.target in scopeNotes }
            val texts = here.filter { it.change is Change.TextSet && it.note.isNotEmpty() }.groupBy({ it.page }, { it.target })
            val conflicts = texts.flatMap { (page, ids) -> store.objects(page).filter { it.id in ids && it.isShown && it.text.sorted.size > 1 }.map { it.id } }
            if (!byUser) ops.filter { it.note.isNotEmpty() && library.all.containsKey(it.note) }.groupBy { it.note }.mapValues { (_, l) -> l.distinctBy { it.group }.size }.let { if (it.isNotEmpty()) notices.tryEmit(SyncNotice.Added(it, device)) }
            for (o in ops) if ((o.change as? Change.Bin)?.let { it.binned && !it.quiet } == true && o.note.isEmpty()) {
                val n = library.all[o.target] ?: continue; val inside = (listOf(n) + library.inside(n)).map { it.id }.toSet()
                val working = unsent.pairs().any { (a, b) -> store.ownOps(a, (b - a + 1).coerceAtMost(5000).toInt()).any { it.note in inside } }
                if (working) notices.tryEmit(SyncNotice.DeletedWhileWorking(n.id, n.name))
            }
            for (n in back) notices.tryEmit(SyncNotice.CameBack(n))
            val sent = if (state is SyncState.UpToDate) unsent.pairs().flatMap { (a, b) -> store.ownOps(a, 5000).filter { it.id.seq <= b } }.distinctBy { it.group }.size else 0
            return SyncResult(state, here.count { (it.change as? Change.NodeCreate)?.type == NodeType.Note }, here.count { it.change is Change.PageCreate }, here.distinctBy { it.group }.size, conflicts.distinct(), device, sent)
        }
    }
}
