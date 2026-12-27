package app.notetaking.data.recording

import app.notetaking.application.WaveMeter
import app.notetaking.application.Waves
import app.notetaking.application.partBefore
import com.sun.jna.*
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.LongByReference
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary
import java.io.File
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.UnsupportedAudioFileException

/** Reads the sound between two seconds of a file. [check] is called again and again and throws when nobody wants the result any more. */
internal class SoundReader(private val from: Int, to: Int, private val check: () -> Unit) {
    private val wanted = (to - from) * Waves.PER_SECOND
    private fun WaveMeter?.result() = Waves((this?.finish()?.loudness ?: ByteArray(0)).let { if (it.size > wanted) it.copyOf(wanted) else it })

    /** Null when Java does not know this kind of file. */
    fun withJava(f: File): Waves? = try {
        AudioSystem.getAudioInputStream(f).use { raw ->
            val has = raw.format; val want = AudioFormat(AudioFormat.Encoding.PCM_SIGNED, has.sampleRate, 16, has.channels, has.channels * 2, has.sampleRate, false)
            if (!AudioSystem.isConversionSupported(want, has)) return null
            var skip = from.toLong() * has.frameRate.toLong() * has.frameSize; while (skip > 0) { val n = raw.skip(skip); if (n <= 0) break; skip -= n }; if (skip > 0) return Waves(ByteArray(0))
            AudioSystem.getAudioInputStream(want, raw).use { s ->
                val m = WaveMeter(want.sampleRate.toInt(), want.channels); val b = ByteArray(want.frameSize * 16384); val shorts = ShortArray(b.size / 2)
                while (m.count < wanted) { check(); val n = s.readNBytes(b, 0, b.size); if (n <= 0) break; for (i in 0 until n / 2) shorts[i] = ((b[2 * i].toInt() and 0xFF) or (b[2 * i + 1].toInt() shl 8)).toShort(); m.add(shorts, n / 2) }
                m.result()
            }
        }
    } catch (e: UnsupportedAudioFileException) { null }

    /**
     * With Media Foundation, the part of Windows that also plays these files. Its objects are called through their
     * tables of functions, in the order of the official header files. Null when Windows cannot read the file.
     */
    fun withWindows(f: File): Waves? {
        if (!Platform.isWindows()) return null
        val com = Ole.INSTANCE.CoInitializeEx(null, 0)
        try {
            if (Plat.INSTANCE.MFStartup(0x00020070, 1) < 0) return null
            try { return read(f) } finally { Plat.INSTANCE.MFShutdown() }
        } finally { if (com >= 0) Ole.INSTANCE.CoUninitialize() }
    }

    private fun read(f: File): Waves? {
        val made = PointerByReference(); if (ReadWrite.INSTANCE.MFCreateSourceReaderFromURL(WString(f.absolutePath), null, made) < 0) return null
        val reader = made.value
        try {
            reader.call(4, ALL, 0); if (reader.call(4, AUDIO, 1) < 0) return null
            val type = PointerByReference().also { if (Plat.INSTANCE.MFCreateMediaType(it) < 0) return null }.value
            try { type.call(24, MAJOR_TYPE, SOUND); type.call(24, SUBTYPE, PCM); type.call(21, BITS, 16); if (reader.call(7, AUDIO, null, type) < 0) return null } finally { type.call(2) }
            val real = PointerByReference().also { if (reader.call(6, AUDIO, it) < 0) return null }.value
            val rate = IntByReference(); val channels = IntByReference(); try { if (real.call(7, RATE, rate) < 0 || real.call(7, CHANNELS, channels) < 0) return null } finally { real.call(2) }
            // One second earlier, because MP3 decoders are silent until they have heard a little. In steps of 100 nanoseconds, as a "variant": the kind (20 is a long whole number), then the value.
            if (from > 0) { val place = Memory(24); place.clear(); place.setShort(0, 20); place.setLong(8, (from - 1) * 10_000_000L); val plain = Memory(16); plain.clear(); /* Refused only behind the end of the file. */ if (reader.call(8, plain, place) < 0) return Waves(ByteArray(0)) }
            var m: WaveMeter? = null
            val flags = IntByReference(); val sample = PointerByReference(); val buffer = PointerByReference(); val data = PointerByReference(); val size = IntByReference(); val index = IntByReference(); val time = LongByReference(); var shorts = ShortArray(8192)
            while (true) {
                sample.value = null; if (reader.call(9, AUDIO, 0, index, flags, time, sample) < 0 || flags.value and 1 != 0) return null
                sample.value?.let { s ->
                    try {
                        if (s.call(41, buffer) < 0) return null
                        val b = buffer.value
                        try { if (b.call(3, data, null, size) < 0) return null; val n = size.value / 2; if (n > shorts.size) shorts = ShortArray(n); data.value.read(0, shorts, 0, n); b.call(4)
                            val skip = partBefore(from * 1_000_000L, time.value / 10, rate.value, channels.value); if (skip < n) (m ?: WaveMeter(rate.value, channels.value).also { m = it }).add(shorts, n, skip) } finally { b.call(2) }
                    } finally { s.call(2) }
                }
                check(); if (flags.value and 2 != 0 || (m?.count ?: 0) >= wanted) return m.result()
            }
        } finally { reader.call(2) }
    }

    /** Calls function number [n] of an object. Number 2 always lets go of it. */
    private fun Pointer.call(n: Int, vararg args: Any?): Int = com.sun.jna.Function.getFunction(getPointer(0).getPointer(n * Native.POINTER_SIZE.toLong()), com.sun.jna.Function.ALT_CONVENTION).invokeInt(arrayOf(this, *args))

    private interface Ole : StdCallLibrary { fun CoInitializeEx(reserved: Pointer?, how: Int): Int; fun CoUninitialize(); companion object { val INSTANCE: Ole by lazy { Native.load("ole32", Ole::class.java) } } }
    private interface Plat : StdCallLibrary { fun MFStartup(version: Int, flags: Int): Int; fun MFShutdown(): Int; fun MFCreateMediaType(type: PointerByReference): Int; companion object { val INSTANCE: Plat by lazy { Native.load("mfplat", Plat::class.java) } } }
    private interface ReadWrite : StdCallLibrary { fun MFCreateSourceReaderFromURL(url: WString, attributes: Pointer?, reader: PointerByReference): Int; companion object { val INSTANCE: ReadWrite by lazy { Native.load("mfreadwrite", ReadWrite::class.java) } } }

    private companion object {
        const val ALL = -2; const val AUDIO = -3
        /** The names of Media Foundation, written without their usual dashes. */
        fun name(hex: String): Pointer { val b = ByteArray(16) { hex.substring(2 * it, 2 * it + 2).toInt(16).toByte() }; for ((x, y) in listOf(0 to 3, 1 to 2, 4 to 5, 6 to 7)) { val t = b[x]; b[x] = b[y]; b[y] = t }; return Memory(16).also { it.write(0, b, 0, 16) } }
        val MAJOR_TYPE = name("48eba18ef8c94687bf110a74c9f96a8f"); val SUBTYPE = name("f7e34c9a42e84714b74bcb29d72c35e5")
        val SOUND = name("7364756100000010800000aa00389b71"); val PCM = name("0000000100000010800000aa00389b71")
        val CHANNELS = name("37e48bf5645e4c5b89deada9e29b696a"); val RATE = name("5faeeae702904c319e8ac534f68d9dba"); val BITS = name("f2deb57f40fa4764aa33ed4f2d1ff669")
    }
}
