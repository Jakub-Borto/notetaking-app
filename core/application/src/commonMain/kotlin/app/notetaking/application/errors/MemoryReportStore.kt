package app.notetaking.application.errors

/** Keeps reports in memory. Used by tests and by the pen test build when the disk cannot be written. */
class MemoryReportStore : ReportStore {
    val saved = LinkedHashMap<String, ErrorReport>()
    val seen = HashSet<String>()
    override fun save(report: ErrorReport) { saved[report.id] = report; while (saved.size > MAX_REPORTS) saved.remove(saved.keys.first()) }
    override fun recent() = saved.values.reversed()
    override fun unseenCrashes() = saved.values.filter { it.crashed && it.id !in seen }
    override fun markSeen(id: String) { seen += id }
}
