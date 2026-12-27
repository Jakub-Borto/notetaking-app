package app.notetaking.ui.canvas

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntSize
import app.notetaking.application.FileStore
import app.notetaking.domain.model.FileRef
import app.notetaking.domain.model.SlideRef
import kotlinx.coroutines.*

/** Reads a picture, turned the right way up and not much larger than [maxSide]. Null when it is damaged. */
expect fun decodePicture(path: String, maxSide: Int): ImageBitmap?
/** Width and height as seen, or null when the file is no picture. */
expect fun pictureSize(path: String): IntSize?

/** Draws a page of a PDF. Implemented in `data:pdf`. */
fun interface SlideRenderer { suspend fun render(file: String, index: Int, width: Int): ImageBitmap? }

/**
 * Pictures for the tiles, in the size that is needed, read in the background. The drawing threads ask, get the best
 * that is there, and are told to draw again when something better has arrived.
 */
class Pictures(private val files: () -> FileStore?, private val slides: () -> SlideRenderer?, private val scope: CoroutineScope, private val workers: CoroutineDispatcher, private val onError: (Throwable) -> Unit) : PictureSource {
    private data class Key(val file: String, val index: Int, val size: Int)
    private class Entry(val image: ImageBitmap, var used: Long)
    private val lock = Any()
    private val ready = HashMap<Key, Entry>(); private val running = HashSet<Key>(); private val missing = HashSet<String>()
    private var tick = 0L; private var bytes = 0L
    /** Goes up when something new is ready, for screens that show pictures directly. */
    var version by androidx.compose.runtime.mutableIntStateOf(0); private set
    /** Called on the main thread with the hash of a file that can be drawn better now. */
    var onReady: (String) -> Unit = {}

    override fun image(file: FileRef, pixels: Int) = get(file.hash, -1, pixels.coerceIn(1, 4096)) { path, size -> decodePicture(path, size) }
    override fun slide(slide: SlideRef, pixelsPerUnit: Double) = get(slide.file, slide.index, (slide.width * pixelsPerUnit).toInt().coerceIn(1, 4096)) { path, size -> slides()?.render(path, slide.index, size) }
    override fun slideText(slide: SlideRef) = if (files()?.path(slide.file) == null) "Slide ${slide.index + 1}, waiting for OneDrive" else "Slide ${slide.index + 1}"

    override fun imageText(file: FileRef) = if (files().let { it != null && it.path(file.hash) == null }) "Waiting for this picture" else null

    override suspend fun imageNow(file: FileRef, pixels: Int) = now(file.hash, -1, pixels.coerceIn(1, 4096)) { path, size -> decodePicture(path, size) }
    override suspend fun slideNow(slide: SlideRef, pixelsPerUnit: Double) = now(slide.file, slide.index, (slide.width * pixelsPerUnit).toInt().coerceIn(1, 4096)) { path, size -> slides()?.render(path, slide.index, size) }

    /** Not kept, because it is needed only once. What is there already in this size or larger is used. */
    private suspend fun now(file: String, index: Int, pixels: Int, load: suspend (String, Int) -> ImageBitmap?): ImageBitmap? {
        val size = size(pixels); synchronized(lock) { ready.entries.filter { it.key.file == file && it.key.index == index && it.key.size >= size }.minByOrNull { it.key.size }?.let { return it.value.image } }
        val path = files()?.path(file) ?: return null
        return try { withContext(workers) { load(path, size) } } catch (e: CancellationException) { throw e } catch (e: Exception) { onError(e); null }
    }
    /** Sizes in steps, so that zooming a little does not read everything again. */
    private fun size(pixels: Int): Int { var size = 256; while (size < pixels) size = size * 3 / 2; return size }

    /** What is there already, without starting to read. For places that pass by quickly. */
    fun ready(file: String, index: Int): ImageBitmap? = synchronized(lock) { ready.entries.filter { it.key.file == file && it.key.index == index }.maxByOrNull { it.key.size }?.value?.also { it.used = ++tick }?.image }

    private fun get(file: String, index: Int, pixels: Int, load: suspend (String, Int) -> ImageBitmap?): ImageBitmap? {
        val size = size(pixels); val key = Key(file, index, size)
        synchronized(lock) {
            tick++
            ready[key]?.let { it.used = tick; return it.image }
            if (running.add(key)) scope.launch { read(key, load) }
            return ready.entries.filter { it.key.file == file && it.key.index == index }.minByOrNull { kotlin.math.abs(it.key.size - size) }?.value?.also { it.used = tick }?.image
        }
    }

    private suspend fun read(key: Key, load: suspend (String, Int) -> ImageBitmap?) {
        try {
            val path = files()?.path(key.file) ?: run { synchronized(lock) { missing += key.file }; return }
            val image = withContext(workers) { load(path, key.size) } ?: return
            synchronized(lock) {
                ready[key] = Entry(image, tick); bytes += image.width * 4L * image.height
                while (bytes > LIMIT && ready.size > 1) { val old = ready.entries.filter { it.key != key }.minByOrNull { it.value.used } ?: break; ready.remove(old.key); bytes -= old.value.image.width * 4L * old.value.image.height }
            }
            version++; onReady(key.file)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { onError(e) } finally { synchronized(lock) { running.remove(key) } }
    }

    /** A file has arrived from the other device. */
    fun arrived(file: String) { if (synchronized(lock) { missing.remove(file) }) { version++; onReady(file) } }

    private companion object { const val LIMIT = 220_000_000L }
}

/** The colors of a small picture as numbers. */
expect fun pixelsOf(image: ImageBitmap): app.notetaking.application.Pixels
