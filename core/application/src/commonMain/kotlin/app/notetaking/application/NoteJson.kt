package app.notetaking.application

import app.notetaking.domain.edit.Edits
import app.notetaking.domain.edit.visibleLines
import app.notetaking.domain.model.ObjectState
import app.notetaking.domain.model.PageState
import kotlinx.serialization.json.*
import kotlin.math.roundToInt

/**
 * A note as ordinary JSON for "Export everything" (SAVE-6). The format is described in docs/export-format.md. It shows
 * what is visible: erased parts are gone and everything stands where it was moved to.
 */
fun noteJson(name: String, pages: List<Pair<PageState, List<ObjectState>>>, fileName: (String) -> String?): String = buildJsonObject {
    put("format", "notetaking-app-note"); put("version", 1); put("unit", "1/100 mm"); put("name", name)
    putJsonArray("pages") { for ((p, objects) in pages) addJsonObject {
        val area = if (p.isBoard) Edits.used(objects) else p.rect
        put("type", if (p.isBoard) "whiteboard" else p.type.name.lowercase()); putJsonObject("area") { put("left", area.x0); put("top", area.y0); put("right", area.x1); put("bottom", area.y1) }
        p.slide?.let { s -> putJsonObject("slide") { put("file", fileName(s.file)); put("page", s.index + 1); put("width", s.width); put("height", s.height) } }
        putJsonArray("objects") { for (o in objects.filter { it.isShown }.sortedWith(ObjectState.DRAW_ORDER)) addJsonObject {
            val c = o.content!!; fun color(v: Int) = "#" + (v and 0xFFFFFF).toString(16).padStart(6, '0')
            // Each line is one list: x, y and thickness of every point.
            fun lines() = putJsonArray("lines") { for (l in o.visibleLines()) { val t = l.transformed(o.transform); add(buildJsonArray { for (i in 0 until t.size) { add(t.x[i]); add(t.y[i]); add(t.width[i]) } }) } }
            fun corners(x0: Int, y0: Int, x1: Int, y1: Int) = putJsonArray("corners") { for ((x, y) in listOf(x0 to y0, x1 to y0, x1 to y1, x0 to y1)) add(buildJsonArray { add(o.transform.x(x.toDouble(), y.toDouble()).roundToInt()); add(o.transform.y(x.toDouble(), y.toDouble()).roundToInt()) }) }
            when {
                c.ink != null -> { put("kind", "ink"); put("color", color(c.ink!!.color)); put("writtenAt", c.ink!!.writtenMs); lines() }
                c.shape != null -> { put("kind", "shape"); put("shape", o.shape!!.kind); put("color", color(o.shape!!.color)); lines() }
                c.image != null -> { put("kind", "image"); put("file", fileName(c.image!!.file.hash)); o.box!!.let { corners(it.x0, it.y0, it.x1, it.y1) } }
                else -> { put("kind", "text"); putJsonArray("versions") { for (v in o.text.sorted) add(v.value.text) }; put("letterHeight", o.text.sorted.firstOrNull()?.value?.size ?: 0); o.box?.let { corners(it.x0, it.y0, it.x1, it.y1) } }
            }
        } }
    } }
}.toString()
