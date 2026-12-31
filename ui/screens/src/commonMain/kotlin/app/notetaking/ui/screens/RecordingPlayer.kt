package app.notetaking.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.application.*
import app.notetaking.application.errors.ExpectedProblem
import app.notetaking.domain.model.*
import app.notetaking.ui.design.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

/** The sound waves of one recording (REC-6). Only the parts that were on the screen are read, each once until the app is closed. */
class SoundWaves(private val m: AppModel, private val f: FileRef, private val path: String) {
    private val parts = mutableStateMapOf<Int, Waves>()
    /** This kind of file cannot be read. It still plays. */
    var problem by mutableStateOf<String?>(null); private set
    /** What counts as loud, out of everything that is known. It only grows, so that the waves do not jump up and down. */
    var loud by mutableFloatStateOf(0f); private set

    fun height(index: Int, loud: Float): Float = if (index < 0) 0f else parts[index / SIZE]?.height(index % SIZE, loud) ?: 0f

    /** False while the part with this value has not been read. */
    fun has(index: Int): Boolean = index < 0 || index / SIZE in parts || index / SIZE in given

    /** Parts that could not be read, and how often it was tried. */
    private val failed = HashMap<Int, Int>(); private val given = mutableStateMapOf<Int, Unit>()

    /** What is missing around a place: first what is heard, then what else is seen, then a little more, mostly ahead. */
    private fun missing(ms: Long, lengthMs: Long): List<Int> {
        if (problem != null) return emptyList()
        val from = (ms - PART / 2).coerceIn(0, max(0, lengthMs - PART)); val a = (from / 1000 / SECONDS).toInt(); val b = ((from + PART - 1) / 1000 / SECONDS).toInt(); val here = (ms / 1000 / SECONDS).toInt()
        return ((a..b).sortedBy { if (it >= here) it - here else (here - it) * 2 } + listOf(b + 1, b + 2, a - 1)).filter { it >= 0 && it * SECONDS * 1000L < lengthMs && it !in parts && it !in given }
    }

    /**
     * Keeps what is around the place read, for as long as the player is open. While the recording plays, the place changes
     * all the time. So a part that is being read is only given up when it is not needed at all any more: a tablet can need
     * longer for it than the place stays the same (REC-6).
     */
    suspend fun follow(lengthMs: Long, place: () -> Long) = coroutineScope {
        val reading = HashMap<Int, Job>()
        snapshotFlow { missing(place(), lengthMs) }.collect { list ->
            reading.entries.removeAll { (k, job) -> if (k !in list) job.cancel(); k !in list || !job.isActive }
            // Nothing is read for places that only pass by.
            fun start(k: Int) { reading[k] = launch { delay(40); read(k) } }
            // What is heard comes first and alone, because several at once make each of them slower. Then the others together: a tablet
            // needs a while for each. The laptop is so quick that one after the other is enough.
            val here = (place() / 1000 / SECONDS).toInt()
            if (here in list) { if (here !in reading) start(here) } else for (k in list) if (k !in reading && reading.size < if (m.s.platform.isTablet) 3 else 1) start(k)
        }
    }

    private suspend fun read(k: Int) {
        while (true) try {
            val w = m.s.audio!!.waves(path, f.extension, k * SECONDS, (k + 1) * SECONDS); loud = max(loud, w.loud); parts[k] = w; return
        } catch (e: ExpectedProblem) {
            // Once more, because a device can be too busy for a moment. When nothing at all could be read, it is the file.
            val times = (failed[k] ?: 0) + 1; failed[k] = times
            if (times >= 2) { if (parts.isEmpty()) problem = e.message else given[k] = Unit; return }
            delay(300)
        }
    }
    private companion object { const val SECONDS = 10; const val SIZE = SECONDS * Waves.PER_SECOND }
}

fun timer(ms: Long): String { val s = ms / 1000; fun two(n: Long) = n.toString().padStart(2, '0')
    val hours = if (s >= 3600) "${s / 3600}:" else ""; return "$hours${two(s / 60 % 60)}:${two(s % 60)}" }

