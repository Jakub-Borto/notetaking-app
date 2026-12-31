package app.notetaking.data.onedrive

import app.notetaking.application.*
import app.notetaking.domain.Ranges
import app.notetaking.domain.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.math.min

/**
 * Keeps this device and OneDrive the same. A round can stop at any point: everything is derived from what the server
 * lists and from what the database has, so the next round simply continues.
 *
 * A round has two parts. First the changes, which are small and must be quick: only one round at a time does that. Then
 * the files, which can take hours. Meanwhile the next rounds go on with new changes (SYNC3-6).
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
    private val tmp: String, private val deviceName: () -> String, private val appVersion: String, private val nowMs: () -> Long, private val onError: (Throwable, String) -> Unit, private val onFile: (String) -> Unit = {}, private val limits: Limits = Limits(), /** There is no Wi-Fi, only something that can cost money. */ private val metered: StateFlow<Boolean> = MutableStateFlow(false),
) : SyncControl {
    /** Smaller in tests. */
    class Limits(val opsPerFile: Int = 2000, val filesBeforeSnapshot: Int = 150, /** For devices that are away. */ val filesKept: Int = 500, val awayMs: Long = 14 * 86_400_000L, val unusedMs: Long = 600_000, val unusedAtMostMs: Long = 30 * 86_400_000L, val quietMs: Long = 30_000, val latestMs: Long = 120_000, val quickLatestMs: Long = 300_000, val placeMs: Long = 10_000, val othersMs: Long = 600_000, /** Without Wi-Fi: one file below the first, and everything together below the second, goes without asking. */ val smallFile: Long = 2_000_000, val smallTogether: Long = 10_000_000, val retryMs: Long = 2_000)

    override val state = MutableStateFlow<SyncState>(SyncState.NotConnected)
    override val notices = MutableSharedFlow<SyncNotice>(extraBufferCapacity = 20)
    /** The daily backups. Null in tests that do not need them. */
    var backups: BackupKeeper? = null
    /** Quick sync is connected right now. When it is only switched on, OneDrive keeps its normal pace (QS-8). */
    var directly: () -> Boolean = { false }
    override val devices = MutableStateFlow<List<OtherDevice>>(emptyList())
    /** Since the start, OneDrive was asked whether this device is still the only one with its name. Quick sync waits for that, see [whoAmI]. */
    var knowsItself = false; private set
    private val firstLook = CompletableDeferred<Unit>()
    /** At once when OneDrive is not connected or cannot be reached. */
    suspend fun awaitFirstLook(limitMs: Long = 10_000) { if (signedIn()) withTimeoutOrNull(limitMs) { firstLook.await() } }
    override val lastSyncMs = MutableStateFlow(0L)
    override val problem = MutableStateFlow<SyncProblem?>(null)
    override fun silentMs() = remote.silentMs()
    override var account: CloudAccount? = null
    private val json = Json { ignoreUnknownKeys = true }
    private val running = Mutex()
    /** Who sends and gets files. Never taken by somebody who has [running]. */
    private val moving = Mutex()
    /** Rounds that are not over, and those among them that came while another one was at the files. */
    private val open = java.util.concurrent.atomic.AtomicInteger(); private val waiting = java.util.concurrent.atomic.AtomicInteger()
    /** The number of the last round, and of the last one that got all changes. */
    private val rounds = java.util.concurrent.atomic.AtomicLong(); @Volatile private var goodRound = 0L
    private var firstChange = 0L; private var lastChange = 0L; private var failures = 0
    private var timer: Job? = null
    /** Files that OneDrive is known to have. */
    @Volatile private var there: MutableSet<String>? = null

    // ---- when to sync (SYNC-2, SYNC-5)

    fun start() {
        scope.launch { lastSyncMs.value = store.setting("synced")?.toLongOrNull() ?: 0 }
        scope.launch { store.commits.collect { c -> if (!c.fromOther) { changed(c.changes.ops.any { it.change is Change.NodeCreate }) } } }
        scope.launch { store.setting(WAIT)?.let { declined = it.split(',').toSet() } }
        scope.launch { metered.drop(1).collect { if (!it && signedIn()) background(0) } }
        connected()
    }

    // ---- without Wi-Fi (DATA3-1)

    override val held = MutableStateFlow<HeldFiles?>(null)
    /** What the user wants now, and what should wait. */
    @Volatile private var approved = emptySet<String>(); @Volatile private var declined = emptySet<String>()
    /** Many notes at once that wait, in bytes. */
    private var heldNotes = 0L
    override suspend fun useMobileData(keys: Set<String>) { approved = approved + keys; decline(declined - keys); background(0) }
    override suspend fun waitForWifi(keys: Set<String>) { approved = approved - keys; decline(declined + keys); held.value = held.value?.let { HeldFiles(it.keys, it.up, it.down, it.bytes, declined.containsAll(it.keys)) } }
    private suspend fun decline(keys: Set<String>) { if (keys != declined) { declined = keys; store.setSetting(WAIT, keys.joinToString(",").ifEmpty { null }) } }

    private fun hold(up: List<FileRef>, down: List<FileRef>) {
        fun kinds(l: List<FileRef>) = l.map { if (it.durationMs > 0) Held.Recording else if (it.extension.lowercase() == "pdf") Held.Pdf else Held.Picture }
        val keys = (up + down).mapTo(HashSet()) { it.hash } + if (heldNotes > 0) setOf(HeldFiles.NOTES) else emptySet()
        held.value = if (keys.isEmpty()) null else HeldFiles(keys, kinds(up), kinds(down) + if (heldNotes > 0) listOf(Held.Notes) else emptyList(), (up + down).sumOf { it.size } + heldNotes, declined.containsAll(keys))
    }
    /** After signing in, and when the app starts. */
    fun connected() { if (signedIn()) { state.value = SyncState.Waiting(0); background(0) } else state.value = SyncState.NotConnected }
    fun disconnected() { timer?.cancel(); there = null; uploaded = Ranges.EMPTY; lastReport = ""; state.value = SyncState.NotConnected }

    private fun changed(atOnce: Boolean) {
        if (state.value == SyncState.NotConnected) return
        val now = nowMs(); if (firstChange == 0L) firstChange = now; lastChange = now
        if (state.value !is SyncState.Moving && state.value != SyncState.Offline) state.value = SyncState.Waiting(ownLeft().toInt().coerceAtLeast(1))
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

    private suspend fun round(place: Id?, byUser: Boolean = false): SyncResult {
        val collected = Collected(place); val number = rounds.incrementAndGet(); open.incrementAndGet()
        val now = try {
            withContext(Dispatchers.Default) {
                val (files, trouble) = running.withLock { exchange(collected).also { if (it.second == null) goodRound = number } }
                // Said now, and not after a recording that takes an hour.
                collected.tell(byUser)
                // The next try does not wait for the files either.
                if (trouble != null) background(limits.retryMs * (1L shl (++failures).coerceAtMost(8)))
                moveFiles(files)
                if (trouble != null && goodRound < number) throw trouble
            }
            failures = 0; problem.value = null; if (heldNotes == 0L) { lastSyncMs.value = nowMs(); store.setSetting("synced", "${nowMs()}") }
            // Nobody waits for the backup, and without Wi-Fi another device or another hour does it (BACK-9).
            if (!byUser && !metered.value && held.value == null && open.get() == 1) backups?.let { b -> scope.launch { try { b.daily() } catch (e: RemoteProblem) { /* Expected: the next sync tries again. */ } catch (e: CancellationException) { throw e } catch (e: Exception) { onError(e, "making the daily backup in OneDrive") } } }
            held.value?.let { SyncState.WaitingForWifi(it.bytes) } ?: SyncState.UpToDate(nowMs())
        } catch (e: CancellationException) { throw e } catch (e: RemoteProblem) {
            failures++; val why = reason(e); problem.value = SyncProblem(nowMs(), why, exact(e))
            when (e) {
                is RemoteProblem.Offline -> SyncState.Offline; is RemoteProblem.SignIn -> SyncState.Failed(needsSignIn = true)
                is RemoteProblem.Busy, is RemoteProblem.Full, is RemoteProblem.Damaged, is RemoteProblem.Missing -> SyncState.Failed(reason = why)
            }.also { if (e !is RemoteProblem.SignIn) background(maxOf((e as? RemoteProblem.Busy)?.waitMs ?: 0, limits.retryMs * (1L shl failures.coerceAtMost(8)))) }
        } catch (e: Exception) { failures++; onError(e, "syncing with OneDrive"); background(limits.retryMs * (1L shl failures.coerceIn(3, 9))); SyncState.Failed(reason = "An error stopped the sync.").also { problem.value = SyncProblem(nowMs(), it.reason, exact(e)) } }
        finally { open.decrementAndGet() }
        // Another round is still on its way with something newer. It says when everything is there.
        if (open.get() == 0 || now !is SyncState.UpToDate && now !is SyncState.WaitingForWifi) state.value = now
        firstLook.complete(Unit)
        if (now is SyncState.UpToDate && open.get() == 0 && lastChange > 0 && ownLeft() > 0) state.value = SyncState.Waiting(1)
        collected.tell(byUser); return collected.result(now)
    }

    private fun reason(e: RemoteProblem) = when (e) {
        is RemoteProblem.Full -> "Your OneDrive is full."; is RemoteProblem.SignIn -> "Microsoft wants you to sign in again."; is RemoteProblem.Busy -> "OneDrive is busy right now."; is RemoteProblem.Damaged -> "Something in OneDrive was damaged. The device that has it sends it again when it syncs."; is RemoteProblem.Missing -> "Some changes from “${e.device}” are missing in OneDrive. Open the app on that device and sync."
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

    /** What OneDrive has right now. Asked again in every round, because someone can delete things there. */
    private class Cloud(val names: Set<String>, val infos: List<DeviceInfo>, val snapshots: List<Pair<String, SnapshotInfo>>, val broken: List<String>, val opFiles: Map<String, List<OpFile>>, val files: List<RemoteFile>) {
        fun inFiles(device: String) = opFiles[device].orEmpty().fold(Ranges.EMPTY) { x, f -> x.plus(f.from, f.to) }
        fun inSnapshots(device: String) = snapshots.fold(Ranges.EMPTY) { x, s -> x.union(seenOf(s.second.seen).devices[device] ?: Ranges.EMPTY) }
    }
    private class OpFile(val device: String, val name: String, val from: Long, val to: Long, val size: Long = 0) { val path get() = "v1/ops/$device/$name"; val range get() = Ranges(longArrayOf(from, to)) }

    /** Everything is asked at the same time, so that a check is short. */
    private suspend fun look(): Cloud = coroutineScope {
        val infos = async { val names = remote.list("v1/devices").map { it.name.removeSuffix(".json") }; names.toSet() to names.map { n -> async { remote.read("v1/devices/$n.json")?.let { json.decodeFromString(DeviceInfo.serializer(), it.decodeToString()) } } }.awaitAll().filterNotNull() }
        val snapshots = async { snapshots() }
        val ops = async { remote.list("v1/ops").filter { it.isFolder }.map { d -> async { d.name to remote.list("v1/ops/${d.name}").mapNotNull { f -> OpFiles.range(f.name)?.let { (a, b) -> OpFile(d.name, f.name, a, b, f.size) } } } }.awaitAll().toMap() }
        val files = async { remote.list("v1/files") }
        Cloud(infos.await().first, infos.await().second, snapshots.await().first, snapshots.await().second, ops.await(), files.await())
    }

    /** The first part: the changes. Returns the files in OneDrive, and what keeps this from being complete. The files are moved anyway. */
    private suspend fun exchange(c: Collected): Pair<List<RemoteFile>, RemoteProblem?> {
        firstChange = 0; damage = null
        val cloud = look()
        whoAmI(cloud); knowsItself = true; firstLook.complete(Unit)
        val infos = cloud.infos.filter { it.id != store.device }.map { if (it.id in store.former() && !it.removed) retire(it) else it }
        known = infos; devices.value = infos.filter { !it.removed }.map { OtherDevice(it.id, it.name, it.syncedMs) }
        ownFiles = cloud.opFiles[store.device].orEmpty().toMutableList()
        val sent = store.sent() ?: Ranges.EMPTY
        // Only what this device itself has seen arrive counts, and only as long as it is still there.
        uploaded = cloud.inFiles(store.device).union(cloud.inSnapshots(store.device)).let { it.minus(it.minus(sent)) }
        c.unsent = own().minus(uploaded)
        upload(); uploadForOthers(cloud)
        // On the first day this can be a lot. Everything else is tiny and never asks.
        val much = if (metered.value && HeldFiles.NOTES !in approved) ahead(cloud) else 0; heldNotes = if (much > limits.smallTogether) much else 0
        if (heldNotes == 0L) fromSnapshot(cloud, c)
        val complete = heldNotes > 0 || download(cloud, c)
        // Operations that were brought back or made meanwhile.
        upload()
        report(store.device in cloud.names)
        tidy(infos.filter { !it.removed }, cloud)
        damage?.let { return cloud.files to RemoteProblem.Damaged(it) }
        if (!complete) return cloud.files to RemoteProblem.Busy(0)
        if (heldNotes > 0) return cloud.files to null
        // Never "Up to date" while another device has reported changes that are neither here nor in OneDrive.
        fun behind() = infos.filter { d -> !d.removed && !(store.seen.devices[d.id] ?: Ranges.EMPTY).containsAll(seenOf(d.seen).devices[d.id] ?: Ranges.EMPTY) }
        if (behind().isNotEmpty()) { val again = look(); fromSnapshot(again, c); download(again, c); behind().firstOrNull()?.let { return cloud.files to RemoteProblem.Missing(it.name) } }
        return cloud.files to null
    }

    private var known = emptyList<DeviceInfo>()
    /** Something in OneDrive that could not be used in this round. */
    private var damage: String? = null

    /** The lists of all snapshots that are complete, newest first, and the names of the others. They never change, so each is read once. */
    private suspend fun snapshots(): Pair<List<Pair<String, SnapshotInfo>>, List<String>> {
        val listed = remote.list("v1/snapshots"); sizes = listed.associate { it.name to it.size }; val all = listed.mapTo(HashSet()) { it.name }; val names = all.filter { it.endsWith(".json") }.sortedDescending()
        lists.keys.retainAll(names.toSet())
        val found = names.mapNotNull { n -> (lists[n] ?: remote.read("v1/snapshots/$n")?.let { try { json.decodeFromString(SnapshotInfo.serializer(), it.decodeToString()) } catch (e: IllegalArgumentException) { SnapshotInfo(emptyMap(), listOf(SnapshotInfo.Part("unreadable", ""))) } }?.also { lists[n] = it })?.let { n to it } }
        val (good, bad) = found.partition { (_, s) -> s.parts.all { it.name in all } }
        return good to bad.map { it.first }
    }
    private val lists = java.util.concurrent.ConcurrentHashMap<String, SnapshotInfo>()
    /** Of the parts of snapshots, in bytes. */
    @Volatile private var sizes = emptyMap<String, Long>()
    /** The operation files with this device's name. */
    private var ownFiles = mutableListOf<OpFile>()

    /**
     * Two copies of the same notes have the same name: when the folder was copied, or an old copy was put back. They would
     * use the same numbers for different changes, and every device would only take the first. So whatever has this
     * device's name in OneDrive must be exactly what is here. Otherwise this device takes another name.
     */
    private suspend fun whoAmI(cloud: Cloud) {
        val me = store.device; val own = own(); val sent = store.sent(); val sure = sent ?: Ranges.EMPTY
        // Read after the lists, so what this device wrote meanwhile is already in it.
        val claimed = cloud.infos.fold(cloud.inFiles(me).union(cloud.inSnapshots(me))) { r, i -> r.union(seenOf(i.seen).devices[me] ?: Ranges.EMPTY) }
        var same = own.containsAll(claimed); var checked = sure; var unread = Ranges.EMPTY
        for (f in cloud.opFiles[me].orEmpty()) if (!checked.containsAll(f.range)) { val ops = readOps(f); if (ops == null) { unread = unread.plus(f.from, f.to); continue }; if (isMine(ops, f.range)) checked = checked.plus(f.from, f.to) else same = false }
        // The other device can have put changes into a snapshot that came to it directly, before this one had sent them.
        for ((_, s) in cloud.snapshots) {
            val open = (seenOf(s.seen).devices[me] ?: Ranges.EMPTY).let { it.minus(checked).minus(it.minus(own)) }; if (open.isEmpty || !same) continue
            val ops = ArrayList<Op>(); var whole = true
            for (p in s.parts) ops += readPart(p)?.filter { it.id.device == me && it.id.seq in open } ?: run { whole = false; emptyList() }
            if (!isMine(ops, open)) same = false else if (whole) checked = checked.union(open) else unread = unread.union(open)
        }
        // Something with this name was sent, but this device does not remember sending it and nobody can say what it was. In
        // an old copy that was put back it is something else, and then both would be "Up to date" and never have the same.
        // What only the other device reports is not enough: it can have come to it directly.
        val said = cloud.infos.firstOrNull { it.id == me }?.let { seenOf(it.seen).devices[me] } ?: Ranges.EMPTY
        if (!said.union(unread).minus(checked).isEmpty) same = false
        // Its own report is gone: someone emptied OneDrive, and with it everything that could tell whether this is an old
        // copy. A new name for what was not sent yet costs nothing.
        if (me !in cloud.names && store.setting(REPORTED) == me) same = false
        if (checked != sent) store.setSent(checked)
        if (!same) { store.newIdentity(); there = null; lastReport = "" }
    }

    /** What this device has deleted for good is not here any more, and that is fine. */
    private suspend fun isMine(ops: List<Op>, range: Ranges): Boolean {
        if (!own().containsAll(range)) return false
        val here = HashMap<Long, Op>()
        for ((from, to) in range.pairs()) { var at = from; while (at <= to) { val l = store.ownOps(at, 2000); if (l.isEmpty()) break; l.forEach { here[it.id.seq] = it }; at = l.last().id.seq + 1 } }
        return ops.all { o -> here[o.id.seq]?.let { it.time == o.time && it.target == o.target && it.kind == o.kind && it.payload.contentEquals(o.payload) } ?: store.isVoid(o) }
    }

    /** This device had that name before. It must not hold up cleaning, unless another copy still uses it and says so. */
    private suspend fun retire(d: DeviceInfo): DeviceInfo {
        if (retired.add(d.id)) { val r = d.copy(removed = true); remote.write("v1/devices/${d.id}.json", json.encodeToString(DeviceInfo.serializer(), r).encodeToByteArray(), true); return r }
        return d
    }
    private val retired = HashSet<String>()

    private suspend fun upload() {
        val left = own().minus(uploaded).pairs().toList(); val total = left.sumOf { (a, b) -> pieces(b - a + 1, limits.opsPerFile) }; var before = 0
        for ((from, to) in left) {
            var at = from
            while (at <= to) {
                state.value = SyncState.Uploading(before + pieces(at - from, limits.opsPerFile), total)
                val end = send(store.device, at, to)
                uploaded = uploaded.plus(at, end); store.setSent((store.sent() ?: Ranges.EMPTY).plus(at, end)); at = end + 1
            }
            before += pieces(to - from + 1, limits.opsPerFile)
        }
        if (state.value is SyncState.Uploading) state.value = SyncState.Uploaded(nowMs())
    }
    /** How many files that many operations become, at most. */
    private fun pieces(ops: Long, each: Int) = ((ops + each - 1) / each).toInt()

    /** One file with the operations from [at] on. Returns the last number in it. */
    private suspend fun send(device: String, at: Long, to: Long): Long {
        val all = store.opsOf(device, at, limits.opsPerFile); val ops = all.filter { it.id.seq <= to }
        // Numbers without an operation were deleted for good before they were ever uploaded.
        val end = if (all.size < limits.opsPerFile || ops.size < all.size) to else ops.last().id.seq
        val f = OpFile(device, OpFiles.name(at, end), at, end)
        // The name exists although it was not in the list: the next round looks whose it is.
        if (!remote.write(f.path, OpFiles.pack(ops)) && device == store.device) throw RemoteProblem.Busy(0)
        if (device == store.device) ownFiles += f
        return end
    }

    /**
     * Changes of other devices that are here but not in OneDrive: because someone deleted them there, or because they came
     * directly and the other device was lost before it could send them. Usually it sends them itself, so it gets time for that.
     */
    private suspend fun uploadForOthers(cloud: Cloud) {
        val former = store.former().toSet(); val now = nowMs()
        val missing = store.seen.devices.filterKeys { it != store.device }.mapValues { (d, r) -> r.minus(cloud.inFiles(d)).minus(cloud.inSnapshots(d)) }.filterValues { !it.isEmpty }
        val noted = store.setting(MISSING)?.let { try { json.decodeFromString(Missing.serializer(), it) } catch (e: IllegalArgumentException) { null } }
        val waited = noted != null && (now - noted.sinceMs > limits.othersMs || now < noted.sinceMs)
        for ((d, r) in missing) {
            // What a device has reported as sent was there once, and is needed again at once.
            val reported = cloud.infos.firstOrNull { it.id == d }?.let { seenOf(it.seen).devices[d] } ?: Ranges.EMPTY
            val old = if (d in former) r else if (waited) reported.union(seenOf(noted!!.seen).devices[d] ?: Ranges.EMPTY) else reported
            val due = r.minus(r.minus(old))
            for ((from, to) in due.pairs()) { var at = from; while (at <= to) { state.value = SyncState.Uploading(); at = send(d, at, to) + 1 } }
        }
        val rest = missing.filterKeys { it !in former }
        if (rest.isEmpty()) { if (noted != null) store.setSetting(MISSING, null) } else if (noted == null || waited) store.setSetting(MISSING, json.encodeToString(Missing.serializer(), Missing(now, Seen(rest).toMap())))
        if (state.value is SyncState.Uploading) state.value = SyncState.Uploaded(nowMs())
    }

    /** Null when the file is gone, or damaged. A damaged one is put aside, so that a device that has the changes sends them again. */
    private suspend fun readOps(f: OpFile) = checked(f.path) { OpFiles.unpack(it) }
    private suspend fun readPart(p: SnapshotInfo.Part) = checked("v1/snapshots/${p.name}") { b -> if (hex(OpFiles.sha(b)) == p.sha) OpFiles.unpack(b) else null }
    private suspend fun <T : Any> checked(path: String, open: (ByteArray) -> T?): T? {
        val b = remote.read(path) ?: return null; open(b)?.let { return it }
        // Once more: it may only have been damaged on the way.
        val again = remote.read(path) ?: return null; open(again)?.let { return it }
        remote.write("v1/damaged/${path.removePrefix("v1/").replace('/', '-')}", again, true); remote.delete(path); damage = path; return null
    }

    /** How many bytes of notes are still to come. */
    private fun ahead(cloud: Cloud): Long {
        val need = cloud.snapshots.firstOrNull { (_, i) -> seenOf(i.seen).devices.any { (d, r) -> !r.minus(store.seen.devices[d] ?: Ranges.EMPTY).minus(cloud.inFiles(d)).isEmpty } }?.second
        return need?.parts.orEmpty().sumOf { sizes[it.name] ?: 0 } + cloud.opFiles.filterKeys { it != store.device }.values.flatten().filter { !(store.seen.devices[it.device] ?: Ranges.EMPTY).containsAll(it.range) }.sumOf { it.size }
    }

    private suspend fun fromSnapshot(cloud: Cloud, c: Collected) {
        for ((_, info) in cloud.snapshots) {
            val has = seenOf(info.seen)
            // Only needed when something in it is neither here nor in an operation file.
            val missing = has.devices.any { (d, r) -> !r.minus(store.seen.devices[d] ?: Ranges.EMPTY).minus(cloud.inFiles(d)).isEmpty }
            if (!missing) continue
            var ok = true
            for ((i, p) in info.parts.withIndex()) {
                state.value = SyncState.Downloading(i, info.parts.size)
                val ops = readPart(p)
                if (ops == null) { ok = false; break }
                val new = ops.filter { it.id !in store.seen }; c.before(new); c.merged(store.mergeSnapshot(new, null))
            }
            if (ok) store.mergeSnapshot(emptyList(), has)
        }
    }

    /** False when something has to be looked for again. */
    private suspend fun download(cloud: Cloud, c: Collected): Boolean {
        fun lacks(f: OpFile) = !(store.seen.devices[f.device] ?: Ranges.EMPTY).containsAll(f.range)
        val need = cloud.opFiles.filterKeys { it != store.device }.flatMap { (_, l) -> l.filter(::lacks).sortedBy { it.from } }; var complete = true
        for ((i, f) in need.withIndex()) {
            state.value = SyncState.Downloading(i, need.size)
            if (!lacks(f)) continue
            // Tidied up since it was listed, then the next round finds it in a snapshot. Or damaged. The others can still be used.
            val ops = (readOps(f) ?: run { complete = false; null })?.filter { it.id !in store.seen } ?: continue
            c.before(ops); c.merged(store.merge(ops))
            // Numbers in the range without an operation will never come: they were deleted for good before the upload.
            store.mergeSnapshot(emptyList(), Seen(mapOf(f.device to f.range)))
        }
        return complete
    }

    // ---- images, PDFs and recordings (SYNC-7: every file is sent once)

    /** The second part. [listed]: what OneDrive had a moment ago. */
    private suspend fun moveFiles(listed: List<RemoteFile>) {
        var list: List<RemoteFile>? = listed; if (!moving.tryLock()) { waiting.incrementAndGet(); try { moving.lock() } finally { waiting.decrementAndGet() }; list = null }
        while (true) {
            // Between two files, a round with something new gets its turn. Then this one goes on.
            val done = try { transferFiles(list ?: remote.list("v1/files")).also { if (it) running.withLock { removeUnusedFiles(known.filter { d -> !d.removed }) } } } finally { moving.unlock() }
            if (done) return
            moving.lock(); list = null
        }
    }
    /** How far it is, also when several rounds share the work. */
    private class Tally { var files = 0; var bytes = 0L; fun done(f: FileRef) { files++; bytes += f.size }; fun clear() { files = 0; bytes = 0 } }
    private val sentFiles = Tally(); private val gotFiles = Tally()

    /** False when it stopped to let another round in. */
    private suspend fun transferFiles(listed: List<RemoteFile>): Boolean {
        val used = store.usedFiles()
        var broken: String? = null
        // One with another size than it should have does not count. Also not on this device, then it is fetched again.
        fun good(f: RemoteFile) = f.size == (used[f.name]?.size ?: f.size)
        val there = listed.filter(::good).mapTo(HashSet()) { it.name }.also { there = it }; if (used.isEmpty()) { hold(emptyList(), emptyList()); return true }
        // An empty one can be an upload of the other device that is still running.
        for (f in listed) if (!good(f) && f.size > 0 && files.whole(used.getValue(f.name)) != null) remote.delete("v1/files/${f.name}")
        val open = used.values.filter { it.hash !in there && files.whole(it) != null }; val away = used.values.filter { files.whole(it) == null && it.hash in there }
        // What should wait anyway does not keep small things from going.
        val few = (open + away).filter { it.hash !in approved && it.hash !in declined }.sumOf { it.size } < limits.smallTogether
        fun may(f: FileRef) = !metered.value || f.hash in approved || few && f.size < limits.smallFile && f.hash !in declined
        /** False when the Wi-Fi was lost meanwhile and this has to be asked first. */
        suspend fun allowed(f: FileRef, move: suspend () -> Unit): Boolean {
            if (!may(f)) return false; var stopped = false
            return try { coroutineScope { val watch = launch { metered.first { it && !may(f) }; stopped = true; this@coroutineScope.cancel() }; move(); watch.cancel(); true } }
            catch (e: CancellationException) { currentCoroutineContext().ensureActive(); if (!stopped) throw e; false }
        }
        hold(open.filterNot(::may), away.filterNot(::may)); val here = open.filter(::may); var count = sentFiles.files + here.size; var all = sentFiles.bytes + here.sumOf { it.size }
        val sentAll = inOrder(here) { f -> allowed(f) {
            // A file that was damaged on this device is never sent.
            val path = files.whole(f)
            if (path != null && files.check(f.hash)) { fun at(b: Long) { state.value = SyncState.Uploading(sentFiles.files, count, Moved.Files, sentFiles.bytes + b, all) }; at(0); remote.upload("v1/files/${f.hash}", path, ::at); there += f.hash }
            sentFiles.done(f)
        } }
        if (!sentAll) return false
        sentFiles.clear()
        if (state.value is SyncState.Uploading) state.value = SyncState.Uploaded(nowMs())
        val missing = used.values.filter { files.whole(it) == null }; if (missing.isEmpty()) { gotFiles.clear(); return true }
        // The other device may have uploaded them since the last look.
        if (missing.any { it.hash !in there }) there += remote.list("v1/files").filter(::good).map { it.name }
        hold(open.filterNot(::may), missing.filter { it.hash in there && !may(it) }); val coming = missing.filter { it.hash in there && may(it) }; count = gotFiles.files + coming.size; all = gotFiles.bytes + coming.sumOf { it.size }
        val gotAll = inOrder(coming) { f -> allowed(f) {
            fun at(b: Long) { state.value = SyncState.Downloading(gotFiles.files, count, Moved.Files, gotFiles.bytes + b, all) }; at(0)
            val part = "$tmp/file-${f.hash}"
            // A second time from the beginning, because a part from an earlier try could be wrong.
            for (attempt in 1..2) {
                if (!remote.download("v1/files/${f.hash}", part, ::at)) { there -= f.hash; break }
                if (files.accept(part, f.hash)) { onFile(f.hash); break }
                File(part).delete(); if (attempt == 2) { remote.delete("v1/files/${f.hash}"); there -= f.hash; broken = "v1/files/${f.hash}" }
            }
            gotFiles.done(f)
        } }
        if (!gotAll) return false
        gotFiles.clear(); broken?.let { throw RemoteProblem.Damaged(it) }
        if (held.value == null) { approved = emptySet(); decline(emptySet()) }
        return true
    }
    /**
     * What the user looks at goes first, also when that changes meanwhile (SYNC-2). Then the small ones, and recordings
     * last (SYNC3-6). False when it stopped, because another round has something new or the Wi-Fi is gone.
     */
    private suspend fun inOrder(list: List<FileRef>, each: suspend (FileRef) -> Boolean): Boolean {
        val left = list.sortedWith(compareBy({ it.durationMs > 0 }, { it.size })).toMutableList(); var place: Id? = null; var first: Set<String>? = null
        while (left.isNotEmpty()) {
            if (first == null || wanted != place) { place = wanted; first = wantedFiles() }
            val f = left.firstOrNull { it.hash in first } ?: left.first(); left -= f; if (!each(f)) return false
            if (left.isNotEmpty() && waiting.get() > 0) return false
        }
        return true
    }
    private fun FileStore.whole(f: FileRef) = path(f.hash)?.takeIf { File(it).length() == f.size }
    private suspend fun wantedFiles(): Set<String> {
        val id = wanted ?: return emptySet(); val library = store.library.value; val n = library.all[id] ?: return emptySet()
        val nodes = listOf(n) + library.inside(n) + listOfNotNull(library.parentOf(n)).flatMap { library.children(it.id, NodeType.Pdf) }
        return nodes.mapNotNullTo(HashSet()) { it.file?.hash } + nodes.filter { it.type == NodeType.Note }.flatMap { store.pages(it.id) }.mapNotNull { it.slide?.file } +
            // The pictures only of a note that is open: for a whole folder that would be too much to look through.
            (if (n.type == NodeType.Note) store.pages(n.id).flatMap { p -> store.objects(p.id) }.mapNotNull { it.content?.image?.file?.hash } else emptyList())
    }

    // ---- telling the others, and cleaning up

    private suspend fun report(isThere: Boolean) {
        // Only when something is different, so that a quiet sync writes nothing. Once a day anyway, to show that the device is in use.
        // Only what OneDrive really has, so that nobody waits for changes that were made during this sync.
        val reported = Seen(store.seen.devices + (store.device to own().let { it.minus(it.minus(uploaded)) })).toMap()
        val now = nowMs(); val text = "$reported ${deviceName()} $appVersion ${now / 86_400_000}"; if (text == lastReport && isThere) return
        remote.write("v1/devices/${store.device}.json", json.encodeToString(DeviceInfo.serializer(), DeviceInfo(store.device, deviceName(), appVersion, reported, now)).encodeToByteArray(), true); lastReport = text
        if (store.setting(REPORTED) != store.device) store.setSetting(REPORTED, store.device)
    }
    private var lastReport = ""

    /** A device that is not used any more must not keep old files alive forever. It counts again as soon as it syncs. */
    override suspend fun removeDevice(id: String) {
        val d = known.firstOrNull { it.id == id } ?: return
        remote.write("v1/devices/$id.json", json.encodeToString(DeviceInfo.serializer(), d.copy(removed = true)).encodeToByteArray(), true); devices.value = devices.value.filter { it.id != id }
    }

    private suspend fun tidy(others: List<DeviceInfo>, cloud: Cloud) {
        // A full copy is large, and never urgent.
        if (metered.value) return
        for (n in cloud.broken) remote.delete("v1/snapshots/$n")
        // The one with the most in it counts, not the newest name: a clock can be wrong.
        fun List<Pair<String, SnapshotInfo>>.bestFirst() = sortedWith(compareByDescending<Pair<String, SnapshotInfo>> { s -> seenOf(s.second.seen).devices.values.sumOf { it.size } }.thenByDescending { it.first })
        val former = store.former(); val mine = ownFiles + former.flatMap { cloud.opFiles[it].orEmpty() }; var all = cloud.snapshots.bestFirst()
        val purges = store.purges(); val newest = all.firstOrNull()
        // What was deleted for good has to disappear from OneDrive too (BIN-3), but not with a full copy for every single thing.
        val outdated = purges.isNotEmpty() && (newest == null || seenOf(newest.second.seen).let { s -> purges.any { it !in s } } && kotlin.math.abs(nowMs() - newest.first.take(13).toLong()) > 86_400_000)
        // Only what is in no full copy yet counts. Files that wait for a device that is away would otherwise cause a new full copy with every sync (SYNC3-2).
        fun List<OpFile>.outside(s: Seen?) = filter { s == null || !(s.devices[it.device] ?: Ranges.EMPTY).containsAll(it.range) }
        if (mine.outside(newest?.second?.let { seenOf(it.seen) }).size >= limits.filesBeforeSnapshot || outdated) { makeSnapshot(); all = snapshots().first.bestFirst() }
        // Every file that goes away has to be in a snapshot. They stay for devices that have not received them, because that is
        // much less to load than a full copy. But not forever: a device that was away for long takes the full copy.
        val best = all.firstOrNull()?.second ?: return; val has = seenOf(best.seen)
        val waiting = others.filter { kotlin.math.abs(nowMs() - it.syncedMs) <= limits.awayMs }.map { seenOf(it.seen) }; val inside = mine - mine.outside(has).toSet()
        val waitedFor = inside.filter { f -> waiting.any { !(it.devices[f.device] ?: Ranges.EMPTY).containsAll(f.range) } }.sortedBy { it.from }.takeLast(limits.filesKept).toSet()
        for (f in inside) if (f !in waitedFor) remote.delete(f.path)
        // One older snapshot stays as a second copy, unless it still has something that was deleted for good.
        for ((i, s) in all.withIndex().drop(1)) { val old = seenOf(s.second.seen); if (has.containsAll(old) && (i > 1 || purges.any { it in has && it !in old })) { remote.delete("v1/snapshots/${s.first}"); s.second.parts.forEach { remote.delete("v1/snapshots/${it.name}") } } }
    }

    /**
     * Files that nothing refers to any more (BIN-3). They stay in OneDrive until every device knows that they were deleted,
     * because one that was away can have brought something back and need its file. At most 30 days (SYNC3-10).
     * Operations are uploaded before the files they name, so a file that has only just become unused gets some minutes.
     */
    private suspend fun removeUnusedFiles(others: List<DeviceInfo>) {
        val used = store.usedFiles().keys
        if (firstRound) { firstRound = false; files.deleteUnused(used) }
        val there = there ?: return; val unused = there.filter { it !in used }.toSet(); val now = nowMs()
        val before = store.setting(UNUSED)?.let { try { json.decodeFromString(Unused.serializer(), it) } catch (e: IllegalArgumentException) { null } } ?: Unused()
        val new = unused.filter { h -> before.groups.none { h in it.files } }
        // What this device knows now includes the deletion. Whoever knows all of it knows the deletion too.
        val groups = before.groups.map { it.copy(files = it.files.filter(unused::contains)) }.filter { it.files.isNotEmpty() } + if (new.isEmpty()) emptyList() else listOf(Unused.Group(now, store.seen.toMap(), new))
        val left = ArrayList<Unused.Group>(); /* Read only when something is really about to go, and again every time (BACK-4). */ var needed: Set<String>? = null; val knowsAll = others.all { store.seen.containsAll(seenOf(it.seen)) }
        for (g in groups) {
            val waited = now - g.sinceMs
            // A clock that was set back starts the time again. It never makes something go earlier.
            if (waited < 0) { left += g.copy(sinceMs = now); continue }
            if (waited > limits.unusedMs && knowsAll && (waited > limits.unusedAtMostMs || others.all { seenOf(it.seen).containsAll(seenOf(g.seen)) })) {
                val list = needed ?: (backups?.let { it.files() ?: run { left += g; null } } ?: if (backups == null) emptySet() else null)?.also { needed = it } ?: continue
                val (stay, go) = g.files.partition { it in list }; for (h in go) { remote.delete("v1/files/$h"); there -= h }; if (stay.isNotEmpty()) left += g.copy(files = stay)
            } else left += g
        }
        if (left != before.groups) store.setSetting(UNUSED, if (left.isEmpty()) null else json.encodeToString(Unused.serializer(), Unused(left)))
    }
    /** Files on this device are only cleaned up right after the start, when no undo and no copied picture can need them. */
    private var firstRound = true

    /** Everything in a few files, so that a device that was away for months does not need thousands (SYNC, snapshots). */
    private suspend fun makeSnapshot() {
        val id = "%013d-%s".format(nowMs(), store.device); val seen = store.seen; val parts = ArrayList<SnapshotInfo.Part>(); var row = 0L; val total = pieces(seen.devices.values.sumOf { it.size }, 5000)
        // From now on OneDrive can have these under this device's name.
        seen.devices[store.device]?.let { store.setSent((store.sent() ?: Ranges.EMPTY).union(it)) }
        while (true) {
            val (all, last) = store.allOps(row, 5000); if (all.isEmpty()) break; row = last
            // Operations that arrive while this is written are not promised in the list.
            state.value = SyncState.Uploading(parts.size.coerceAtMost(total), total, Moved.Cleanup)
            val b = OpFiles.pack(all.filter { it.id in seen }); val name = "$id-${parts.size}.bin"
            remote.write("v1/snapshots/$name", b)
            // Read back before anything relies on it.
            val back = remote.read("v1/snapshots/$name"); if (back == null || !back.contentEquals(b)) throw RemoteProblem.Busy(0)
            parts += SnapshotInfo.Part(name, hex(OpFiles.sha(b)))
        }
        // The list comes last: without it the parts do not count.
        remote.write("v1/snapshots/$id.json", json.encodeToString(SnapshotInfo.serializer(), SnapshotInfo(seen.toMap(), parts)).encodeToByteArray())
    }

    /** Files in OneDrive that nothing refers to: since when, and what this device knew then. */
    @kotlinx.serialization.Serializable private data class Unused(val groups: List<Group> = emptyList()) { @kotlinx.serialization.Serializable data class Group(val sinceMs: Long, val seen: Map<String, List<Long>>, val files: List<String>) }
    @kotlinx.serialization.Serializable private class Missing(val sinceMs: Long, val seen: Map<String, List<Long>>)

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    private companion object { /** Changes of others that are not in OneDrive, and since when. */ const val MISSING = "missingInCloud"; /** Files that the user wants to wait for Wi-Fi. */ const val WAIT = "waitForWifi"; const val UNUSED = "unusedInCloud"; /** The name with which this device has reported to OneDrive. */ const val REPORTED = "reportedToCloud" }

    // ---- what was new

    private inner class Collected(val place: Id?) {
        /** Questions and answers belong to a lecture. They are no changes in a note. */
        private fun Op.isInNote() = note.isNotEmpty() && kind !in Change.STUDY_KINDS
        private val ops = ArrayList<Op>(); private val marked = HashSet<Id>()
        var unsent = Ranges.EMPTY

        /** A point in the history before anything is added to a note (MERGE-8). */
        suspend fun before(new: List<Op>) { val library = store.library.value; for (n in new.filter { it.isInNote() }.mapTo(HashSet()) { it.note }) if (library.all.containsKey(n) && marked.add(n)) store.addHistory(n, HistoryPoint.Reason.BeforeSync) }
        fun merged(c: app.notetaking.domain.merge.Changes) { ops += c.ops.filter { it.id.device != store.device } }

        /** "Laptop", or "Laptop and Phone". */
        private val from get() = ops.mapTo(HashSet()) { it.id.device }.let { ids -> known.filter { it.id in ids }.map { it.name }.distinct().sorted().joinToString(" and ") }
        private var told = false

        /** What the user should hear about, once. */
        suspend fun tell(byUser: Boolean) {
            if (told) return; told = true; val library = store.library.value
            if (!byUser) ops.filter { it.isInNote() && library.all.containsKey(it.note) }.groupBy { it.note }.mapValues { (_, l) -> l.distinctBy { it.group }.size }.let { if (it.isNotEmpty()) notices.tryEmit(SyncNotice.Added(it, from)) }
        }

        suspend fun result(state: SyncState): SyncResult {
            val library = store.library.value
            val scopeNotes = place?.let { p -> val n = library.all[p]; if (n == null) emptySet() else (listOf(n) + library.inside(n)).mapTo(HashSet()) { it.id } }
            val here = if (scopeNotes == null) ops else ops.filter { it.note in scopeNotes || it.target in scopeNotes }
            val texts = here.filter { it.change is Change.TextSet && it.note.isNotEmpty() }.groupBy({ it.page }, { it.target })
            val conflicts = texts.flatMap { (page, ids) -> store.objects(page).filter { it.id in ids && it.isShown && it.text.sorted.size > 1 }.map { it.id } }
            val sent = if (state is SyncState.UpToDate || state is SyncState.WaitingForWifi) unsent.pairs().flatMap { (a, b) -> store.ownOps(a, 5000).filter { it.id.seq <= b } }.distinctBy { it.group }.size else 0
            return SyncResult(state, here.count { (it.change as? Change.NodeCreate)?.type == NodeType.Note }, here.count { it.change is Change.PageCreate }, here.distinctBy { it.group }.size, conflicts.distinct(), from, sent)
        }
    }
}
