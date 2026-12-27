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
    @Test fun `REC-3 playing, seeking and speed on the laptop, without a sound`() = runBlocking {
        // The computers of GitHub have no sound output.
        if (System.getenv("CI") != null || !System.getProperty("os.name").startsWith("Windows")) return@runBlocking
        val folder = Files.createTempDirectory("play").toFile(); val f = AudioFormat(16000f, 16, 1, true, false); val n = 16000 * 6; val b = ByteArray(n * 2) { i -> val s = (sin(i / 2 * .1) * 9000).toInt(); (if (i % 2 == 0) s else s shr 8).toByte() }
        val stored = File(folder, "abcdef"); AudioSystem.write(AudioInputStream(ByteArrayInputStream(b), f, n.toLong()), AudioFileFormat.Type.WAVE, stored)
        val a = LaptopAudio(File(folder, "t"), muted = true); assertEquals(6000.0, a.duration(stored.path, "wav").toDouble(), 100.0)
        val p = a.player(stored.path, "wav"); p.speed(2f); p.play(); delay(1500); val at = p.state.value; assertTrue(at.playing && at.positionMs in 1500..3800, "${at.positionMs}"); assertEquals(2f, at.speed)
        p.pause(); delay(300); p.seek(5000); delay(500); assertEquals(5000.0, p.state.value.positionMs.toDouble(), 150.0); assertFalse(p.state.value.playing); p.close()
        assertFailsWith<ExpectedProblem> { a.duration(stored.path, "ogg") }; File(folder, "bad").writeText("not sound"); assertFailsWith<ExpectedProblem> { a.duration(File(folder, "bad").path, "mp3") }; Unit
    }
}
