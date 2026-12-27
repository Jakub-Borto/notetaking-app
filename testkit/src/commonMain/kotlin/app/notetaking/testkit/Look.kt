package app.notetaking.testkit

import app.notetaking.domain.geometry.Affine
import app.notetaking.domain.model.*

/** One page with some of everything, always the same. The tablet, Windows and the PDF have to show it alike. */
fun lookPage(note: Id, page: Id): List<Draft> {
    fun add(id: String, z: Long, c: Content, t: Affine = Affine.IDENTITY) = Draft(note, page, id, Change.ObjectAdd(z, c, t))
    fun shape(kind: String, x: Int, y: Int, w: Int, h: Int, color: Long, line: Int) = Content(shape = Shape(kind, app.notetaking.domain.shape.ShapeLibrary.place(app.notetaking.domain.shape.ShapeLibrary.kind(kind)!!, x, y, x + w, y + h), color.toInt(), line))
    return handwriting(note, page, 7, 8) + listOf(
        add("look1", 1000, shape("rectangle", 2000, 11200, 3000, 1800, 0xFFD0342C, 60)), add("look2", 1001, shape("circle", 6000, 11200, 1900, 1900, 0xFF1E8E4E, 40)), add("look3", 1002, shape("star-5", 9000, 11200, 2000, 2000, 0xFF8A3FD1, 30), Affine.rotate(.3, 10000.0, 12200.0)),
        add("look4", 1003, stroke(2000, 14200, 20, 5000, 13800, 120, 8000, 14400, 240, 11000, 13900, 60, 14000, 14300, 15, color = 0xFF2456D6.toInt())),
        add("look5", 1004, Content(text = TextBox(12000, 11000, 6500, RichText("Typed text\nwith ÄÖÜ ąęł", listOf(Span(0, 5, bold = true)))))),
    )
}
