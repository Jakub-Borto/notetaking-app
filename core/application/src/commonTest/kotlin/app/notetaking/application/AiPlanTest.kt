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

    @Test fun `AI-8 the MD file of the prompt keeps its name, and the copied text says it`() {
        assertEquals(listOf("how 2.md", "B.md"), AiPlan.plan(listOf("how", "B").map { AiPart(AiPart.Kind.AiNote, it, text = "x") }, 1, listOf("How.md")).map { it.name })
        assertEquals("Short", AiPrompt.text("Short", null, true)); assertNull(AiPrompt.text(null, null, true)); val both = AiPrompt.text("Short", "How.md", true)!!; assertTrue(both.startsWith("Short\n\nI added a zip file. Open “How.md” in it and do exactly what it says."), both)
        assertTrue(AiPrompt.text(null, "How.md", false)!!.startsWith("Open “How.md” in the files that I added")); assertTrue(AiPrompt.fits("a.b.MD") && AiPrompt.fits("x.txt")); assertFalse(AiPrompt.fits("x.pdf") || AiPrompt.fits("md"))
    }

    @Test fun `AI-2 two things with the same name do not overwrite each other`() { assertEquals(listOf("A.md", "a 2.md", "A 3.md"), AiPlan.plan(listOf("A", "a", "A").map { AiPart(AiPart.Kind.AiNote, it, text = it) }).map { it.name }) }
}

class WavesTest {
    @Test fun `REC-6 loudness becomes waves that show quiet lectures too`() {
        // 11025 does not divide by 50: after ten minutes there must still be exactly 50 values per second.
        val m = WaveMeter(11025, 1); repeat(11025 * 600) { m.add(if (it / 11025 % 2 == 0) .02f else 0f) }; val w = m.finish(); assertEquals(30_000, w.loudness.size); assertTrue(w.height(10) > .9f && w.height(75) == 0f && w.height(29_910) > .9f && w.height(29_990) == 0f, "Every second at its place, and a quiet voice still fills the height")
        val knock = Waves(ByteArray(4000) { if (it == 77) -1 else 90 }); assertTrue(knock.height(300) > .9f && knock.height(77) == 1f, "One loud knock does not make everything else tiny"); assertEquals(0f, knock.height(-1)); assertEquals(0f, knock.height(4000)); assertTrue(knock.height(300, 1f) < .3f)
        assertEquals(0f, Waves(ByteArray(0)).height(0)); assertEquals(0f, Waves(ByteArray(3)).height(1))
        // Many at once give the same as one by one, however they are cut.
        val rnd = kotlin.random.Random(3); val all = ShortArray(40_000) { rnd.nextInt(-20000, 20000).toShort() }; val one = WaveMeter(11025, 2); for (v in all) one.add(v / 32768f); val many = WaveMeter(11025, 2); var at = 0; while (at < all.size) { val k = minOf(rnd.nextInt(1, 3000), all.size - at); many.add(all, at + k, at); at += k }
        assertContentEquals(one.finish().loudness, many.finish().loudness)
        val stereo = WaveMeter(48000, 2); repeat(96_000) { stereo.add(1f) }; assertEquals(50, stereo.finish().loudness.size)
        // A piece that begins half a second too early, one that begins later, and one long before.
        assertEquals(48_000, partBefore(10_000_000, 9_500_000, 48_000, 2)); assertEquals(0, partBefore(10_000_000, 10_100_000, 48_000, 2)); assertTrue(partBefore(36_000_000_000, 0, 48_000, 2) > 1_000_000)
    }
}
