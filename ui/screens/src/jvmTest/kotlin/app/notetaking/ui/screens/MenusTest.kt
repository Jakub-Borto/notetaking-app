package app.notetaking.ui.screens

import androidx.compose.ui.test.*
import app.notetaking.application.Place
import app.notetaking.domain.model.NodeType
import kotlin.test.*

/** Stage 3: every path through the menus of the prototype. */
class MenusTest {
    @Test fun `NAV-1 NAV-3 UI-6 pictures of every place`() = appTest {
        samples(); sees("Recent"); until("previews") { library.recentNotes.take(4).all { n -> model.previews.of(kotlinx.coroutines.runBlocking { store.pages(n.id) }[0].id) != null } }; picture("home")
        press("Expand Math"); press("Expand Algebra"); pressTag("tree-Math"); sees("This folder’s own prompt"); picture("folder")
        pressTag("tree-Lecture 3: Eigenvalues"); sees("Prompt from: Algebra"); sees("Worked examples"); picture("lecture")
        press("More for Lecture 3: Eigenvalues"); picture("menu"); press("Rename"); picture("rename"); press("Cancel")
        press("New"); press("Note"); picture("new-note"); press("Cancel")
        press("Settings"); picture("settings"); press("Help"); picture("help"); press("Bin"); sees("The bin is empty."); picture("bin")
        pressTag("tree-Lecture 3: Eigenvalues"); pressTag("row-Eigenvalues"); settled(); Thread.sleep(300); test.waitForIdle(); picture("note")
        press("Folders"); picture("note-folders"); press("Close"); press("Show all pages"); Thread.sleep(500); picture("note-pages")
    }

    @Test fun `NAV-10 ORG-1 ORG-2 UI-6 creating a folder, a lecture and a note where the user is`() = appTest {
        press("New folder"); type("Name", "Physics"); press("Green"); press("Create folder"); toast("“Physics” created")
        assertEquals("green", named("Physics").color)
        pressTag("card-Physics"); press("New lecture"); type("Name", "Lecture 1: Force"); press("Create lecture")
        until("the lecture opens") { model.nav.place == Place.Inside(named("Lecture 1: Force").id) }
        assertEquals(named("Physics").id, named("Lecture 1: Force").parent); sees("Questions show up here after you import them."); sees("Cards show up here after you import them.")
        press("Note"); type("Name", "Newton"); press("Endless A4"); press("Create note")
        until("the note opens") { model.nav.place == Place.Note(named("Newton").id) }
        until("one page") { tab.note.pages.value.size == 1 }; assertEquals(app.notetaking.domain.model.PageType.Endless, tab.note.pages.value[0].type)
        assertEquals(named("Lecture 1: Force").id, named("Newton").parent)
    }

    @Test fun `NAV-3 a note without a folder is on Home under Recent and under Notes`() = appTest(height = 1200) { kotlinx.coroutines.runBlocking { services.organizer.note("Loose", null, app.notetaking.domain.model.PageType.A4); services.organizer.lecture("Alone", null) }; until("both") { test.onAllNodesWithTag("card-Loose").fetchSemanticsNodes().size == 2 }; sees("Alone") }

    @Test fun `NAV-11 UI-6 ORG-3 ORG-5 ORG-6 renaming, coloring, prompts and moving`() = appTest {
        samples(); press("More for Projects"); press("Rename"); type("Name", "Work"); press("Rename"); until("renamed") { library.all.values.any { it.name == "Work" } }
        press("More for Work"); press("Change color"); press("Red"); toast("Folder color changed to red"); assertEquals("red", named("Work").color)
        press("More for Work"); press("Add a prompt"); type("Notes", "Explain it"); press("Save prompts"); toast("Prompts saved"); assertEquals("Explain it", named("Work").prompt)
        press("Has its own prompt", 1); type("Notes", ""); press("Save prompts"); toast("Prompts saved"); until("removed") { named("Work").prompt == null }; assertNull(named("Work").prompt)
        press("More for Work"); press("Move to…"); press("Personal"); until("moved") { named("Work").parent == named("Personal").id }
    }

