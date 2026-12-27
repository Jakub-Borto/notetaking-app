package app.notetaking.application

import kotlin.test.*

class AiPlanTest {
    private fun note(i: Int, pages: Int = 3) = AiPart(AiPart.Kind.Note, "Note $i", "n$i", pages = pages)
    private fun slides(i: Int, pages: Int) = AiPart(AiPart.Kind.Slides, "Slides $i", "s$i", pages = pages)
    private fun rec(i: Int) = AiPart(AiPart.Kind.Recording, "Rec $i", "r$i", "m4a")
    private fun AiFile.count() = pdf.sumOf { it.third - it.second + 1 }

    @Test fun `AI-4 long PDFs are split at 100 pages without losing one`() {
        val f = AiPlan.plan(listOf(slides(1, 250), slides(2, 100), slides(3, 101)))
        assertEquals(listOf("Slides 1 (part 1 of 3).pdf", "Slides 1 (part 2 of 3).pdf", "Slides 1 (part 3 of 3).pdf", "Slides 2.pdf", "Slides 3 (part 1 of 2).pdf", "Slides 3 (part 2 of 2).pdf"), f.map { it.name }); assertEquals(listOf(100, 100, 50, 100, 100, 1), f.map { it.count() }); assertEquals(Triple("s1", 200, 249), f[2].pdf.single())
    }

    @Test fun `AI-4 with more than 20 files notes are combined first`() {
        val f = AiPlan.plan(List(18) { note(it) } + List(5) { slides(it, 10) } + rec(1)); assertEquals(7, f.size); val all = f.first { it.name == "My notes.pdf" }; assertEquals(54, all.count()); assertEquals(List(18) { "n$it" }, all.pdf.map { it.first }); assertEquals(5, f.count { it.name.startsWith("Slides") })
        // Exactly 20 is still fine.
        assertEquals(20, AiPlan.plan(List(20) { note(it) }).size); assertEquals(1, AiPlan.plan(List(21) { note(it) }).size)
        // Combined notes are also split at 100 pages, in the middle of a note if needed.
        val big = AiPlan.plan(List(30) { note(it, 9) }); assertEquals(listOf(100, 100, 70), big.map { it.count() }); assertEquals("My notes (part 2 of 3).pdf", big[1].name)
        // Then slides, then AI notes. Recordings cannot be combined.
        val mixed = AiPlan.plan(List(10) { note(it) } + List(15) { slides(it, 4) } + List(20) { AiPart(AiPart.Kind.AiNote, "A$it", text = "t$it") } + List(3) { rec(it) }); assertEquals(setOf("My notes.pdf", "Slides.pdf", "AI notes.md", "Rec 0.m4a", "Rec 1.m4a", "Rec 2.m4a"), mixed.map { it.name }.toSet() )
        assertTrue("t19" in mixed.first { it.text != null }.text!!); assertEquals(25, AiPlan.plan(List(25) { rec(it) }).size)
    }

    @Test fun `AI-2 AI-4 AI notes are PDFs, split like others and combined under their own name`() {
        fun ai(i: Int, pages: Int) = AiPart(AiPart.Kind.AiPdf, "A$i", "a$i.pdf", pages = pages)
        assertEquals(listOf("A0.pdf", "A1 (part 1 of 2).pdf", "A1 (part 2 of 2).pdf"), AiPlan.plan(listOf(ai(0, 3), ai(1, 150))).map { it.name })
        assertEquals(listOf("AI notes.pdf"), AiPlan.plan(List(25) { ai(it, 2) }).map { it.name })
    }

    @Test fun `AI-2 two things with the same name do not overwrite each other`() { assertEquals(listOf("A.md", "a 2.md", "A 3.md"), AiPlan.plan(listOf("A", "a", "A").map { AiPart(AiPart.Kind.AiNote, it, text = it) }).map { it.name }) }
}