private val SPEEDS = listOf(.5f, .75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
private const val JUMP = 10_000L
/** How much the upper part of the player shows. */
private const val PART = 30_000L

fun playDialog(m: AppModel, n: NodeState) = m.run("The recording could not be opened.", "opening a recording") {
    val audio = m.s.audio ?: return@run; val f = n.file ?: return@run
    val path = m.s.files.path(f.hash) ?: if (m.askForFile(f.hash, f.size, "recording")) return@run else throw ExpectedProblem("This recording is still waiting for OneDrive.")
    val p = audio.player(path, f.extension); val sound = m.waves.getOrPut(f.hash) { SoundWaves(m, f, path) }
    // Until version 0.14 whole recordings were calculated and kept.
    m.s.cache.remove("waves")
    m.show { close ->
        DisposableEffect(p) { onDispose { p.close() } }
        val s by p.state.collectAsState(); val length = s.durationMs.coerceAtLeast(1)
        // Where the user wants to be. It counts until the player has arrived there, so that nothing jumps back for a moment.
        var wanted by remember { mutableStateOf<Long?>(null) }; val at = (wanted ?: s.positionMs).coerceIn(0, length)
        LaunchedEffect(wanted) { val w = wanted ?: return@LaunchedEffect; for (i in 0 until 20) { delay(50); if (kotlin.math.abs(p.state.value.positionMs - w) < 1500) break }; wanted = null }
        // While the sound waves are dragged, everything else shows that place already.
        var dragged by remember { mutableStateOf<Long?>(null) }
        // The player reports its place ten times per second. In between it is estimated, so that the sound waves glide.
        val smooth = remember { mutableLongStateOf(-1) }; val place = rememberUpdatedState(at); val waiting = rememberUpdatedState(wanted)
        LaunchedEffect(s.playing) {
            if (!s.playing) return@LaunchedEffect
            var told = p.state.value; var toldAt = 0L; var before = 0L; var here = place.value.toDouble()
            try { while (true) withInfiniteAnimationFrameNanos { t ->
                val now = p.state.value; if (now !== told || toldAt == 0L) { told = now; toldAt = t }
                val real = (waiting.value ?: now.positionMs) + if (waiting.value == null) (t - toldAt) / 1e6 * now.speed else 0.0
                if (before != 0L) here += (t - before) / 1e6 * now.speed; before = t
                // Small differences are closed gently, large ones are jumps.
                here = if (kotlin.math.abs(real - here) > 400) real else here + (real - here) * .08; smooth.longValue = here.toLong().coerceIn(0, length)
            } } finally { smooth.longValue = -1 }
        }
        LaunchedEffect(sound, length) { m.launchReporting("The sound waves could not be read.", "reading a recording") { sound.follow(length) { (dragged ?: place.value) / 500 * 500 } } }
        fun go(ms: Long) { val to = ms.coerceIn(0, length); wanted = to; p.seek(to) }
        fun toggle() { if (s.playing) p.pause() else p.play() }
        AppDialog(n.name, close, 1160.dp, true, buttons = { AppButton("Close", close, kind = ButtonKind.Primary) }) {
            Column(Modifier.onPreviewKeyEvent { e ->
                val run = when (e.key) { Key.Spacebar -> ::toggle; Key.DirectionLeft -> ({ go(at - JUMP) }); Key.DirectionRight -> ({ go(at + JUMP) }); else -> return@onPreviewKeyEvent false }
                if (e.type == KeyEventType.KeyDown) run(); true
            }, Arrangement.spacedBy(14.dp)) {
                SoundPart(sound, { if (smooth.longValue >= 0) smooth.longValue else place.value }, length, { dragged = it }, ::go)
                Timeline(dragged ?: at, length, ::go)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label(timer(dragged ?: at), Modifier.weight(1f), 17.sp, FontWeight.SemiBold)
                    JumpButton(Icons.RotateCcw, "Back 10 seconds") { go(at - JUMP) }
                    Pressable(::toggle, Modifier.padding(horizontal = 14.dp).size(64.dp), if (s.playing) "Pause" else "Play", round = 32.dp, background = Colors.Highlight, hover = Colors.HighlightHover, shortcut = "Space") { Icon(if (s.playing) Icons.Pause else Icons.Play, 30.dp, Colors.OnHighlight) }
                    JumpButton(Icons.RotateCw, "Forward 10 seconds") { go(at + JUMP) }
                    Label(timer(s.durationMs), Modifier.weight(1f), 17.sp, color = Colors.Quiet, align = androidx.compose.ui.text.style.TextAlign.End)
                }
                Segments(SPEEDS.map { v -> v to "${if (v % 1 == 0f) v.toInt().toString() else v.toString()}×" }, s.speed, p::speed, Modifier.fillMaxWidth())
                sound.problem?.let { Quiet(it, maxLines = 2) }
            }
        }
    }
}

