package app.notetaking.domain.merge

import app.notetaking.domain.Ranges
import app.notetaking.domain.model.*

/**
 * Operations that got a new author. Two copies of the same notes would otherwise give the same number to different
 * changes, and every device would only take the first one. [kept]: the numbers that stay with the old name.
 */
class Moved(val from: String, kept: Ranges, val to: String) {
    val numbers = Ranges(longArrayOf(1, 1L shl 60)).minus(kept)

    fun id(o: OpId) = if (o.device == from && o.seq in numbers) OpId(to, o.seq) else o

    fun seen(s: Seen): Seen {
        val old = s.devices[from] ?: return s
        val stay = old.minus(numbers); val go = old.minus(stay); if (go.isEmpty) return s
        return Seen(s.devices + (from to stay) + (to to (s.devices[to] ?: Ranges.EMPTY).union(go)))
    }

    /** Also what it says about other operations. An unknown kind of change only gets its new number. */
    fun op(o: Op): Op {
        val old = o.change; val new = old?.let(::change); val id = id(o.id)
        if (new == old && id == o.id) return o
        return Op(id, o.time, o.group, o.note, o.target, o.kind, if (new == null || new == old) o.payload else Change.encode(new), o.version, o.page)
    }

    private fun change(c: Change): Change = when (c) {
        is Change.ObjectAdd -> c.copy(pageRect = c.pageRect?.let(::id), replaces = c.replaces.map(::id))
        is Change.ObjectDelete -> c.copy(texts = c.texts.map(::id))
        is Change.ObjectRestore -> c.copy(ops = c.ops.map(::id))
        is Change.ObjectMove -> c.copy(pageRect = c.pageRect?.let(::id))
        is Change.ObjectShape -> c.copy(pageRect = c.pageRect?.let(::id))
        is Change.TextSet -> c.copy(replaces = c.replaces.map(::id))
        is Change.PageRect -> seen(c.seen).let { if (it === c.seen) c else c.copy(seen = it) }
        is Change.Purge -> seen(c.seen).let { if (it === c.seen) c else c.copy(seen = it) }
        is Change.NodeCreate, is Change.NodeName, is Change.NodeOrder, is Change.NodeMove, is Change.NodeColor, is Change.NodePrompt, is Change.Bin, is Change.PageCreate, is Change.PageOrder, is Change.PageKind, is Change.ObjectErase, is StudyChange -> c
    }
}