    @Test fun `NAV-11 a folder can be dragged in the hierarchy`() = appTest {
        samples(); sees("Projects")
        val from = test.onNodeWithTag("tree-Projects").fetchSemanticsNode().boundsInRoot.center; val to = test.onNodeWithTag("tree-Algorithms").fetchSemanticsNode().boundsInRoot.center
        test.onNodeWithTag("window").performMouseInput { moveTo(from); press(); moveTo(from + androidx.compose.ui.geometry.Offset(10f, -10f)); moveTo(to); release() }
        until("dropped") { named("Projects").parent == named("Algorithms").id }
    }

    @Test fun `ORG-7 a folder is dragged between two others, and the line shows where it goes`() = appTest {
        samples(); sees("Projects"); fun order() = library.children(null, NodeType.Folder).map { it.name }
        assertEquals(listOf("Algorithms", "Digital systems", "Math", "Personal", "Projects"), order())
        fun row(n: String) = test.onNodeWithTag("tree-$n").fetchSemanticsNode().boundsInRoot
        fun drag(n: String, to: androidx.compose.ui.geometry.Offset, look: () -> Unit = {}) { val from = row(n).center; test.onNodeWithTag("window").performMouseInput { moveTo(from); press(); moveTo(from + androidx.compose.ui.geometry.Offset(10f, -10f)); moveTo(to) }; test.waitForIdle(); look(); test.onNodeWithTag("window").performMouseInput { release() }; test.waitForIdle() }
        fun top(n: String) = row(n).let { androidx.compose.ui.geometry.Offset(it.center.x, it.top + 4) }
        fun bottom(n: String) = row(n).let { androidx.compose.ui.geometry.Offset(it.center.x, it.bottom - 4) }
        drag("Projects", top("Algorithms")) { assertEquals(1, test.onAllNodesWithTag("drop-line").fetchSemanticsNodes().size); picture("folder-order") }; until("first") { order().first() == "Projects" }; assertNull(named("Projects").parent)
        drag("Algorithms", bottom("Math")); until("behind Math") { order() == listOf("Projects", "Digital systems", "Math", "Algorithms", "Personal") }; assertTrue(row("Math").top < row("Algorithms").top && row("Algorithms").top < row("Personal").top, "Also on the screen")
        // Into an open folder, in front of the first one there. And the middle of a folder still means "into it".
        press("Expand Math"); until("open") { test.onAllNodesWithTag("tree-Algebra").fetchSemanticsNodes().isNotEmpty() }; drag("Personal", bottom("Math")); until("inside, first") { library.children(named("Math").id, NodeType.Folder).map { it.name } == listOf("Personal", "Algebra", "Geometry") }; toast("moved to Math")
        drag("Digital systems", row("Projects").center) { assertEquals(0, test.onAllNodesWithTag("drop-line").fetchSemanticsNodes().size) }; until("into it") { named("Digital systems").parent == named("Projects").id }
        // Not next to itself inside of itself.
        drag("Math", bottom("Algebra")); assertNull(named("Math").parent); assertEquals(listOf("Projects", "Math", "Algorithms"), order())
    }

    @Test fun `NAV-5 NAV-6 NAV-8 Back, Home and tabs`() = appTest {
        samples(); press("Expand Math"); press("Expand Algebra"); pressTag("tree-Lecture 3: Eigenvalues"); pressTag("row-Eigenvalues"); until("note") { model.nav.place is Place.Note }
        press("Open another note"); sees("Open a note or PDF"); press("Graph search"); until("second tab") { model.nav.tabs.size == 2 }
        pressTag("tab-Eigenvalues"); until("first tab") { model.nav.place == Place.Note(named("Eigenvalues").id) }
        press("Back to Lecture 3"); sees("My notes"); assertEquals(Place.Inside(named("Lecture 3: Eigenvalues").id), model.nav.place)
        press("Back to Algebra"); press("Back to Math"); press("Back to Home"); assertEquals(Place.Home, model.nav.place); test.runOnIdle { model.go(Place.Inside(named("Lecture 3: Eigenvalues").id)) }
        pressTag("row-Eigenvalues"); press("Close tab Eigenvalues"); until("neighbour") { model.nav.place == Place.Note(named("Graph search").id) }
        press("Home"); sees("Recent"); assertNotNull(library[named("Eigenvalues").id], "Closing a tab deletes nothing")
    }

