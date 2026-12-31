package app.notetaking.application

import app.notetaking.domain.ink.DEFAULT_PENS
import app.notetaking.domain.ink.PenSettings
import app.notetaking.domain.model.Id
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

enum class Detail { Sharpest, Balanced, Fastest }

/** Choices of this device. They are saved in the database but never synced. */
@Serializable
data class DeviceSettings(
    val pens: List<PenSettings> = DEFAULT_PENS,
    val activePen: Int = 0,
    /** 0 gives an even line, 1 the strongest difference. The user prefers a light one. */
    val pressure: Float = 0.25f,
    val eraserSize: Int = 500,
    val snap: Boolean = true,
    /** Stored under a new name since "Sharpest" is the standard, so that a device with the old standard gets it too (SET-4). */
    @kotlinx.serialization.SerialName("drawingDetail") val detail: Detail = Detail.Sharpest,
    val quickSync: Boolean = false,
    val expanded: Set<Id> = emptySet(),
    val tipsSeen: Set<String> = emptySet(),
    val firstStartDone: Boolean = false,
    /** The version that ran last on this device. Empty before 0.9.1. */
    val lastVersion: String = "",
    val navigation: Navigation = Navigation(),
    /** The study day on which "Goal done" was shown. It comes once a day (GOAL-5). */
    val goalShown: Int = -1,
    /** "Later" for the next lecture, by subject: quiet until the next study day (QUEUE-6). */
    val offerLater: Map<Id, Int> = emptyMap(),
)

class Prefs(private val store: Store) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true }
    private val writing = Mutex()
    val settings = MutableStateFlow(DeviceSettings())

    suspend fun load() { read("settings", DeviceSettings.serializer())?.let { settings.value = it } }

    /** Shown at once, saved right after. [shown] runs in between: what is open uses the new value without waiting for the disk. */
    suspend fun update(shown: () -> Unit = {}, change: (DeviceSettings) -> DeviceSettings) {
        val next = change(settings.value)
        if (next == settings.value) return
        settings.value = next; shown()
        writing.withLock { store.setSetting("settings", json.encodeToString(DeviceSettings.serializer(), settings.value)) }
    }

    suspend fun binnedSince(): Map<Id, Long> = read("binnedSince", TIMES) ?: emptyMap()
    suspend fun setBinnedSince(m: Map<Id, Long>) = store.setSetting("binnedSince", json.encodeToString(TIMES, m))

    /** When the bin was last looked at, and when the clock last jumped. */
    suspend fun binClock(): Pair<Long, Long>? = store.setting("binClock")?.split(',')?.mapNotNull { it.toLongOrNull() }?.takeIf { it.size == 2 }?.let { it[0] to it[1] }
    suspend fun setBinClock(c: Pair<Long, Long>) = store.setSetting("binClock", "${c.first},${c.second}")

    /** Settings that cannot be read are not worth stopping the app for: the defaults are used. */
    private suspend fun <T> read(key: String, type: KSerializer<T>): T? = store.setting(key)?.let { try { json.decodeFromString(type, it) } catch (e: IllegalArgumentException) { null } }
    private companion object { val TIMES = MapSerializer(String.serializer(), Long.serializer()) }
}
