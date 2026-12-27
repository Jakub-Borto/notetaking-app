package app.notetaking.ui.screens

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
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.max
import kotlin.math.roundToInt

/** The sound waves of recordings (REC-6). Each is calculated once per device and then kept. It goes on when the player is closed. */
class SoundWaves(private val m: AppModel) {
    class One { var waves by mutableStateOf<Waves?>(null); var isDone by mutableStateOf(false); /** This kind of file cannot be read. It still plays. */ var problem by mutableStateOf<String?>(null) }
    private val all = HashMap<String, One>(); private val turn = Mutex()

    fun of(f: FileRef, path: String): One = all.getOrPut(f.hash) {
        One().also { one ->
            m.run("The sound waves could not be calculated.", "reading a recording") {
                try {
                    val name = "waves2-${f.hash}"; m.s.cache.get(name)?.let { one.waves = Waves(it); one.isDone = true; return@run }
                    // From version 0.13.0, with fewer values.
                    m.s.cache.remove("waves1-${f.hash}")
                    // Only one at a time: it keeps the processor busy.
                    turn.withLock { val w = m.s.audio!!.waves(path, f.extension) { w -> m.launchHere { if (!one.isDone) one.waves = w } }; one.waves = w; one.isDone = true; m.s.cache.put(name, w.loudness) }
                } catch (e: ExpectedProblem) { one.problem = e.message } finally { if (!one.isDone && one.problem == null) all.remove(f.hash) }
            }
        }
    }
}

fun timer(ms: Long): String { val s = ms / 1000; fun two(n: Long) = n.toString().padStart(2, '0')
    val hours = if (s >= 3600) "${s / 3600}:" else ""; return "$hours${two(s / 60 % 60)}:${two(s % 60)}" }