/** An arrow in a circle with the seconds in it. */
@Composable
private fun JumpButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) = Pressable(onClick, Modifier.size(56.dp), label, round = 28.dp, shortcut = if ("Back" in label) "Left" else "Right") {
    Icon(icon, 38.dp); Label("10", Modifier.offset(y = 1.dp), 12.sp, FontWeight.Bold)
}

/** The whole recording as a line: press or drag to go somewhere. What was heard already is blue. */
@Composable
private fun Timeline(at: Long, length: Long, go: (Long) -> Unit) {
    val now by rememberUpdatedState(go); val long by rememberUpdatedState(length); val position by rememberUpdatedState(at)
    var held by remember { mutableStateOf<Float?>(null) }; var above by remember { mutableStateOf<Float?>(null) }
    val source = remember { MutableInteractionSource() }; val hasFocus by source.collectIsFocusedAsState(); val ring = hasFocus && LocalKeyboardUse.current.active
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(62.dp).testTag("timeline")
            .semantics { contentDescription = "Position"; stateDescription = "${timer(position)} of ${timer(long)}"; progressBarRangeInfo = ProgressBarRangeInfo(position.toFloat() / long, 0f..1f); setProgress { now((it.coerceIn(0f, 1f) * long).toLong()); true } }
            .focusable(interactionSource = source).then(if (ring) Modifier.border(2.dp, Colors.Highlight, RoundedCornerShape(8.dp)) else Modifier)
            .pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); val c = e.changes.first(); above = if (c.type == PointerType.Mouse && e.type != PointerEventType.Exit) (c.position.x / size.width).coerceIn(0f, 1f) else null } } }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val d = awaitFirstDown(); d.consume()
                    fun part(x: Float) = (x / size.width).coerceIn(0f, 1f)
                    held = part(d.position.x)
                    // The jump happens on letting go, not at every step of the way.
                    val done = drag(d.id) { it.consume(); held = part(it.position.x) }
                    held?.let { if (done) now((it * long).toLong()) }; held = null
                }
            },
    ) {
        val wide = constraints.maxWidth; val here = held ?: (at.toFloat() / length).coerceIn(0f, 1f); val active = held != null || above != null
        Canvas(Modifier.fillMaxSize()) {
            val y = size.height - 18.dp.toPx(); val h = (if (active) 7.dp else 5.dp).toPx(); val round = CornerRadius(h / 2); val x = here * size.width; val r = (if (active) 9.dp else 7.dp).toPx()
            drawRoundRect(Colors.LineStrong, Offset(0f, y - h / 2), Size(size.width, h), round); if (x > 0) drawRoundRect(Colors.Highlight, Offset(0f, y - h / 2), Size(x, h), round)
            drawCircle(Colors.Highlight, r, Offset(x.coerceIn(r, size.width - r), y))
        }
        // The time under the finger or the mouse, like in a video.
        (held ?: above)?.let { v -> val half = 38.dp; Box(Modifier.offset { val h = half.roundToPx(); IntOffset((v * wide).roundToInt().coerceIn(h, max(h, wide - h)) - h, 0) }.width(half * 2).background(Colors.Sidebar, RoundedCornerShape(7.dp)).padding(vertical = 3.dp).testTag("time-label"), Alignment.Center) { Label(timer((v * length).toLong()), size = 14.sp, weight = FontWeight.SemiBold, maxLines = 1) } }
    }
}

