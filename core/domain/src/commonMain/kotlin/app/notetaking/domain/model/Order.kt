package app.notetaking.domain.model

/**
 * Positions between other positions, so that inserting a page never renumbers the others.
 * They are texts that are compared letter by letter. A device-specific ending keeps two devices from ever
 * choosing exactly the same place.
 */
object Order {
    private const val DIGITS = "0123456789abcdefghijklmnopqrstuvwxyz"

    /** Something after [a] and before [b]. Null means the start or the end. */
    fun between(a: String?, b: String?, ending: String = ""): String {
        require(a == null || b == null || a < b) { "$a is not before $b" }
        val out = StringBuilder()
        var i = 0
        var open = b == null
        while (true) {
            val lo = a?.getOrNull(i)?.let(DIGITS::indexOf) ?: 0
            val hi = if (open) DIGITS.length else b!!.getOrNull(i)?.let(DIGITS::indexOf) ?: 0
            if (hi - lo > 1) {
                // At the end of the list small steps keep the texts short; in the middle, halves do.
                out.append(DIGITS[if (b == null) lo + 1 else (lo + hi) / 2])
                break
            }
            out.append(DIGITS[lo])
            if (hi > lo) open = true
            i++
        }
        // The last digit is already smaller than the one in b, so no ending can push it past b.
        // The zero leaves room for many more positions behind this one before the text has to get longer.
        return if (ending.isEmpty()) out.toString() else "${out}0$ending"
    }
}