private val SPEEDS = listOf(.5f, .75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
private const val JUMP = 10_000L
/** How much the upper part of the player shows. */
private const val PART = 30_000L

fun playDialog(m: AppModel, n: NodeState) = m.run("The recording could not be opened.", "opening a recording") {
    val audio = m.s.audio ?: return@run; val f = n.file ?: return@run
    val path = m.s.files.path(f.hash) ?: throw ExpectedProblem("This recording is still waiting for OneDrive.")
    val p = audio.player(path, f.extension); val sound = m.waves.of(f, path)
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
        fun go(ms: Long) { val to = ms.coerceIn(0, length); wanted = to; p.seek(to) }
        fun toggle() { if (s.playing) p.pause() else p.play() }
        AppDialog(n.name, close, 1160.dp, buttons = { AppButton("Close", close, kind = ButtonKind.Primary) }) {
            Column(Modifier.onPreviewKeyEvent { e ->
                val run = when (e.key) { Key.Spacebar -> ::toggle; Key.DirectionLeft -> ({ go(at - JUMP) }); Key.DirectionRight -> ({ go(at + JUMP) }); else -> return@onPreviewKeyEvent false }
                if (e.type == KeyEventType.KeyDown) run(); true
            }, Arrangement.spacedBy(14.dp)) {
                if (length > PART) { SoundPart(sound, { if (smooth.longValue >= 0) smooth.longValue else place.value }, length, { dragged = it }, ::go); SoundTimeline(sound, dragged ?: at, length, ::go) } else SoundPart(sound, { if (smooth.longValue >= 0) smooth.longValue else place.value }, length, { dragged = it }, ::go)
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

/** The whole recording: press or drag to go somewhere. What was heard already is blue, and a frame shows what [SoundPart] shows. */
@Composable
private fun SoundTimeline(sound: SoundWaves.One, at: Long, length: Long, go: (Long) -> Unit) {
    val now by rememberUpdatedState(go); val long by rememberUpdatedState(length); val position by rememberUpdatedState(at)
    var held by remember { mutableStateOf<Float?>(null) }; var above by remember { mutableStateOf<Float?>(null) }
    val source = remember { MutableInteractionSource() }; val hasFocus by source.collectIsFocusedAsState(); val ring = hasFocus && LocalKeyboardUse.current.active
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(92.dp).testTag("timeline")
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
        val density = LocalDensity.current; val wide = constraints.maxWidth; val count = max(1, (maxWidth.value / 4).toInt())
        val total = max(1, (length * Waves.PER_SECOND / 1000).toInt()); val w = sound.waves
        val bars = remember(w, count, total, sound.isDone) { w?.bars(count, if (sound.isDone) w.loudness.size else max(total, w.loudness.size)) ?: FloatArray(count) }
        val here = held ?: (at.toFloat() / length).coerceIn(0f, 1f)
        Canvas(Modifier.fillMaxSize().padding(top = 28.dp)) {
            val step = size.width / count; val bar = step * .6f; val least = 3.dp.toPx()
            for (i in 0 until count) { val h = max(least, bars[i] * size.height); val heard = (i + .5f) / count <= here; drawRoundRect(if (heard) Colors.Highlight else Colors.LineStrong, Offset(i * step + (step - bar) / 2, (size.height - h) / 2), Size(bar, h), CornerRadius(bar / 2)) }
            val shown = PART.toFloat() / length; val left = (here - shown / 2).coerceIn(0f, max(0f, 1 - shown)); val w = max(shown * size.width, 6.dp.toPx())
            drawRoundRect(Colors.Text.copy(alpha = .22f), Offset((left * size.width + shown * size.width / 2 - w / 2).coerceIn(0f, size.width - w), 0f), Size(w, size.height), CornerRadius(3.dp.toPx()))
            above?.takeIf { held == null }?.let { drawRect(Colors.Quiet.copy(alpha = .6f), Offset(it * size.width - 1, 0f), Size(2f, size.height)) }
            val x = here * size.width; drawRect(Colors.Text, Offset((x - 1.dp.toPx()).coerceIn(0f, size.width - 2.dp.toPx()), 0f), Size(2.dp.toPx(), size.height))
        }
        // The time under the finger or the mouse, like in a video.
        (held ?: above)?.let { v -> val half = 38.dp; Box(Modifier.offset { val h = half.roundToPx(); IntOffset((v * wide).roundToInt().coerceIn(h, max(h, wide - h)) - h, 0) }.width(half * 2).background(Colors.Sidebar, RoundedCornerShape(7.dp)).padding(vertical = 3.dp).testTag("time-label"), Alignment.Center) { Label(timer((v * length).toLong()), size = 14.sp, weight = FontWeight.SemiBold, maxLines = 1) } }
        if (held == null && above == null && !sound.isDone && sound.problem == null) Quiet("Calculating the sound waves…")
    }
}

/**
 * The real sound waves of 30 seconds (REC-7). The place that is heard stays in the middle and the waves glide past it,
 * except at the beginning and the end. Dragging moves the waves like a tape, pressing goes to that place.
 * [at] is only read while drawing, because it changes with every frame.
 */
@Composable
private fun SoundPart(sound: SoundWaves.One, at: () -> Long, length: Long, onDrag: (Long?) -> Unit, go: (Long) -> Unit) {
    val now by rememberUpdatedState(go); val long by rememberUpdatedState(length); val place by rememberUpdatedState(at)
    var held by remember { mutableStateOf<Long?>(null) }; val measure = rememberTextMeasurer(); val style = TextStyle(fontFamily = figtree(), fontSize = 13.sp, color = Colors.Quiet); val shape = remember { Path() }
    val part = minOf(PART, length)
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
            val ms = held ?: at(); val from = begin(ms); val w = sound.waves; val foot = 26.dp.toPx(); val middle = (size.height - foot) / 2; val high = middle - 8.dp.toPx(); fun x(t: Double) = ((t - from) / part * size.width).toFloat()
            // Every five seconds a line and its time.
            var t = from / 5000 * 5000; while (t <= from + part) {
                val at = x(t.toDouble()); drawRect(Colors.Line, Offset(at, 0f), Size(1.dp.toPx(), size.height - foot))
                val text = measure.measure(timer(t), style); val left = at - text.size.width / 2; if (left >= 0 && left + text.size.width <= size.width) drawText(text, topLeft = Offset(left, size.height - foot + 5.dp.toPx())); t += 5000
            }
            // One closed shape out of all values, the same above and below. It moves by parts of a pixel, so nothing flickers.
            val step = 1000.0 / Waves.PER_SECOND; val first = (from / step).toInt() - 1; val last = ((from + part) / step).toInt() + 2; val least = .75.dp.toPx(); fun h(i: Int) = max(least, (w?.height(i) ?: 0f) * high)
            shape.rewind(); shape.moveTo(x(first * step), middle - h(first)); for (i in first + 1..last) shape.lineTo(x(i * step), middle - h(i)); for (i in last downTo first) shape.lineTo(x(i * step), middle + h(i)); shape.close()
            val here = x(ms.toDouble()); clipRect(right = here) { drawPath(shape, Colors.Highlight) }; clipRect(left = here) { drawPath(shape, Colors.Quiet) }
            val line = 2.dp.toPx(); drawRect(Colors.Text, Offset((here - line / 2).coerceIn(0f, size.width - line), 0f), Size(line, size.height - foot)); drawCircle(Colors.Text, 4.dp.toPx(), Offset(here, 4.dp.toPx()))
        }
    }
}