/**
 * The real sound waves of 30 seconds (REC-7). The place that is heard stays in the middle and the waves glide past it,
 * except at the beginning and the end. Dragging moves the waves like a tape, pressing goes to that place.
 * [at] is only read while drawing, because it changes with every frame.
 */
@Composable
private fun SoundPart(sound: SoundWaves, at: () -> Long, length: Long, onDrag: (Long?) -> Unit, go: (Long) -> Unit) {
    val now by rememberUpdatedState(go); val long by rememberUpdatedState(length); val place by rememberUpdatedState(at)
    var held by remember { mutableStateOf<Long?>(null) }; val measure = rememberTextMeasurer(); val style = TextStyle(fontFamily = figtree(), fontSize = 13.sp, color = Colors.Quiet); val shape = remember { Path() }
    val part = minOf(PART, length); val loud by animateFloatAsState(sound.loud)
    fun begin(ms: Long) = (ms - part / 2).coerceIn(0, max(0, long - part))
    Box(
        Modifier.fillMaxWidth().height(184.dp).background(Colors.Screen, RoundedCornerShape(10.dp)).clip(RoundedCornerShape(10.dp)).testTag("part").semantics { contentDescription = "Sound waves of ${part / 1000} seconds. Drag to move" }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val d = awaitFirstDown(); d.consume(); val start = held ?: place(); val from = begin(start); var moved = false
                    val done = drag(d.id) { c -> c.consume(); val way = c.position.x - d.position.x; if (kotlin.math.abs(way) > viewConfiguration.touchSlop) moved = true; if (moved) held = (start - (way / size.width * minOf(PART, long)).toLong()).coerceIn(0, long).also(onDrag) }
                    if (done) now(if (moved) held ?: start else (from + d.position.x / size.width * minOf(PART, long)).toLong().coerceIn(0, long)); held = null; onDrag(null)
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val ms = held ?: at(); val from = begin(ms); val foot = 26.dp.toPx(); val middle = (size.height - foot) / 2; val high = middle - 8.dp.toPx(); fun x(t: Double) = ((t - from) / part * size.width).toFloat()
            // Every five seconds a line and its time.
            var t = from / 5000 * 5000; while (t <= from + part) {
                val at = x(t.toDouble()); drawRect(Colors.Line, Offset(at, 0f), Size(1.dp.toPx(), size.height - foot))
                val text = measure.measure(timer(t), style); val left = at - text.size.width / 2; if (left >= 0 && left + text.size.width <= size.width) drawText(text, topLeft = Offset(left, size.height - foot + 5.dp.toPx())); t += 5000
            }
            // One closed shape out of all values, the same above and below. It moves by parts of a pixel, so nothing flickers.
            val step = 1000.0 / Waves.PER_SECOND; val first = (from / step).toInt() - 1; val last = ((from + part) / step).toInt() + 2; val least = .75.dp.toPx(); fun h(i: Int) = max(least, sound.height(i, max(loud, .002f)) * high)
            shape.rewind(); shape.moveTo(x(first * step), middle - h(first)); for (i in first + 1..last) shape.lineTo(x(i * step), middle - h(i)); for (i in last downTo first) shape.lineTo(x(i * step), middle + h(i)); shape.close()
            val here = x(ms.toDouble()); clipRect(right = here) { drawPath(shape, Colors.Highlight) }; clipRect(left = here) { drawPath(shape, Colors.Quiet) }
            val line = 2.dp.toPx(); drawRect(Colors.Text, Offset((here - line / 2).coerceIn(0f, size.width - line), 0f), Size(line, size.height - foot)); drawCircle(Colors.Text, 4.dp.toPx(), Offset(here, 4.dp.toPx()))
        }
        // A flat line would look like silence.
        val waits by remember(sound) { derivedStateOf { val from = begin(held ?: place()); val has = { ms: Long -> sound.has((ms * Waves.PER_SECOND / 1000).toInt()) }; sound.problem == null && !(has(from) && has(from + part / 2) && has(from + part - 1)) } }
        if (waits) Later(400) { Row(Modifier.align(Alignment.TopStart).padding(12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Turning(Colors.Quiet, 16.dp); Quiet("Reading the sound…") } }
    }
}
