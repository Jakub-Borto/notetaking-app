package app.notetaking.ui.canvas

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import app.notetaking.application.Cache
import app.notetaking.application.Store
import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.model.Id
import app.notetaking.domain.model.ObjectState
import app.notetaking.domain.model.PageState
import kotlinx.coroutines.*
import kotlin.math.ceil
import kotlin.math.max

/** Draws a part of a page into a new picture. */
fun ObjectPainter.picture(page: PageState?, objects: List<ObjectState>, area: IntRect, width: Int, grid: Boolean = true, background: Boolean = true): ImageBitmap {
    val scale = width.toDouble() / area.width
    val image = ImageBitmap(width, max(1, ceil(area.height * scale).toInt())); val c = Canvas(image)
    c.scale(scale.toFloat(), scale.toFloat()); c.translate(-area.x0.toFloat(), -area.y0.toFloat())
    if (background) background(c, area, page, scale, grid)
    for (o in objects) if (o.isShown && o.bounds.touches(area)) draw(c, o, scale, (0.2 / scale).toFloat())
    return image
}

/** A small picture of every page, kept on the device (PERF-4). For cards, the page overview, the bin, and pages that are not ready yet. */
class Previews(private val store: Store, private val cache: Cache, private val scope: CoroutineScope, private val workers: CoroutineDispatcher, private val pictures: () -> PictureSource, private val texts: () -> TextPainter?, private val onError: (Throwable) -> Unit) {
    private val shown = mutableStateMapOf<Id, ImageBitmap>()
    private val order = LinkedHashSet<Id>(); private val jobs = HashMap<Id, Job>()

    /** Null while it is being made. The screen follows by itself. */
    fun of(page: Id): ImageBitmap? {
        val p = shown[page]
        if (p == null && page !in jobs) make(page, 0)
        return p
    }

    /** Pages with pictures that are still on their way from the other device. */
    private val waiting = HashMap<Id, Set<String>>()
    /** A file is here now. */
    fun arrived(file: String) { for (p in waiting.filterValues { file in it }.keys.toList()) make(p, 300) }

    /** Something on the page changed. A new preview follows when the user pauses. */
    fun changed(page: Id) { if (shown.containsKey(page) || page in jobs) make(page, 1200) }

    private fun make(page: Id, wait: Long) {
        jobs[page]?.cancel()
        jobs[page] = scope.launch {
            try {
                delay(wait)
                val state = store.page(page) ?: return@launch
                // Version 0.11 made previews of whiteboards too, as if they were pages.
                val name = "$page-${if (state.isBoard) "w" else LOOK}-${store.pageVersion(page)}.png"
                val image = cache.get(name)?.let { withContext(workers) { pictureOf(it) } } ?: run {
                    val objects = store.objects(page).filter { it.isShown }.sortedWith(ObjectState.DRAW_ORDER)
                    val r = app.notetaking.domain.edit.Edits.pictured(state, objects).let { if (it.height > it.width * 6) it.copy(y1 = it.y0 + it.width * 6) else it }
                    val loaded = Loaded.of(pictures(), state, objects, r, WIDTH.toDouble() / r.width)
                    val made = withContext(workers) { ObjectPainter({ loaded }, texts).picture(state, objects, r, WIDTH) }
                    cache.remove("$page-")
                    // With something missing it is only for now.
                    if (loaded.missing.isEmpty()) { waiting.remove(page); cache.put(name, withContext(workers) { made.toPng() }) } else waiting[page] = loaded.missing
                    made
                }
                shown[page] = image
                order.remove(page); order.add(page)
                while (order.size > KEEP) { val old = order.first(); order.remove(old); shown.remove(old) }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { onError(e) } finally { if (jobs[page] === coroutineContext[Job]) jobs.remove(page) }
        }
    }

    private companion object { /** Counts up when pages are drawn differently, so that old previews are made again. */ const val LOOK = "c"; const val WIDTH = 360; const val KEEP = 80 }
}
