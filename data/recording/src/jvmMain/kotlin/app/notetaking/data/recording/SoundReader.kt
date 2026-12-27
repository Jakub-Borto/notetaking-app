package app.notetaking.data.recording

import app.notetaking.application.WaveMeter
import app.notetaking.application.Waves
import com.sun.jna.*
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.LongByReference
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary
import java.io.File
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.UnsupportedAudioFileException

/** Reads the samples of a whole file as fast as possible. [check] is called again and again and throws when nobody wants the result any more. */
internal class SoundReader(private val check: () -> Unit) {
    private var told = System.nanoTime()
    private fun tell(m: WaveMeter, part: (Waves) -> Unit) { check(); if (System.nanoTime() - told > 400_000_000) { told = System.nanoTime(); part(m.soFar()) } }

    /** Null when Java does not know this kind of file. */
    fun withJava(f: File, part: (Waves) -> Unit): Waves? = try {
        AudioSystem.getAudioInputStream(f).use { raw ->
            val has = raw.format; val want = AudioFormat(AudioFormat.Encoding.PCM_SIGNED, has.sampleRate, 16, has.channels, has.channels * 2, has.sampleRate, false)
            if (!AudioSystem.isConversionSupported(want, has)) return null
            AudioSystem.getAudioInputStream(want, raw).use { s ->
                val m = WaveMeter(want.sampleRate.toInt(), want.channels); val b = ByteArray(want.frameSize * 16384); val shorts = ShortArray(b.size / 2)
                while (true) { val n = s.readNBytes(b, 0, b.size); if (n <= 0) break; for (i in 0 until n / 2) shorts[i] = ((b[2 * i].toInt() and 0xFF) or (b[2 * i + 1].toInt() shl 8)).toShort(); m.add(shorts, n / 2); tell(m, part) }
                m.finish()
            }
        }
    } catch (e: UnsupportedAudioFileException) { null }

    /**
     * With Media Foundation, the part of Windows that also plays these files. Its objects are called through their
     * tables of functions, in the order of the official header files. Null when Windows cannot read the file.
     */
    fun withWindows(f: File, part: (Waves) -> Unit): Waves? {
        if (!Platform.isWindows()) return null
        val com = Ole.INSTANCE.CoInitializeEx(null, 0)
        try {
            if (Plat.INSTANCE.MFStartup(0x00020070, 1) < 0) return null
            try { return read(f, part) } finally { Plat.INSTANCE.MFShutdown() }
        } finally { if (com >= 0) Ole.INSTANCE.CoUninitialize() }
    }

    private fun read(f: File, part: (Waves) -> Unit): Waves? {
        val made = PointerByReference(); if (ReadWrite.INSTANCE.MFCreateSourceReaderFromURL(WString(f.absolutePath), null, made) < 0) return null
        val reader = made.value
        try {
            reader.call(4, ALL, 0); if (reader.call(4, AUDIO, 1) < 0) return null
            val type = PointerByReference().also { if (Plat.INSTANCE.MFCreateMediaType(it) < 0) return null }.value
            try { type.call(24, MAJOR_TYPE, SOUND); type.call(24, SUBTYPE, PCM); type.call(21, BITS, 16); if (reader.call(7, AUDIO, null, type) < 0) return null } finally { type.call(2) }
            val real = PointerByReference().also { if (reader.call(6, AUDIO, it) < 0) return null }.value
            val m = try { val rate = IntByReference(); val channels = IntByReference(); if (real.call(7, RATE, rate) < 0 || real.call(7, CHANNELS, channels) < 0) return null; WaveMeter(rate.value, channels.value) } finally { real.call(2) }
            val flags = IntByReference(); val sample = PointerByReference(); val buffer = PointerByReference(); val data = PointerByReference(); val size = IntByReference(); val index = IntByReference(); val time = LongByReference(); var shorts = ShortArray(8192)
            while (true) {
                sample.value = null; if (reader.call(9, AUDIO, 0, index, flags, time, sample) < 0 || flags.value and 1 != 0) return null
                sample.value?.let { s ->
                    try {
                        if (s.call(41, buffer) < 0) return null
                        val b = buffer.value
                        try { if (b.call(3, data, null, size) < 0) return null; val n = size.value / 2; if (n > shorts.size) shorts = ShortArray(n); data.value.read(0, shorts, 0, n); b.call(4); m.add(shorts, n) } finally { b.call(2) }
                    } finally { s.call(2) }
                }
                tell(m, part); if (flags.value and 2 != 0) return m.finish()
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