    @Test fun `BIN-1 BIN-2 deleting and restoring a lecture with its notes`() = appTest {
        samples(); press("Expand Math"); press("Expand Algebra"); pressTag("tree-Algebra"); press("More for Lecture 3: Eigenvalues"); press("Move to bin"); sees("with everything inside it", true); press("Move to bin"); toast("is in the bin")
        until("gone") { library[named("Eigenvalues").id] == null }
        press("Bin"); sees("Lecture 3: Eigenvalues"); sees("Lecture from Algebra, 2 notes"); sees("30 days left"); picture("bin-full"); press("Restore"); toast("restored on both devices")
        until("back") { library[named("Eigenvalues").id] != null }; sees("The bin is empty.")
    }

    @Test fun `ERR-7 ERR-1 the test in Settings opens the real pop-up and it is listed afterwards`() = appTest {
        press("Settings"); press("Test"); test.waitForIdle()
        test.waitUntil(timeoutMillis = 5000) { errors.shown.value != null }; test.onNodeWithTag("error-details").assertTextContains("Test error, caused on purpose in Settings", substring = true); picture("error")
        test.onNodeWithText("Copy error").performClick(); test.waitForIdle(); assertContains(platform.clipboard, "Test error"); test.onNodeWithText("Close").performClick(); test.waitForIdle()
        press("Show", 1); sees("Test error", true)
    }

    @Test fun `NAV-12 hovering for half a second shows what a button does, with the shortcut on the laptop`() = appTest {
        samples(); runBlockingOpen("Eigenvalues"); settled()
        test.onNodeWithContentDescription("Undo").performMouseInput { moveTo(center) }; test.mainClock.advanceTimeBy(700); test.onNodeWithTag("hover-label", true).assertTextEquals("Undo (Ctrl+Z)")
        test.onNodeWithContentDescription("Undo").performMouseInput { moveTo(androidx.compose.ui.geometry.Offset(-50f, 300f)) }; test.mainClock.advanceTimeBy(100); test.onNodeWithTag("hover-label", true).assertDoesNotExist()
    }

    @Test fun `HELP-1 the help page can be searched`() = appTest { press("Help"); sees("Snapping"); type("Search the help page", "eraser"); sees("Erasing"); seesNot("Folder colors") }

    @Test fun `UI-5 nothing is cut off in portrait and in small windows`() {
        for ((w, h) in listOf(1752 to 2800, 1000 to 1600, 700 to 900, 560 to 480)) appTest(width = w, height = h) {
            samples(); sees("Recent"); picture("home-$w"); runBlockingOpen("Eigenvalues"); settled(); Thread.sleep(200); test.waitForIdle(); picture("note-$w")
            val room = test.onNodeWithTag("window").fetchSemanticsNode().boundsInRoot
            for (l in listOf("Undo", "Redo", "Eraser: removes only what you touch", "Lasso: select, move, resize or copy", "More", "Home")) { val b = test.onNodeWithContentDescription(l).fetchSemanticsNode().boundsInRoot; assertTrue(b.width >= 40 && b.right <= room.right + 1 && b.left >= 0, "$l is cut off at $w: $b") }
        }
    }

    @Test fun `NAV-8 NAV-2 tabs and open folders are remembered`() = appTest { samples(); press("Expand Math"); runBlockingOpen("Eigenvalues"); until("saved") { kotlinx.coroutines.runBlocking { app.notetaking.application.Prefs(store).run { this.load(); settings.value.navigation.tabs.size == 1 && named("Math").id in settings.value.expanded } } } }

    private fun TestApp.runBlockingOpen(name: String) { test.runOnIdle { model.open(named(name)) }; until("open") { model.nav.place is Place.Note && tab.note.pages.value.isNotEmpty() } }
}
