package app.notetaking.application

import app.notetaking.domain.model.Id
import app.notetaking.domain.model.NodeState
import app.notetaking.domain.model.NodeType
import kotlinx.serialization.Serializable

@Serializable
sealed interface Place {
    @Serializable data object Home : Place
    @Serializable data object Bin : Place
    @Serializable data object Settings : Place
    @Serializable data object Help : Place
    /** A folder or a lecture. */
    @Serializable data class Inside(val id: Id) : Place
    /** What opens as a tab. */
    @Serializable sealed interface Tab : Place { val id: Id }
    @Serializable data class Note(override val id: Id) : Tab
    /** A PDF for reading (PDF-11). */
    @Serializable data class Pdf(override val id: Id) : Tab

    companion object {
        /** A note is written on, everything else with a tab is a PDF. */
        fun tab(id: Id, library: Library): Tab = library.all[id].let { if (it == null || it.type == NodeType.Note) Note(id) else Pdf(id) }
    }
}

/** Where the user is, the way back, and the open tabs. Never changes; every step makes a new one. */
@Serializable
data class Navigation(val place: Place = Place.Home, val history: List<Place> = emptyList(), val tabs: List<Id> = emptyList()) {
    /** Going somewhere new remembers where the user was. Going Home forgets the way (NAV-5). */
    fun go(to: Place): Navigation = when {
        to == Place.Home -> copy(place = to, history = emptyList())
        to is Place.Tab -> copy(
            place = to, tabs = if (to.id in tabs) tabs else tabs + to.id,
            // Switching between tabs is not a step, so Back leaves the note (NAV-6).
            history = if (place is Place.Tab) history else history + place,
        )
        to == place -> this
        else -> copy(place = to, history = history + place)
    }

    /** Places that were deleted in the meantime are skipped. */
    private fun way(library: Library) = history.dropLastWhile { !exists(it, library) }

    /** Where Back leads: the previous place, or the folder around this one. */
    fun previous(library: Library): Place = way(library).lastOrNull() ?: when (val p = place) {
        is Place.Inside -> library[p.id]?.let(library::parentOf)?.let { Place.Inside(it.id) } ?: Place.Home
        is Place.Tab -> library[p.id]?.let(library::parentOf)?.let { Place.Inside(it.id) } ?: Place.Home
        else -> Place.Home
    }

    fun back(library: Library): Navigation {
        val to = previous(library)
        val rest = way(library).dropLast(1)
        return if (to is Place.Tab && to.id !in tabs) copy(place = to, history = rest, tabs = tabs + to.id) else copy(place = to, history = if (to == Place.Home) emptyList() else rest)
    }

    fun previousName(library: Library) = name(previous(library), library)

    /** Closing a tab never deletes anything (NAV-8). */
    fun closeTab(id: Id, library: Library): Navigation {
        val at = tabs.indexOf(id); if (at < 0) return this
        val rest = tabs - id
        if ((place as? Place.Tab)?.id != id) return copy(tabs = rest)
        val next = rest.getOrNull(minOf(at, rest.size - 1))
        return if (next != null) copy(place = Place.tab(next, library), tabs = rest) else copy(tabs = rest).back(library).let { if (it.place is Place.Tab) it.copy(place = Place.Home, history = emptyList(), tabs = rest) else it }
    }

    /** After something was deleted here or on the other device. */
    fun repair(library: Library): Navigation {
        val tabs = tabs.filter { library[it] != null }
        if (exists(place, library)) return if (tabs.size == this.tabs.size) this else copy(tabs = tabs)
        val now = place
        if (now is Place.Tab) { val i = this.tabs.indexOf(now.id); val next = tabs.getOrNull(minOf(maxOf(i, 0), tabs.size - 1)); if (next != null) return copy(place = Place.tab(next, library), tabs = tabs) }
        // To the closest folder around it that still exists.
        val id = (now as? Place.Inside)?.id ?: (now as? Place.Tab)?.id
        val up = id?.let { library.all[it] }?.let(library::parentOf)?.let { library.path(it) }?.lastOrNull { library[it.id] != null }
        return copy(place = up?.let { Place.Inside(it.id) } ?: Place.Home, tabs = tabs, history = history.filter { exists(it, library) })
    }

    companion object {
        fun exists(p: Place, library: Library) = when (p) { is Place.Inside -> library[p.id] != null; is Place.Tab -> library[p.id] != null; else -> true }
        fun name(p: Place, library: Library): String = when (p) {
            Place.Home -> "Home"; Place.Bin -> "Bin"; Place.Settings -> "Settings"; Place.Help -> "Help"
            is Place.Inside -> library[p.id]?.shortName ?: "Home"; is Place.Tab -> library[p.id]?.shortName ?: "Home"
        }
    }
}

/** "Lecture 3: Eigenvalues" is "Lecture 3" where there is little room. */
val NodeState.shortName get() = if (type == NodeType.Lecture) name.substringBefore(':').ifBlank { name } else name
