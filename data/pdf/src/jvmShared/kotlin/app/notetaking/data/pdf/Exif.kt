package app.notetaking.data.pdf

import java.io.DataInputStream
import java.io.File

/** Cameras often store photos sideways, with a note on how to turn them. PDFs do not know that note. */
internal object Exif {
    fun isUpright(f: File): Boolean = orientation(f).let { it == 1 || it == 0 }

    /** 1 is upright, 0 means that the file says nothing. */
    fun orientation(f: File): Int = DataInputStream(f.inputStream().buffered()).use { d ->
        if (d.readUnsignedShort() != 0xFFD8) return 0
        while (true) {
            val marker = try { d.readUnsignedShort() } catch (e: java.io.EOFException) { return 0 }
            if (marker == 0xFFDA || marker and 0xFF00 != 0xFF00) return 0
            val length = d.readUnsignedShort() - 2; if (length < 0) return 0
            val data = d.readNBytes(length); if (data.size < length) return 0
            if (marker == 0xFFE1 && length > 14 && String(data, 0, 4, Charsets.ISO_8859_1) == "Exif") return tiff(data)
        }
        @Suppress("UNREACHABLE_CODE") 0
    }

    private fun tiff(b: ByteArray): Int {
        val little = b[6] == 'I'.code.toByte()
        fun at(i: Int) = if (i in b.indices) b[i].toInt() and 0xFF else 0
        fun short(i: Int) = if (little) at(i) or (at(i + 1) shl 8) else (at(i) shl 8) or at(i + 1)
        fun int(i: Int) = if (little) short(i) or (short(i + 2) shl 16) else (short(i) shl 16) or short(i + 2)
        val dir = 6 + int(10); for (k in 0 until short(dir).coerceAtMost(200)) { val e = dir + 2 + k * 12; if (short(e) == 0x0112) return short(e + 8) }
        return 0
    }
}
