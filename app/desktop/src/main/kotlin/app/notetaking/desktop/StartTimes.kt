package app.notetaking.desktop

import java.io.File

/** Where the time goes at the start, in milliseconds since the program was started. The last start is in `data/logs/start-times.txt`. */
object StartTimes {
    private val begin = ProcessHandle.current().info().startInstant().map { it.toEpochMilli() }.orElseGet { System.currentTimeMillis() }
    private val marks = ArrayList<String>()
    @Synchronized fun mark(what: String) { marks += "${System.currentTimeMillis() - begin} ms  $what" }
    @Synchronized fun write(f: File) = f.writeText(marks.joinToString("\n") + "\n")
}
