package app.notetaking.application.errors

/**
 * Removes everything private from a text before it can reach a report or a log.
 * Known names (folders, notes, files) are replaced by their IDs.
 */
class Redactor {
    @kotlin.concurrent.Volatile private var names: List<Pair<String, String>> = emptyList()

    /** [idsByName]: everything the user has named, with the ID that may be shown instead. */
    fun setNames(idsByName: Map<String, String>) {
        names = idsByName.entries.filter { it.key.length >= 3 }.sortedByDescending { it.key.length }.map { it.key to "<${it.value.take(8)}>" }
    }

    fun clean(text: String): String {
        var out = text
        for ((name, id) in names) if (out.contains(name)) out = out.replace(name, id)
        for ((pattern, with) in PATTERNS) out = pattern.replace(out, with)
        return out
    }

    private companion object {
        val PATTERNS = listOf(
            Regex("""eyJ[\w-]{8,}\.[\w-]+(\.[\w-]*)?""") to "<token>",
            Regex("""(?i)(bearer|access_token|refresh_token|client_id|code|secret|password)(["'\s:=]+)[^\s"'&,}]{6,}""") to "$1$2<hidden>",
            Regex("""[\w.+-]+@[\w-]+\.[\w.-]+""") to "<email>",
            Regex("""\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\b""") to "<guid>",
            // Folder paths can contain the user's name. The file name at the end can be a note's name.
            Regex("""[A-Za-z]:[\\/](?:[^\\/:*?"<>|\r\n()]+[\\/])*[^\\/:*?"<>|\r\n\s()]*""") to "<path>",
            Regex("""(?<![\w.<])/(?:data|storage|sdcard|home|Users)/[^\s:)"']+""") to "<path>",
            Regex("""content://[^\s)"']+""") to "<uri>",
            Regex("""https?://[^\s)"']+\?[^\s)"']+""") to "<url>",
            Regex("""\b[A-Za-z0-9+/_-]{60,}={0,2}""") to "<long value>",
        )
    }
}
