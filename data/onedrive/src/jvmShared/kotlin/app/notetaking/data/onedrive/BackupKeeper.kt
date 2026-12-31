package app.notetaking.data.onedrive

import app.notetaking.application.*
import app.notetaking.application.errors.ExpectedProblem
import app.notetaking.domain.model.Seen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What a backup contains. It comes last: without it the parts do not count. [files]: PDFs, pictures and recordings it needs. */
@Serializable data class BackupInfo(val atMs: Long, /** The study day, from 4:00 to 4:00. */ val day: Int, val device: String, val app: String, val seen: Map<String, List<Long>>, val files: List<String>, val parts: List<SnapshotInfo.Part>, val bytes: Long, val beforeRestore: Boolean = false)

/**
 * The daily backup in OneDrive (BACK-1 to BACK-9). It is a full copy of all changes in a folder of its own, `backups`,
 * which sync and tidying up never touch. The first device that is up to date after 4:00 makes it. There are no keys and
 * no sign-in in it, because those are never changes.
 */
class BackupKeeper(
    private val store: Store, private val remote: Remote, private val deviceName: () -> String, private val app: String, private val nowMs: () -> Long, private val day: () -> Int,
    /** Opens an empty store in a folder that is deleted afterwards. */ private val temporary: suspend (suspend (Store) -> Unit) -> Unit,
    /** Brings this device and OneDrive to the same state first. False when that did not work. */ private val sync: suspend () -> Boolean,
    private val perPart: Int = 5000,
) : CloudBackups {
    private val json = Json { ignoreUnknownKeys = true }; private val busy = Mutex()
    /** The day on which a backup is certainly there, so that OneDrive is not asked after every sync. */
    private var done = Int.MIN_VALUE
    val restorer = Restorer(store, nowMs)

    private suspend fun names() = remote.list(FOLDER).map { it.name }.filter { it.endsWith(".json") }.sortedDescending()
    /** Null when it cannot be read. */
    private suspend fun info(name: String): BackupInfo? = remote.read("$FOLDER/$name")?.let { try { json.decodeFromString(BackupInfo.serializer(), it.decodeToString()) } catch (e: IllegalArgumentException) { null } }

    /** Call after every complete sync with Wi-Fi. Makes at most one a day, for all devices together. */
    suspend fun daily() = busy.withLock {
        val today = day(); if (done == today || store.library.value.all.isEmpty()) return@withLock
        val all = names().mapNotNull { n -> info(n)?.let { n to it } }
        if (all.none { it.second.day == today && !it.second.beforeRestore }) { val new = write(false); trim(all + new, today) }
        done = today
    }

    private suspend fun write(before: Boolean): Pair<String, BackupInfo> {
        val id = "%013d-%s".format(nowMs(), store.device); val seen = store.seen; val files = store.usedFiles().keys.toList(); val parts = ArrayList<SnapshotInfo.Part>(); var row = 0L; var bytes = 0L
        while (true) {
            val (ops, last) = store.allOps(row, perPart); if (ops.isEmpty()) break; row = last
            // What arrives while this is written belongs to the next one.
            val b = OpFiles.pack(ops.filter { it.id in seen }); val name = "$id-${parts.size}.bin"; remote.write("$FOLDER/$name", b)
            // Read back before anything relies on it.
            val back = remote.read("$FOLDER/$name"); if (back == null || !back.contentEquals(b)) throw RemoteProblem.Busy(0)
            parts += SnapshotInfo.Part(name, sha(b)); bytes += b.size
        }
        val info = BackupInfo(nowMs(), day(), deviceName(), app, seen.toMap(), files, parts, bytes, before); val text = json.encodeToString(BackupInfo.serializer(), info).encodeToByteArray()
        remote.write("$FOLDER/$id.json", text); if (remote.read("$FOLDER/$id.json")?.contentEquals(text) != true) throw RemoteProblem.Busy(0)
        return "$id.json" to info
    }

    /** The last two days, and one that is about a week old. Another one is on its way to becoming that (BACK-2). */
    private suspend fun trim(all: List<Pair<String, BackupInfo>>, today: Int) {
        val daily = all.filter { !it.second.beforeRestore }.sortedByDescending { it.second.day }; val keep = daily.take(2).toMutableSet(); val rest = daily.filter { it.second.day <= today }
        // Of this week and of the week before, the first one each. The older of both is always 7 to 13 days old.
        val week = Math.floorDiv(today, 7); for (w in listOf(week, week - 1)) rest.lastOrNull { Math.floorDiv(it.second.day, 7) == w }?.let(keep::add)
        // After a longer time without the app, there is none from the week before. Then the newest older one stays.
        if (rest.none { Math.floorDiv(it.second.day, 7) == week - 1 }) rest.firstOrNull { it.second.day < today - 1 && Math.floorDiv(it.second.day, 7) < week }?.let(keep::add)
        keep += all.filter { it.second.beforeRestore && nowMs() - it.second.atMs < 30 * 86_400_000L }.sortedByDescending { it.second.atMs }.take(2)
        // The list goes first: then half of a backup never looks like a whole one.
        for ((n, i) in all) if (keep.none { it.first == n }) { remote.delete("$FOLDER/$n"); i.parts.forEach { remote.delete("$FOLDER/${it.name}") } }
    }

    /** Files that must stay in OneDrive, because a backup needs them (BACK-4). Null: one of the lists could not be read, then nothing may be deleted. */
    suspend fun files(): Set<String>? { val out = HashSet<String>(); for (n in names()) out += (info(n) ?: return null).files; return out }

    override suspend fun list(): List<CloudBackup> = try { names().mapNotNull { n -> info(n)?.let { CloudBackup(n, it.atMs, it.device, it.bytes, it.beforeRestore) } }.sortedByDescending { it.atMs } } catch (e: RemoteProblem) { throw ExpectedProblem("The backups are in OneDrive, and OneDrive can’t be reached right now.", e) }

    override suspend fun restore(id: String, says: (String, Float?) -> Unit): String = busy.withLock {
        try {
            says("Checking OneDrive…", null)
            // Everything that the other devices have sent already is part of the state that is saved first.
            if (!sync()) throw ExpectedProblem("Restoring needs a working connection to OneDrive. Nothing was changed.")
            val info = info(id) ?: throw ExpectedProblem("This backup can’t be read. Nothing was changed. Please choose another one.")
            says("Saving how it is now…", null); val before = write(true).first
            temporary { then ->
                for ((i, p) in info.parts.withIndex()) {
                    says("Getting the backup…", i.toFloat() / info.parts.size); val b = remote.read("$FOLDER/${p.name}")
                    val ops = b?.takeIf { sha(it) == p.sha }?.let(OpFiles::unpack) ?: throw ExpectedProblem("This backup is damaged. Nothing was changed. Please choose another one.")
                    then.mergeSnapshot(ops, null)
                }
                then.mergeSnapshot(emptyList(), seenOf(info.seen)); restorer.restore(then) { says("Restoring…", it) }
            }
            says("Sending it to your other devices…", null); sync(); before
        } catch (e: CancellationException) { throw e } catch (e: RemoteProblem) { throw ExpectedProblem("The connection to OneDrive was lost. Nothing was changed.", e) }
    }

    private fun sha(b: ByteArray) = OpFiles.sha(b).joinToString("") { "%02x".format(it) }
    companion object { const val FOLDER = "v1/backups" }
}
