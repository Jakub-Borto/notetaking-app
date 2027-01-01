package app.notetaking.application

/** A file the user has chosen. It was copied to [path], which the app may delete afterwards. */
class PickedFile(val name: String, val path: String)

/** [Questions]: a zip or a JSON file from the chat (IMP-1). */
enum class Pick { Pdf, Image, Audio, Questions, /** An MD or text file for a prompt (AI-8). */ Text }

/** A finished file for the user, for example an exported PDF. */
class OutFile(val name: String, val path: String)

/** What only some of the devices can do. */
interface Platform {
    /** Touch and pen, not keyboard and mouse. Also true on a phone. */
    val isTablet: Boolean
    /** What this device is called in texts, and with a capital letter for the other devices. */
    val word: String get() = if (isTablet) "tablet" else "laptop"
    /** Not on a phone: there it would only be one more thing to understand (SYNC3-8). */
    val hasQuickSync: Boolean get() = true
    fun copyText(text: String)
    /** Returns after the picture is on the clipboard. */
    fun copyPicture(png: ByteArray)
    /** The clipboard still holds the picture from [copyPicture], and no other app has put something else there. */
    val ownsClipboard: Boolean
    /** A picture from the system clipboard. */
    suspend fun pastePicture(): PickedFile?
    /** Text from the system clipboard. */
    suspend fun pasteText(): String?
    suspend fun pick(kind: Pick, many: Boolean = false, /** The tablet copies what was chosen first. Its name, and from 0 to 1. */ copying: (String, Float) -> Unit = { _, _ -> }): List<PickedFile>
    /** Null when the device has no camera or the user cancelled. */
    suspend fun takePhoto(): PickedFile?
    /** The tablet opens the share menu, the laptop asks where to save. Returns a message for the user, or null when they cancelled. */
    suspend fun deliver(files: List<OutFile>, title: String): String?
    /** Shares the files. Only on the tablet and the phone (AI-3). */
    suspend fun handOver(folder: String, files: List<OutFile>)
    /** Puts a file into the user's Downloads folder and shows it there. Nothing that is there already is replaced. Returns its name. Only on the laptop (AI-3). */
    suspend fun toDownloads(file: OutFile): String = throw UnsupportedOperationException()
}
