package app.notetaking.data.recording

import app.notetaking.application.errors.ExpectedProblem
import kotlinx.coroutines.*
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import javax.sound.sampled.*
import kotlin.math.sin
import kotlin.test.*

class PlayTest {
    /** Two seconds of silence, two loud ones, two quiet ones. */
    private fun check(w: app.notetaking.application.Waves, what: String) {
        assertEquals(300.0, w.loudness.size.toDouble(), 10.0, "$what: 50 values per second"); fun at(second: Double) = w.loudness[(second * 50).toInt()].toInt() and 0xFF
        assertTrue(at(1.0) < 20, "$what: silence ${at(1.0)}"); assertTrue(at(3.0) > 170, "$what: loud ${at(3.0)}"); assertTrue(at(5.0) in 40..110, "$what: quiet ${at(5.0)}"); assertTrue(at(2.3) > 170 && at(4.3) < 110, "$what: at the right time")
    }

    @Test fun `REC-6 sound waves of WAV, M4A and MP3 files`() = runBlocking {
        val folder = Files.createTempDirectory("waves").toFile(); val a = LaptopAudio(File(folder, "t"), muted = true); val f = AudioFormat(22050f, 16, 2, true, false); val n = 22050 * 6
        val b = ByteArray(n * 4) { i -> val t = i / 4 / 22050.0; val s = ((if (t < 2) 0.0 else if (t < 4) .8 else .1) * sin(t * 2765) * 32767).toInt(); (if (i % 2 == 0) s else s shr 8).toByte() }
        val wav = File(folder, "steps"); AudioSystem.write(AudioInputStream(ByteArrayInputStream(b), f, n.toLong()), AudioFileFormat.Type.WAVE, wav); check(a.waves(wav.path, "wav", 0, 30), "WAV"); part(a, wav, "wav")
        File(folder, "bad").writeText("not sound"); for (e in listOf("wav", "m4a", "ogg")) assertFailsWith<ExpectedProblem> { a.waves(File(folder, "bad").path, e, 0, 30) }
        if (System.getProperty("os.name").startsWith("Windows") && System.getenv("CI") == null) for (e in listOf("m4a", "mp3")) { val g = File(folder, "steps-$e"); g.writeBytes(PlayTest::class.java.getResourceAsStream("/steps.$e")!!.readBytes()); check(a.waves(g.path, e, 0, 30), e); part(a, g, e) }
    }

    /** Only from second 3 to second 5: loud, then quiet, changing exactly in the middle. */
    private suspend fun part(a: LaptopAudio, f: File, e: String) {
        val w = a.waves(f.path, e, 3, 5).loudness.map { it.toInt() and 0xFF }; assertEquals(100, w.size, e); assertTrue(w.subList(3, 46).all { it > 150 } && w.subList(54, 98).all { it in 40..110 }, "$e: $w")
        assertTrue(a.waves(f.path, e, 5, 30).loudness.size in 45..56, "$e: only what is there"); assertEquals(0, a.waves(f.path, e, 60, 90).loudness.size, "$e: behind the end there is nothing")
    }

    @Test fun `REC-6 thirty seconds out of the middle of an hour are there at once`() = runBlocking {
        val folder = Files.createTempDirectory("hour").toFile(); val a = LaptopAudio(File(folder, "t"), muted = true); val f = AudioFormat(16000f, 16, 1, true, false); val n = 16000L * 3600; val wav = File(folder, "hour")
        val same = object : java.io.InputStream() { var left = n * 2; override fun read() = if (left-- > 0) 7 else -1; override fun read(b: ByteArray, o: Int, l: Int): Int { if (left <= 0) return -1; val k = minOf(l.toLong(), left).toInt(); b.fill(7, o, o + k); left -= k; return k } }
        AudioSystem.write(AudioInputStream(same, f, n), AudioFileFormat.Type.WAVE, wav); val start = System.nanoTime(); val w = a.waves(wav.path, "wav", 1800, 1830); val ms = (System.nanoTime() - start) / 1_000_000
        println("RESULT 30 seconds of sound: $ms ms"); assertEquals(1500, w.loudness.size); assertTrue(ms < 1500); folder.deleteRecursively(); Unit
    }

    @Test fun `REC-3 playing, seeking and speed on the laptop, without a sound`() = runBlocking {
        // The computers of GitHub have no sound output.
        if (System.getenv("CI") != null || !System.getProperty("os.name").startsWith("Windows")) return@runBlocking
        val folder = Files.createTempDirectory("play").toFile(); val f = AudioFormat(16000f, 16, 1, true, false); val n = 16000 * 6; val b = ByteArray(n * 2) { i -> val s = (sin(i / 2 * .1) * 9000).toInt(); (if (i % 2 == 0) s else s shr 8).toByte() }
        val stored = File(folder, "abcdef"); AudioSystem.write(AudioInputStream(ByteArrayInputStream(b), f, n.toLong()), AudioFileFormat.Type.WAVE, stored)
        val a = LaptopAudio(File(folder, "t"), muted = true); assertEquals(6000.0, a.duration(stored.path, "wav").toDouble(), 100.0)
        val p = a.player(stored.path, "wav"); p.speed(2f); p.play(); delay(1500); val at = p.state.value; assertTrue(at.playing && at.positionMs in 1500..3800, "${at.positionMs}"); assertEquals(2f, at.speed)
        p.pause(); delay(300); p.seek(5000); delay(500); assertEquals(5000.0, p.state.value.positionMs.toDouble(), 150.0); assertFalse(p.state.value.playing); p.close()
        // Jumping before it was ever played, and then it plays from there.
        val q = a.player(stored.path, "wav"); q.seek(3000); delay(600); assertEquals(3000.0, q.state.value.positionMs.toDouble(), 150.0, "A jump before the first Play counts"); assertFalse(q.state.value.playing); q.play(); delay(700); assertTrue(q.state.value.positionMs in 3200..4500, "${q.state.value.positionMs}")
        // After the end it is back at the beginning, and jumping works again.
        q.seek(5600); delay(1500); assertFalse(q.state.value.playing); assertTrue(q.state.value.positionMs < 200, "${q.state.value.positionMs}"); q.seek(2000); delay(500); assertEquals(2000.0, q.state.value.positionMs.toDouble(), 150.0); assertFalse(q.state.value.playing)
        // Pressed right after the end, while it still comes to rest: nothing the user asks for is lost.
        q.seek(5800); q.play(); val end = System.currentTimeMillis() + 3000; while (q.state.value.let { it.playing || it.positionMs != 0L } && System.currentTimeMillis() < end) delay(2); q.play(); delay(900); assertTrue(q.state.value.playing && q.state.value.positionMs in 200..1300, "${q.state.value.playing} ${q.state.value.positionMs}"); q.close()
        assertFailsWith<ExpectedProblem> { a.duration(stored.path, "ogg") }; File(folder, "bad").writeText("not sound"); assertFailsWith<ExpectedProblem> { a.duration(File(folder, "bad").path, "mp3") }; Unit
    }
}
