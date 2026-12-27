package app.notetaking.application

import app.notetaking.domain.model.*
import kotlin.test.*

class NavigationTest {
    private var seq = 0L
    private fun node(id: Id, type: NodeType, parent: Id?, name: String = id, binned: Boolean = false, prompt: String? = null): NodeState {
        val make = OpMaker("d", HybridClock({ 1 }, seq), ++seq * 10)
        return make.make(listOfNotNull(nodeDraft(id, Change.NodeCreate(type, parent, name, prompt = prompt)), if (binned) nodeDraft(id, Change.Bin(true, seq)) else null), "g").fold(NodeState(id)) { s, op -> s.apply(op) }.copy(parent = parent, changed = seq)
    }
    private val nodes = listOf(
        node("math", NodeType.Folder, null, "Math", prompt = "m"), node("algebra", NodeType.Folder, "math", "Algebra", prompt = "a"), node("l3", NodeType.Lecture, "algebra", "Lecture 3: Eigenvalues"),
        node("l10", NodeType.Lecture, "algebra", "Lecture 10"), node("l2", NodeType.Lecture, "algebra", "Lecture 2"), node("n1", NodeType.Note, "l3", "Eigen"), node("n2", NodeType.Note, "math", "Graph"),
    )
    private val lib = Library(nodes)
    private fun without(vararg ids: Id) = Library(nodes.map { if (it.id in ids) node(it.id, it.type, it.parent, it.name, binned = true) else it })

    @Test fun `NAV-5 Back goes one level up each time, whatever was open before`() {
        // From all over the place into a note.
        var n = Navigation(); for (p in listOf(Place.Settings, Place.Note("n2"), Place.Bin, Place.Note("n1"))) n = n.go(p)
        val seen = ArrayList<Pair<String, Place>>()
        while (n.place != Place.Home) { val name = n.upName(lib); n = n.back(lib); seen += name to n.place }
        assertEquals(listOf("Lecture 3" to Place.Inside("l3"), "Algebra" to Place.Inside("algebra"), "Math" to Place.Inside("math"), "Home" to Place.Home), seen); assertEquals(Place.Home, n.back(lib).place)
    }

    @Test fun `NAV-5 Bin, Settings and Help go to Home`() { for (p in listOf(Place.Bin, Place.Settings, Place.Help)) { val n = Navigation().go(Place.Inside("math")).go(p); assertEquals("Home", n.upName(lib)); assertEquals(Place.Home, n.back(lib).place) } }

    @Test fun `NAV-6 Back leaves the note however many tabs were visited, and the tabs stay`() {
        val n = Navigation().go(Place.Inside("math")).go(Place.Note("n1")).go(Place.Note("n2")).go(Place.Note("n1"))
        assertEquals(Place.Inside("l3"), n.back(lib).place); assertEquals(listOf("n1", "n2"), n.back(lib).tabs)
    }

    @Test fun `NAV-6 a note opened right after the start goes back to its folder`() = assertEquals(Place.Inside("l3"), Navigation(Place.Note("n1"), tabs = listOf("n1")).back(lib).place)

    @Test fun `NAV-8 opening a note that has a tab switches to it, and closing the active tab shows its neighbour`() {
        var n = Navigation().go(Place.Note("n1")).go(Place.Note("n2")).go(Place.Note("n1")); assertEquals(2, n.tabs.size)
        n = n.closeTab("n1", lib); assertEquals(Place.Note("n2"), n.place); assertEquals(listOf("n2"), n.tabs)
        n = n.closeTab("n2", lib); assertEquals(Place.Inside("math"), n.place, "After the last one its folder"); assertTrue(n.tabs.isEmpty())
    }

    @Test fun `NAV-8 PDF-11 a PDF has a tab like a note`() {
        val all = Library(nodes + node("pdf", NodeType.Pdf, "l3", "Slides") + node("ai", NodeType.AiNote, "l3", "Summary"))
        var n = Navigation().go(Place.Inside("l3")).go(Place.Note("n1")).go(Place.Pdf("pdf")).go(Place.Pdf("ai")); assertEquals(listOf("n1", "pdf", "ai"), n.tabs); assertEquals(Place.Inside("l3"), n.back(all).place)
        n = n.go(Place.Pdf("pdf")).closeTab("pdf", all); assertEquals(Place.Pdf("ai"), n.place); n = n.closeTab("ai", all); assertEquals(Place.Note("n1"), n.place)
        n = n.go(Place.Pdf("pdf")); assertEquals(Place.Note("n1"), n.repair(lib).place, "Deleted while it was open"); assertEquals(listOf("n1"), n.repair(lib).tabs)
        val json = kotlinx.serialization.json.Json; assertEquals(n, json.decodeFromString(Navigation.serializer(), json.encodeToString(Navigation.serializer(), n)))
        // As version 0.10 wrote it.
        assertEquals(Place.Note("n1"), json.decodeFromString(Navigation.serializer(), """{"place":{"type":"app.notetaking.application.Place.Note","id":"n1"},"tabs":["n1"]}""").place)
        assertEquals(Place.Home, kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(Navigation.serializer(), """{"history":[{"type":"app.notetaking.application.Place.Bin"}]}""").place)
    }

    @Test fun `BIN-1 when the open place is deleted the app goes to the closest folder that is left`() {
        val n = Navigation().go(Place.Inside("l3")).go(Place.Note("n1"))
        assertEquals(Place.Inside("algebra"), n.repair(without("l3")).place); assertEquals(Place.Home, n.repair(without("math")).place); assertTrue(n.repair(without("math")).tabs.isEmpty())
    }

    @Test fun `ORG-4 the closest prompt above applies, and prompts are never combined`() {
        assertEquals("algebra", lib.promptFor(lib["l3"]!!)!!.id); assertEquals("math", lib.promptFor(lib["n2"]!!)!!.id); assertNull(Library(listOf(node("x", NodeType.Folder, null))).run { promptFor(this["x"]!!) })
        // Moving changes which prompt applies.
        val moved = Library(nodes.map { if (it.id == "l3") it.copy(parent = "math") else it }); assertEquals("math", moved.promptFor(moved["l3"]!!)!!.id)
    }

    @Test fun `NAV-2 names are sorted the way people count`() = assertEquals(listOf("Lecture 2", "Lecture 3: Eigenvalues", "Lecture 10"), lib.children("algebra").map { it.name })

    @Test fun `NAV-3 recent notes are the ones changed last, without the bin`() { assertEquals(listOf("n2", "n1"), lib.recentNotes.map { it.id }); assertEquals(listOf("n2"), without("l3").recentNotes.map { it.id }) }

    @Test fun `BIN-2 something whose folder is gone for good appears at the top level`() = assertEquals(listOf("n"), Library(listOf(node("n", NodeType.Note, "gone"))).children(null).map { it.id })
}
