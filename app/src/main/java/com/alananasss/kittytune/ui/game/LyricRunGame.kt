@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.game

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowDown
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowUp
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import com.alananasss.kittytune.ui.design.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilledTonalIconToggleButton
import com.alananasss.kittytune.ui.design.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.onPreviewKeyEvent
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.MusicManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.rememberAppHaptics
import com.alananasss.kittytune.ui.player.PlayerViewModel
import com.alananasss.kittytune.ui.player.lyrics.LyricLine
import com.alananasss.kittytune.ui.player.slider.PlayheadClock
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** What the run needs from the player, so the screen can also be fed a song of its own (previews, tests). */
internal class RunFeed(
    val trackId: Long?,
    val title: String?,
    val lines: List<LyricLine>,
    val durationMs: Long,
    val playing: Boolean,
    val loading: Boolean,
    val position: () -> Long,
    val onPlay: () -> Unit,
    val onSkip: () -> Unit,
)

/** The chosen difficulty, for the session. */
internal object RunnerPrefs {
    var mode by mutableStateOf(RunMode.NORMAL)
}

@Composable
internal fun LyricRunGame(player: PlayerViewModel? = null, modifier: Modifier = Modifier) {
    val track = player?.uiCurrentTrack
    val feed = if (player == null || track == null) null else RunFeed(
        trackId = track.id,
        title = track.title,
        lines = player.lyricsLines,
        durationMs = player.uiDuration,
        playing = player.uiIsPlaying,
        loading = player.isLyricsLoading,
        position = {
            when {
                player.isScrubbing -> player.uiCurrentPosition
                player.isRemotePlayback -> player.remotePositionForLyrics()
                else -> MusicManager.player.currentPosition.coerceAtLeast(0L)
            }
        },
        onPlay = { if (!player.uiIsPlaying) player.togglePlayPause() },
        onSkip = player::requestSkipNext,
    )
    LyricRunScreen(feed, modifier)
}

/** The cat's recent positions, for the trail behind a jump. */
private class Trail {
    val t = LongArray(18)
    val y = FloatArray(18)
    var n = 0
    var head = 0
    fun push(at: Long, yy: Float) {
        t[head] = at; y[head] = yy
        head = (head + 1) % t.size
        n = min(n + 1, t.size)
    }
    fun clear() { n = 0; head = 0 }
}

/** Words drawn on the canvas, resolved once per composition. */
private class RunLabels(
    val perfect: String,
    val shield: String,
    val magnet: String,
    val wings: String,
    val double: String,
    val heart: String,
)

@Composable
internal fun LyricRunScreen(feed: RunFeed?, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val engine = remember { LyricRunEngine() }
    var songIndex by remember { mutableIntStateOf(0) }
    val mode = RunnerPrefs.mode
    val lines = feed?.lines
    val linesSnapshot = lines?.toList()
    val duration = feed?.durationMs ?: 0L
    val course = remember(feed?.trackId, linesSnapshot, duration, mode, songIndex) {
        linesSnapshot?.let { RunCourse.build(it, duration, LyricRunEngine.seedOf(feed.trackId, it), mode, songIndex) }
    }
    var best by remember(mode) { mutableIntStateOf(GameRecords.best(mode.recordKey)) }
    val clock = remember { PlayheadClock() }
    val trail = remember { Trail() }
    var frame by remember { mutableLongStateOf(0L) }
    // The engine is plain fields; this follows its revision so the HUD recomposes only when something changed.
    var hud by remember { mutableIntStateOf(0) }
    var camY by remember { mutableStateOf(1f) }
    val playing = feed?.playing == true
    val currentFeed by rememberUpdatedState(feed)
    val haptics = rememberAppHaptics()

    /** The song's position for the frame at [frameNanos], smoothed between the player's reports. */
    fun playhead(frameNanos: Long): Long {
        val f = currentFeed ?: return 0L
        return clock.step(f.position(), f.trackId, false, f.playing, frameNanos)
    }

    LaunchedEffect(mode) { engine.mode = mode; if (engine.phase != RunPhase.RUNNING) engine.ready() }
    LaunchedEffect(course) {
        engine.load(course, currentFeed?.position?.invoke() ?: 0L)
        camY = course?.idealY(engine.t) ?: 1f
        trail.clear()
    }
    // Every new song of a run starts a little faster and denser, like the Dino's speed.
    LaunchedEffect(feed?.trackId) { if (engine.running && !engine.auto) songIndex++ }
    TrackGamePlaytime(GameId.RUNNER, active = playing && course != null && engine.running, needsInput = !engine.auto)

    fun saveBest() {
        if (!engine.auto && engine.score > 0) best = GameRecords.offer(engine.mode.recordKey, engine.score)
    }
    DisposableEffect(Unit) { onDispose { saveBest() } }

    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                val dtMs = if (last == 0L) 16f else ((now - last) / 1_000_000f).coerceIn(0f, 80f)
                last = now
                val events = engine.advance(playhead(now))
                for (e in events) when (e) {
                    RunEvent.JUMP, RunEvent.STAR, RunEvent.CLEAR -> haptics.perform(HapticKind.MICRO)
                    RunEvent.PERFECT, RunEvent.PICKUP, RunEvent.MILESTONE -> haptics.perform(HapticKind.LIGHT)
                    RunEvent.HIT, RunEvent.FALL, RunEvent.SHIELD_BREAK -> {
                        haptics.perform(HapticKind.MEDIUM)
                        trail.clear()
                    }
                    RunEvent.OVER -> saveBest()
                    else -> Unit
                }
                val c = engine.course
                if (c != null) {
                    // The camera follows the line being sung, not every hop.
                    val target = (c.groundAt(engine.t)?.top ?: c.idealY(engine.t)) * 0.7f + engine.y * 0.3f
                    camY += (target - camY) * (dtMs / 320f).coerceAtMost(1f)
                    trail.push(engine.t, engine.y)
                }
                frame = now
                if (hud != engine.rev) hud = engine.rev
            }
        }
    }
    LaunchedEffect(engine.running) { if (!engine.running) songIndex = 0 }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(focusRequester) { focusRequester.requestFocus() }
    var jumpKeyDown by remember { mutableStateOf(false) }
    val keyboardControls = Modifier.focusRequester(focusRequester).onPreviewKeyEvent { event ->
        when (event.key) {
            Key.Spacebar, Key.Enter, Key.DirectionUp -> when (event.type) {
                KeyEventType.KeyDown -> {
                    if (!jumpKeyDown) engine.press()
                    jumpKeyDown = true
                    true
                }
                KeyEventType.KeyUp -> {
                    jumpKeyDown = false
                    engine.release()
                    true
                }
                else -> false
            }
            Key.DirectionDown -> {
                engine.down(event.type == KeyEventType.KeyDown)
                true
            }
            else -> false
        }
    }.focusable()

    val labels = RunLabels(
        perfect = stringResource(R.string.runner_perfect),
        shield = stringResource(R.string.runner_shield),
        magnet = stringResource(R.string.runner_magnet),
        wings = stringResource(R.string.runner_wings),
        double = stringResource(R.string.runner_double),
        heart = stringResource(R.string.runner_heart),
    )

    @Suppress("UNUSED_EXPRESSION") hud
    Column(modifier.fillMaxSize().then(keyboardControls)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RunIsland(engine, hud, Modifier.weight(1f))
            FilledTonalIconToggleButton(
                checked = engine.auto,
                onCheckedChange = {
                    saveBest()
                    engine.auto = it
                    if (it) engine.start() else engine.ready()
                },
                shapes = IconButtonDefaults.toggleableShapes(),
                modifier = Modifier.size(52.dp),
            ) { Icon(Icons.Rounded.AutoAwesome, contentDescription = stringResource(R.string.runner_auto)) }
            NewGameButton({ saveBest(); engine.auto = false; engine.ready() })
        }
        Spacer(Modifier.height(12.dp))
        val measurer = rememberTextMeasurer()
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(32.dp))
                .background(scheme.surfaceContainer),
        ) {
            val density = LocalDensity.current
            val unitPx = min(constraints.maxHeight / 6.2f, constraints.maxWidth / 6.6f)
            val wordStyle = TextStyle(fontSize = with(density) { (unitPx * 0.27f).toSp() }, fontWeight = FontWeight.Black)
            val popStyle = TextStyle(fontSize = with(density) { (unitPx * 0.3f).toSp().value.coerceAtLeast(13f).sp }, fontWeight = FontWeight.Black)
            val layouts = remember(course, unitPx) { HashMap<Int, TextLayoutResult>() }
            val popLayouts = remember(unitPx) { HashMap<String, TextLayoutResult>() }
            val swipe = with(density) { 26.dp.toPx() }
            Canvas(
                Modifier
                    .fillMaxSize()
                    .pointerInput(swipe) {
                        // Tap to jump (hold to go higher), swipe down to duck or dive.
                        awaitEachGesture {
                            val first = awaitFirstDown()
                            engine.press()
                            var diving = false
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == first.id } ?: break
                                    if (!diving && change.position.y - first.position.y > swipe) {
                                        diving = true
                                        engine.release()
                                        engine.down(true)
                                    }
                                    if (!change.pressed) break
                                }
                            } finally {
                                engine.release()
                                if (diving) engine.down(false)
                            }
                        }
                    },
            ) {
                @Suppress("UNUSED_EXPRESSION") frame
                val c = engine.course ?: return@Canvas
                drawRun(c, engine, camY, unitPx, trail, measurer, wordStyle, popStyle, layouts, popLayouts, labels, scheme)
            }
            if (course != null) {
                LyricsHeader(course, engine.t, engine.chorus, Modifier.align(Alignment.TopCenter).padding(horizontal = 20.dp, vertical = 14.dp))
                StageChips(engine, course, hud, Modifier.align(Alignment.BottomStart).padding(12.dp))
            }

            val message: RunMessage? = when {
                feed == null -> RunMessage(Icons.Rounded.MusicNote, stringResource(R.string.runner_no_song), stringResource(R.string.runner_no_song_body))
                course == null && feed.loading -> RunMessage(Icons.Rounded.HourglassTop, stringResource(R.string.runner_loading), null)
                course == null -> RunMessage(Icons.Rounded.MusicOff, stringResource(R.string.runner_no_lyrics), stringResource(R.string.runner_no_lyrics_body), stringResource(R.string.runner_next_song), Icons.Rounded.SkipNext) { feed.onSkip() }
                !playing && engine.phase != RunPhase.OVER -> RunMessage(Icons.Rounded.Pets, stringResource(R.string.runner_paused), feed.title, stringResource(R.string.runner_play), Icons.Rounded.PlayArrow) { feed.onPlay() }
                else -> null
            }
            val ready = message == null && engine.phase == RunPhase.READY
            BoardScrim(visible = message != null || engine.phase == RunPhase.OVER || ready) {
                when {
                    message != null -> RunMessageCard(message)
                    ready -> ReadyCard(mode, best, onMode = { RunnerPrefs.mode = it }, onRun = { engine.press(); engine.release() })
                    engine.phase == RunPhase.OVER -> {
                        val record = engine.score >= best && engine.score > 0
                        GameEndCard(
                            title = stringResource(if (record) R.string.arcade_new_record else R.string.runner_over),
                            body = stringResource(R.string.arcade_score_is, engine.score) + "  ·  " + stringResource(R.string.game_best, max(best, engine.score)),
                            icon = Icons.Rounded.Pets,
                            onRestart = { engine.start() },
                        ) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                stringResource(R.string.runner_stats, engine.wordsHit, engine.perfects, engine.bestCombo),
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(if (engine.auto) R.string.runner_auto_hint else R.string.runner_hint),
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
    }
}

// ─── HUD ────────────────────────────────────────────────────────────────────────────────

/**
 * The run's island: the rolling score, the multiplier, the lives and the running power-ups in one pill, the way
 * a Dynamic Island packs live state (after the island components of Essentials).
 */
@Composable
private fun RunIsland(engine: LyricRunEngine, @Suppress("UNUSED_PARAMETER") rev: Int, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val flash = remember { Animatable(0f) }
    val milestone = engine.score / 1_000
    LaunchedEffect(milestone) {
        if (milestone > 0) {
            // The Dino's blinking counter at every thousand.
            repeat(3) { flash.snapTo(1f); kotlinx.coroutines.delay(110); flash.snapTo(0f); kotlinx.coroutines.delay(110) }
        }
    }
    Surface(shape = RoundedCornerShape(50), color = scheme.surfaceContainerHigh, modifier = modifier.height(56.dp)) {
        Row(Modifier.padding(start = 18.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Star, null, tint = scheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            if (engine.auto) {
                Text(stringResource(R.string.runner_auto), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = scheme.primary, maxLines = 1)
            } else {
                RollingText(
                    engine.score.toString().padStart(5, '0'),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black, color = lerp(scheme.onSurface, scheme.primary, flash.value)),
                    modifier = Modifier.graphicsLayer { alpha = 1f - 0.7f * flash.value },
                )
            }
            Spacer(Modifier.weight(1f))
            val mult = engine.multiplier
            if (mult > 1 && engine.running) {
                Surface(shape = RoundedCornerShape(50), color = scheme.primary, contentColor = scheme.onPrimary) {
                    Text("×$mult", Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black)
                }
                Spacer(Modifier.width(8.dp))
            }
            PowerRings(engine, rev)
            Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                for (i in 0 until engine.mode.hearts) {
                    val full = i < engine.hearts || engine.phase == RunPhase.READY
                    Icon(
                        if (full) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = null,
                        tint = if (engine.auto) scheme.outline else if (full) scheme.error else scheme.outlineVariant,
                        modifier = Modifier.size(if (engine.mode.hearts > 3) 15.dp else 18.dp),
                    )
                }
            }
        }
    }
}

/** A ring per running power-up, emptying as it runs out (like Essentials' battery ring). */
@Composable
private fun PowerRings(engine: LyricRunEngine, @Suppress("UNUSED_PARAMETER") rev: Int) {
    val scheme = MaterialTheme.colorScheme
    val t = engine.t
    val active = buildList {
        if (engine.shield) add(PickupKind.SHIELD to 1f)
        if (t < engine.magnetUntil) add(PickupKind.MAGNET to (engine.magnetUntil - t) / 12_000f)
        if (t < engine.wingsUntil) add(PickupKind.WINGS to (engine.wingsUntil - t) / 12_000f)
        if (t < engine.doubleUntil) add(PickupKind.DOUBLE to (engine.doubleUntil - t) / 10_000f)
    }
    if (active.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        active.forEach { (kind, left) ->
            Canvas(Modifier.size(30.dp)) {
                val r = size.minDimension / 2f
                drawCircle(scheme.primaryContainer, r)
                drawArc(scheme.primary, -90f, 360f * left.coerceIn(0f, 1f), false, Offset(2.dp.toPx(), 2.dp.toPx()), Size(size.width - 4.dp.toPx(), size.height - 4.dp.toPx()), style = Stroke(2.5f.dp.toPx(), cap = StrokeCap.Round))
                drawGlyph(kind, center, r * 0.5f, scheme.onPrimaryContainer)
            }
        }
    }
    Spacer(Modifier.width(8.dp))
}

/** Digits that roll into place, after the island's RollingText in Essentials. */
@Composable
private fun RollingText(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    Row(modifier.clipToBounds()) {
        text.forEachIndexed { index, char ->
            key(text.length - index) {
                AnimatedContent(
                    targetState = char,
                    transitionSpec = {
                        (slideInVertically(spring(dampingRatio = 0.8f, stiffness = 500f)) { it } + fadeIn())
                            .togetherWith(slideOutVertically(spring(dampingRatio = 0.8f, stiffness = 500f)) { -it } + fadeOut())
                            .using(SizeTransform(clip = true))
                    },
                    label = "roll",
                ) { Text(it.toString(), style = style) }
            }
        }
    }
}

/** Speed and chorus, small in the corner of the stage. */
@Composable
private fun StageChips(engine: LyricRunEngine, course: RunCourse, @Suppress("UNUSED_PARAMETER") rev: Int, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    if (!engine.running) return
    val speed = course.speedAt(engine.t) / RunCourse.BASE_SPEED
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(shape = RoundedCornerShape(50), color = scheme.surfaceContainerHigh) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Speed, null, tint = scheme.primary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.runner_speed, "%.1f".format(speed)), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
        }
        if (engine.chorus > 0.5f) {
            Surface(shape = RoundedCornerShape(50), color = scheme.tertiary, contentColor = scheme.onTertiary) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Nightlight, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.runner_chorus), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Black)
                }
            }
        }
    }
}

/** Before the run: how to play, the difficulty, and a big button (or just jump). */
@Composable
private fun ReadyCard(mode: RunMode, best: Int, onMode: (RunMode) -> Unit, onRun: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val pop = remember { Animatable(0.7f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 380f)) }
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = scheme.surfaceContainerHigh,
        modifier = Modifier.widthIn(max = 380.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value },
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            ShapeBadge(Icons.Rounded.Pets, MaterialShapes.Sunny.toShape(), scheme.primaryContainer, scheme.onPrimaryContainer, size = 60)
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.arcade_runner), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
            if (best > 0) Text(stringResource(R.string.game_best, best), style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            HowRow(Icons.Rounded.KeyboardDoubleArrowUp, stringResource(R.string.runner_how_jump))
            HowRow(Icons.Rounded.KeyboardDoubleArrowDown, stringResource(R.string.runner_how_duck))
            HowRow(Icons.Rounded.Star, stringResource(R.string.runner_how_bonus))
            Spacer(Modifier.height(14.dp))
            // A connected button group for the difficulty.
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
                RunMode.entries.forEachIndexed { i, m ->
                    val selected = m == mode
                    val outer = 50
                    val inner = if (selected) 50 else 12
                    val shape = when (i) {
                        0 -> RoundedCornerShape(topStartPercent = outer, bottomStartPercent = outer, topEndPercent = inner, bottomEndPercent = inner)
                        RunMode.entries.lastIndex -> RoundedCornerShape(topStartPercent = inner, bottomStartPercent = inner, topEndPercent = outer, bottomEndPercent = outer)
                        else -> RoundedCornerShape(percent = inner)
                    }
                    Surface(
                        onClick = { onMode(m) },
                        shape = shape,
                        color = if (selected) scheme.secondary else scheme.secondaryContainer,
                        contentColor = if (selected) scheme.onSecondary else scheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f).height(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                stringResource(
                                    when (m) {
                                        RunMode.CHILL -> R.string.runner_mode_chill
                                        RunMode.NORMAL -> R.string.runner_mode_normal
                                        RunMode.HARDCORE -> R.string.runner_mode_hardcore
                                    }
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.Black else FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Button(onClick = onRun, shapes = ButtonDefaults.shapes(), modifier = Modifier.height(56.dp)) {
                Icon(Icons.Rounded.PlayArrow, null, Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.runner_start), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun HowRow(icon: ImageVector, text: String) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp).clip(RoundedCornerShape(50)).background(scheme.secondaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = scheme.onSecondaryContainer, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
    }
}

private class RunMessage(
    val icon: ImageVector,
    val title: String,
    val body: String?,
    val action: String? = null,
    val actionIcon: ImageVector? = null,
    val onAction: (() -> Unit)? = null,
)

@Composable
private fun RunMessageCard(m: RunMessage) {
    val scheme = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(32.dp), color = scheme.surfaceContainerHigh, modifier = Modifier.widthIn(max = 360.dp)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            ShapeBadge(m.icon, MaterialShapes.Cookie9Sided.toShape(), scheme.tertiaryContainer, scheme.onTertiaryContainer, size = 64)
            Spacer(Modifier.height(14.dp))
            Text(m.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
            if (m.body != null) {
                Spacer(Modifier.height(6.dp))
                Text(m.body, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            if (m.action != null && m.onAction != null) {
                Spacer(Modifier.height(18.dp))
                Button(onClick = m.onAction, shapes = ButtonDefaults.shapes(), modifier = Modifier.height(52.dp)) {
                    m.actionIcon?.let { Icon(it, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
                    Text(m.action, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

/** The current line with its sung words in the primary colour, and the next line under it. */
@Composable
private fun LyricsHeader(course: RunCourse, t: Long, night: Float, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val line = course.lineAt(t)
    val next = course.nextLine(t)
    val ink = lerp(scheme.onSurface, scheme.inverseOnSurface, night)
    val accent = lerp(scheme.primary, scheme.inversePrimary, night)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (line != null) {
            val text: AnnotatedString = buildAnnotatedString {
                for (gi in line.firstGround..line.lastGround) {
                    val g = course.grounds[gi]
                    val word = g.text ?: continue
                    if (length > 0) append(' ')
                    val sung = g.start <= t
                    withStyle(SpanStyle(color = if (sung) (if (g.highlight) scheme.tertiary else accent) else ink.copy(alpha = 0.55f))) { append(word) }
                }
            }
            Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (next != null && next !== line) {
            Spacer(Modifier.height(2.dp))
            Text(next.text, style = MaterialTheme.typography.bodyMedium, color = ink.copy(alpha = 0.7f), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ─── Drawing ────────────────────────────────────────────────────────────────────────────

private const val LINE_FADE_MS = 900f

/**
 * A wavy closed shape around a centre: SINE makes a spiky cookie, LOBES a clover or flower (after the expressive
 * shapes of Expressive Keyboard). The path is rebuilt only when the radius changes.
 */
private class WavyShape(val lobes: Boolean, val waves: Int, val amplitude: Float) {
    private val path = Path()
    private var builtFor = -1f

    fun draw(scope: DrawScope, center: Offset, radius: Float, color: Color, rotation: Float = 0f, alpha: Float = 1f) {
        if (radius != builtFor) {
            path.reset()
            val steps = (waves * 16).coerceIn(96, 240)
            for (i in 0 until steps) {
                val a = i.toDouble() / steps * 2.0 * PI
                val k = if (lobes) 1f - amplitude + amplitude * abs(cos(waves / 2.0 * a)).toFloat() else 1f - amplitude + amplitude * cos(waves * a).toFloat()
                val x = radius * k * cos(a - PI / 2).toFloat()
                val y = radius * k * sin(a - PI / 2).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            builtFor = radius
        }
        scope.translate(center.x, center.y) { scope.rotate(rotation, Offset.Zero) { scope.drawPath(path, color, alpha = alpha) } }
    }
}

private val SPIKY = WavyShape(lobes = false, waves = 9, amplitude = 0.2f)
private val BURST = WavyShape(lobes = false, waves = 12, amplitude = 0.14f)
private val CLOVER = WavyShape(lobes = true, waves = 4, amplitude = 0.22f)
private val COOKIE = WavyShape(lobes = false, waves = 7, amplitude = 0.06f)

private fun DrawScope.drawRun(
    c: RunCourse,
    e: LyricRunEngine,
    camY: Float,
    unit: Float,
    trail: Trail,
    measurer: TextMeasurer,
    style: TextStyle,
    popStyle: TextStyle,
    layouts: HashMap<Int, TextLayoutResult>,
    popLayouts: HashMap<String, TextLayoutResult>,
    labels: RunLabels,
    scheme: ColorScheme,
) {
    val t = e.t
    val w = size.width
    val h = size.height
    val catX = w * 0.26f
    val groundY = h * 0.64f
    val d0 = c.distAt(t)
    val speed = c.speedAt(t)
    fun sx(time: Long) = catX + (c.distAt(time) - d0) * unit
    fun sy(level: Float) = groundY - (level - camY) * unit
    val fromT = t - (catX / unit / speed).toLong() - 300
    val toT = t + ((w - catX) / unit / speed).toLong() + 300
    val pulse = c.pulse(t)
    val zone = c.floatAt(t)
    val night = c.chorusAmount(t)

    // Shake after a hit.
    val sinceHit = (t - e.lastHitAt).toFloat()
    val shake = if (e.lastHitAt > Long.MIN_VALUE && sinceHit in 0f..320f) unit * 0.08f * (1f - sinceHit / 320f) * sin(sinceHit / 18f) else 0f

    // Night: the chorus turns the stage over, like the Dino's night.
    if (night > 0f) drawRect(scheme.inverseSurface, alpha = 0.94f * night)
    val decor = lerp(scheme.surfaceContainerHigh, lerp(scheme.inverseSurface, scheme.inverseOnSurface, 0.12f), night)

    translate(left = shake) {
        // Far away: big soft cookies drifting, turning slowly.
        for (k in 0 until 4) {
            val r = unit * (0.9f + 0.35f * (k % 2)) * (1f + 0.05f * pulse)
            val span = w * 1.5f
            val x = ((k * 0.37f + 0.12f) * span - (d0 * unit * 0.15f) % span + span) % span - w * 0.2f
            COOKIE.draw(this, Offset(x, h * (0.3f + 0.16f * (k % 3))), r, decor, rotation = t / 90f + k * 40f)
        }
        // Weightless or night: stars twinkle in the background.
        val floatAmount = zone?.let { z -> (min(t - z.start, z.end - t) / 600f).coerceIn(0f, 1f) } ?: 0f
        if (floatAmount > 0f || night > 0f) {
            val amount = max(floatAmount, night)
            for (k in 0 until 40) {
                val px = ((k * 0.618f) % 1f)
                val x = (px * w * 1.2f - (d0 * unit * 0.06f) % (w * 1.2f) + w * 1.2f) % (w * 1.2f)
                val y = ((k * 0.381f + 0.07f) % 1f) * h * 0.8f
                val tw = 0.5f + 0.5f * sin(t / 260f + k)
                drawCircle(lerp(scheme.onSurfaceVariant, scheme.inverseOnSurface, night).copy(alpha = 0.4f * amount * tw), unit * (0.025f + 0.02f * (k % 3)), Offset(x, y))
            }
        }
        // The beat: an equaliser along the bottom of the stage (after Essentials' equaliser bars).
        val bars = 28
        val barW = w / bars
        val beatIndex = ((t - c.beatAnchor) / c.beatMs.coerceAtLeast(1f)).toInt()
        for (b in 0 until bars) {
            val noise = ((b * 73 + beatIndex * 151) % 97 + 97) % 97 / 97f
            val bh = unit * (0.15f + 0.9f * noise * pulse + 0.1f * night)
            drawRoundRect(lerp(scheme.primary, scheme.inversePrimary, night).copy(alpha = 0.16f + 0.12f * night), Offset(b * barW + barW * 0.2f, h - bh), Size(barW * 0.6f, bh + unit), CornerRadius(barW * 0.3f))
        }
        // Speed lines once the run gets fast.
        val fast = (speed / c.baseSpeed - 1.12f).coerceAtLeast(0f) * 4f
        if (fast > 0f) {
            for (k in 0 until 7) {
                val y = h * (0.12f + 0.11f * k)
                val len = unit * (1.2f + (k % 3) * 0.6f)
                val x = (w - ((d0 * unit * 2.2f + k * 211f) % (w + len)))
                drawLine(lerp(scheme.onSurfaceVariant, scheme.inverseOnSurface, night).copy(alpha = (0.12f * fast).coerceAtMost(0.22f)), Offset(x, y), Offset(x + len, y), unit * 0.03f, StrokeCap.Round)
            }
        }

        // The ground: words, notes, runways.
        val thick = unit * 0.5f
        val gapPx = 3f * density
        var gi = c.firstGroundAfter(fromT)
        while (gi < c.grounds.size) {
            val g = c.grounds[gi]
            if (g.start > toT) break
            val x0 = sx(g.start) + gapPx / 2
            val x1 = sx(g.end) - gapPx / 2
            val top = sy(g.top)
            val text = g.text
            if (text == null) {
                if (g.end - g.start <= 240) {
                    // A note to hop on.
                    val cx = (x0 + x1) / 2
                    drawRoundRect(scheme.secondary, Offset(x0, top), Size(x1 - x0, thick * 0.55f), CornerRadius(thick * 0.28f))
                    drawLine(scheme.secondary, Offset(cx + thick * 0.18f, top), Offset(cx + thick * 0.18f, top - thick * 0.6f), thick * 0.09f, StrokeCap.Round)
                    drawCircle(scheme.secondary, thick * 0.15f, Offset(cx + thick * 0.05f, top - thick * 0.6f))
                } else {
                    drawRoundRect(scheme.surfaceContainerHighest, Offset(x0, top), Size(x1 - x0, thick), CornerRadius(thick * 0.42f))
                }
                gi++
                continue
            }
            val line = c.lines.getOrNull(g.line)
            // A finished line grows and fades away behind the cat.
            val age = if (line != null && line.end < t) (t - line.end) / LINE_FADE_MS else 0f
            if (age >= 1f) { gi++; continue }
            val grow = 1f + 0.35f * age
            val alpha = 1f - age
            val sung = g.end <= t
            val current = g.start <= t && t < g.end
            val bg = when {
                current -> if (g.highlight) scheme.tertiary else scheme.primary
                sung -> if (g.highlight) scheme.tertiaryContainer else scheme.primaryContainer
                g.highlight -> scheme.tertiaryContainer
                else -> scheme.surfaceContainerHighest
            }
            val fg = when {
                current -> if (g.highlight) scheme.onTertiary else scheme.onPrimary
                sung -> if (g.highlight) scheme.onTertiaryContainer else scheme.onPrimaryContainer
                g.highlight -> scheme.onTertiaryContainer
                else -> scheme.onSurface
            }
            val beatPop = if (g.highlight && !sung) 1f + 0.07f * pulse else 1f
            val center = Offset((x0 + x1) / 2, top + thick / 2)
            translate(top = -age * unit * 0.5f) {
                scale(grow * beatPop, grow * beatPop, center) {
                    val rectW = x1 - x0
                    val p = if (current) ((t - g.start).toFloat() / (g.end - g.start).coerceAtLeast(1L)).coerceIn(0f, 1f) else 0f
                    if (current) {
                        // Karaoke: the word fills as it is sung.
                        drawRoundRect(if (g.highlight) scheme.tertiaryContainer else scheme.primaryContainer, Offset(x0, top), Size(rectW, thick), CornerRadius(thick * 0.42f), alpha = alpha)
                        clipRect(left = x0, top = top - thick, right = x0 + rectW * p, bottom = top + thick * 2) {
                            drawRoundRect(bg, Offset(x0, top), Size(rectW, thick), CornerRadius(thick * 0.42f), alpha = alpha)
                        }
                    } else {
                        drawRoundRect(bg, Offset(x0, top), Size(rectW, thick), CornerRadius(thick * 0.42f), alpha = alpha)
                    }
                    val layout = layouts.getOrPut(gi) { measurer.measure(text, style, maxLines = 1, softWrap = false) }
                    val avail = (rectW - 6f * density).coerceAtLeast(1f)
                    val squeeze = (avail / layout.size.width).coerceIn(0.5f, 1f)
                    val tl = Offset(center.x - layout.size.width / 2f, center.y - layout.size.height / 2f)
                    scale(squeeze, 1f, center) {
                        drawText(layout, color = if (current) (if (g.highlight) scheme.onTertiaryContainer else scheme.onPrimaryContainer) else fg, topLeft = tl, alpha = alpha)
                        if (current) {
                            val edgeLocal = center.x + (x0 + rectW * p - center.x) / squeeze
                            clipRect(left = tl.x - 4f, top = tl.y - 4f, right = edgeLocal, bottom = tl.y + layout.size.height + 4f) {
                                drawText(layout, color = fg, topLeft = tl, alpha = alpha)
                            }
                        }
                    }
                }
            }
            gi++
        }

        // Obstacles: a hit one bursts and fades.
        var oi = c.firstObstacleAfter(fromT)
        while (oi < c.obstacles.size) {
            val o = c.obstacles[oi]
            oi++
            if (o.t > toT) break
            val hitP = if (o.hitAt >= 0) ((t - o.hitAt) / 380f).coerceIn(0f, 1f) else 0f
            if (hitP >= 1f) continue
            drawObstacle(o, sx(o.t), sy(o.bottom), unit * (1f + hitP * 0.6f), t, pulse, 1f - hitP, scheme)
        }

        // Pickups.
        for (p in c.pickups) {
            if (p.t < fromT) continue
            if (p.t > toT) break
            val taken = p.takenAt >= 0
            val k = if (taken) ((t - p.takenAt) / 300f).coerceIn(0f, 1f) else 0f
            if (k >= 1f) continue
            val center = Offset(sx(p.t), sy(p.y) + sin(t / 220f + p.t) * unit * 0.08f)
            val r = unit * 0.3f * (1f + 0.6f * k) * (1f + 0.06f * pulse)
            COOKIE.draw(this, center, r * 1.18f, scheme.primary, rotation = t / 20f, alpha = 0.35f * (1f - k))
            drawCircle(scheme.primaryContainer, r, center, alpha = 1f - k)
            drawGlyph(p.kind, center, r * 0.55f, scheme.onPrimaryContainer, 1f - k)
        }

        // Stars.
        for (s in c.stars) {
            if (s.t < fromT) continue
            if (s.t > toT) break
            val cx = sx(s.t)
            val cy = sy(s.y)
            val r = unit * if (s.big) 0.26f else 0.18f
            if (s.takenAt >= 0) {
                val p = ((t - s.takenAt) / 320f).coerceIn(0f, 1f)
                if (p >= 1f) continue
                drawStar(Offset(cx, cy - p * unit * 0.6f), r * (1f + p), if (s.big) ARCADE_GOLD else scheme.tertiary, alpha = 1f - p, spin = t / 4f)
            } else {
                drawStar(Offset(cx, cy), r * (1f + 0.12f * pulse), if (s.big) ARCADE_GOLD else scheme.tertiary, alpha = 1f, spin = t / 12f)
            }
        }

        // The trail of a jump.
        if (!e.grounded && trail.n > 1) {
            for (k in 0 until trail.n) {
                val idx = (trail.head - 1 - k + trail.t.size) % trail.t.size
                val tt = trail.t[idx]
                if (t - tt > 260) break
                val a = 1f - (t - tt) / 260f
                drawCircle(scheme.primary.copy(alpha = 0.35f * a), unit * 0.07f * a + 1f, Offset(sx(tt) - unit * 0.12f, sy(trail.y[idx]) - unit * 0.18f))
            }
        }

        // The cat.
        val blink = e.running && t < e.invulnUntil && e.lastHitAt > Long.MIN_VALUE && ((t / 90) % 2 == 0L)
        if (!blink) drawCat(Offset(catX, sy(e.y)), unit, t, e, floatAmount, pulse, night, scheme)

        // Popups: points, Perfect!, power-ups, where they happened.
        for (p in e.popups) {
            val age = (t - p.at) / 900f
            if (age !in 0f..1f) continue
            val label = when (p.kind) {
                RunEvent.PERFECT -> labels.perfect + if (e.auto) "" else "  +${p.value}"
                RunEvent.MILESTONE -> "${p.value}!"
                RunEvent.SHIELD_BREAK -> labels.shield
                RunEvent.PICKUP -> when (p.pickup) {
                    PickupKind.SHIELD -> labels.shield
                    PickupKind.MAGNET -> labels.magnet
                    PickupKind.WINGS -> labels.wings
                    PickupKind.DOUBLE -> labels.double
                    else -> labels.heart
                }
                else -> if (e.auto) continue else "+${p.value}"
            }
            val big = p.kind == RunEvent.PERFECT || p.kind == RunEvent.MILESTONE || p.kind == RunEvent.PICKUP
            val layout = popLayouts.getOrPut(label + big) { measurer.measure(label, if (big) popStyle.copy(fontSize = popStyle.fontSize * 1.35f) else popStyle, maxLines = 1, softWrap = false) }
            val color = when (p.kind) {
                RunEvent.PERFECT, RunEvent.MILESTONE -> scheme.tertiary
                RunEvent.PICKUP, RunEvent.SHIELD_BREAK -> scheme.primary
                else -> lerp(scheme.onSurface, scheme.inverseOnSurface, night)
            }
            val pop = if (age < 0.15f) 0.6f + 0.45f * (age / 0.15f) else 1f
            val center = Offset(if (p.kind == RunEvent.MILESTONE) w / 2 else sx(p.t), sy(p.y) - age * unit * 0.8f)
            scale(pop, pop, center) {
                drawText(layout, color = color, topLeft = center - Offset(layout.size.width / 2f, layout.size.height / 2f), alpha = 1f - ((age - 0.7f) / 0.3f).coerceIn(0f, 1f))
            }
        }
    }

    // A hit: a red flash.
    if (e.lastHitAt > Long.MIN_VALUE && sinceHit in 0f..380f) drawRect(scheme.error.copy(alpha = 0.18f * (1f - sinceHit / 380f)))
}

/** One danger, standing on [bottomY] (screen px) at [cx]. */
private fun DrawScope.drawObstacle(o: RunObstacle, cx: Float, bottomY: Float, unit: Float, t: Long, pulse: Float, alpha: Float, scheme: ColorScheme) {
    val spin = t / 14f
    when (o.kind) {
        ObstacleKind.SPIKE, ObstacleKind.TALL, ObstacleKind.CLUSTER -> {
            val r = unit * 0.27f * (1f + 0.05f * pulse)
            val centers = when (o.kind) {
                ObstacleKind.SPIKE -> listOf(Offset(cx, bottomY - r))
                ObstacleKind.TALL -> listOf(Offset(cx, bottomY - r), Offset(cx, bottomY - r * 2.55f))
                else -> listOf(Offset(cx - r * 1.55f, bottomY - r), Offset(cx, bottomY - r * 1.05f), Offset(cx + r * 1.55f, bottomY - r))
            }
            centers.forEachIndexed { i, c ->
                SPIKY.draw(this, c, r, scheme.error, rotation = spin * (if (i % 2 == 0) 1f else -1f), alpha = alpha)
                drawCircle(scheme.errorContainer, r * 0.48f, c, alpha = alpha)
                // A grumpy face: these do not want to be jumped on.
                drawLine(scheme.onErrorContainer, c + Offset(-r * 0.26f, -r * 0.12f), c + Offset(-r * 0.08f, -r * 0.04f), r * 0.09f, StrokeCap.Round, alpha = alpha)
                drawLine(scheme.onErrorContainer, c + Offset(r * 0.26f, -r * 0.12f), c + Offset(r * 0.08f, -r * 0.04f), r * 0.09f, StrokeCap.Round, alpha = alpha)
                drawCircle(scheme.onErrorContainer, r * 0.06f, c + Offset(-r * 0.15f, r * 0.08f), alpha = alpha)
                drawCircle(scheme.onErrorContainer, r * 0.06f, c + Offset(r * 0.15f, r * 0.08f), alpha = alpha)
            }
        }
        ObstacleKind.FLYER_LOW, ObstacleKind.FLYER_MID, ObstacleKind.FLYER_HIGH -> {
            val r = unit * 0.2f
            val c = Offset(cx, bottomY - unit * o.height / 2f + sin(t / 140f + o.t) * unit * 0.03f)
            val flap = sin(t / 60f + o.t % 7)
            // Wings beating.
            for (side in listOf(-1f, 1f)) {
                val wing = Path().apply {
                    moveTo(c.x, c.y)
                    quadraticTo(c.x + side * r * 1.6f, c.y - r * (0.4f + 1.4f * flap), c.x + side * r * 2.1f, c.y - r * 0.2f * flap)
                    quadraticTo(c.x + side * r * 1.2f, c.y + r * 0.4f, c.x, c.y + r * 0.2f)
                    close()
                }
                drawPath(wing, scheme.tertiary.copy(alpha = 0.75f * alpha))
            }
            CLOVER.draw(this, c, r * 1.15f, scheme.tertiary, rotation = 45f + flap * 8f, alpha = alpha)
            drawCircle(scheme.onTertiary, r * 0.2f, c + Offset(-r * 0.35f, -r * 0.1f), alpha = alpha)
            // A beak pointing at the cat.
            val beak = Path().apply { moveTo(c.x - r * 0.7f, c.y); lineTo(c.x - r * 1.25f, c.y + r * 0.12f); lineTo(c.x - r * 0.7f, c.y + r * 0.3f); close() }
            drawPath(beak, ARCADE_GOLD.copy(alpha = alpha))
        }
        ObstacleKind.DRIFTER -> {
            val r = unit * 0.26f * (1f + 0.08f * pulse)
            val c = Offset(cx, bottomY - unit * 0.25f + sin(t / 300f + o.t) * unit * 0.06f)
            BURST.draw(this, c, r, scheme.error, rotation = spin * 0.6f, alpha = alpha)
            drawCircle(scheme.errorContainer, r * 0.42f, c, alpha = alpha)
        }
    }
}

/** A power-up's little sign: shield, magnet, wings, ×2, heart. */
private fun DrawScope.drawGlyph(kind: PickupKind, c: Offset, r: Float, color: Color, alpha: Float = 1f) {
    val stroke = Stroke(r * 0.28f, cap = StrokeCap.Round)
    when (kind) {
        PickupKind.SHIELD -> {
            val p = Path().apply {
                moveTo(c.x, c.y - r); lineTo(c.x + r * 0.85f, c.y - r * 0.6f); lineTo(c.x + r * 0.7f, c.y + r * 0.3f)
                quadraticTo(c.x + r * 0.4f, c.y + r * 0.85f, c.x, c.y + r); quadraticTo(c.x - r * 0.4f, c.y + r * 0.85f, c.x - r * 0.7f, c.y + r * 0.3f)
                lineTo(c.x - r * 0.85f, c.y - r * 0.6f); close()
            }
            drawPath(p, color, alpha = alpha)
        }
        PickupKind.MAGNET -> {
            drawArc(color, 0f, 180f, false, Offset(c.x - r * 0.75f, c.y - r * 0.5f), Size(r * 1.5f, r * 1.4f), style = stroke, alpha = alpha)
            drawLine(color, Offset(c.x - r * 0.75f, c.y + r * 0.2f), Offset(c.x - r * 0.75f, c.y - r * 0.8f), r * 0.28f, StrokeCap.Round, alpha = alpha)
            drawLine(color, Offset(c.x + r * 0.75f, c.y + r * 0.2f), Offset(c.x + r * 0.75f, c.y - r * 0.8f), r * 0.28f, StrokeCap.Round, alpha = alpha)
        }
        PickupKind.WINGS -> for (side in listOf(-1f, 1f)) {
            val p = Path().apply {
                moveTo(c.x, c.y + r * 0.3f)
                quadraticTo(c.x + side * r * 0.4f, c.y - r * 1.1f, c.x + side * r * 1.05f, c.y - r * 0.7f)
                quadraticTo(c.x + side * r * 0.9f, c.y + r * 0.2f, c.x, c.y + r * 0.3f)
                close()
            }
            drawPath(p, color, alpha = alpha)
        }
        PickupKind.DOUBLE -> {
            // ×2: a cross and a two.
            drawLine(color, c + Offset(-r * 0.95f, -r * 0.35f), c + Offset(-r * 0.25f, r * 0.35f), r * 0.22f, StrokeCap.Round, alpha = alpha)
            drawLine(color, c + Offset(-r * 0.25f, -r * 0.35f), c + Offset(-r * 0.95f, r * 0.35f), r * 0.22f, StrokeCap.Round, alpha = alpha)
            val two = Path().apply {
                moveTo(c.x + r * 0.15f, c.y - r * 0.35f)
                quadraticTo(c.x + r * 0.55f, c.y - r * 0.85f, c.x + r * 0.9f, c.y - r * 0.35f)
                quadraticTo(c.x + r * 0.9f, c.y - r * 0.05f, c.x + r * 0.15f, c.y + r * 0.6f)
                lineTo(c.x + r * 0.95f, c.y + r * 0.6f)
            }
            drawPath(two, color, alpha = alpha, style = Stroke(r * 0.22f, cap = StrokeCap.Round))
        }
        PickupKind.HEART -> {
            val p = Path().apply {
                moveTo(c.x, c.y + r * 0.85f)
                cubicTo(c.x - r * 1.3f, c.y - r * 0.1f, c.x - r * 0.6f, c.y - r * 1.1f, c.x, c.y - r * 0.4f)
                cubicTo(c.x + r * 0.6f, c.y - r * 1.1f, c.x + r * 1.3f, c.y - r * 0.1f, c.x, c.y + r * 0.85f)
                close()
            }
            drawPath(p, color, alpha = alpha)
        }
    }
}

private fun DrawScope.drawStar(c: Offset, r: Float, color: Color, alpha: Float, spin: Float) {
    val path = Path()
    for (k in 0 until 10) {
        val a = (k * PI / 5 - PI / 2).toFloat()
        val rr = if (k % 2 == 0) r else r * 0.5f
        val p = Offset(c.x + cos(a) * rr, c.y + sin(a) * rr)
        if (k == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
    }
    path.close()
    rotate(spin % 360f, c) { drawPath(path, color, alpha = alpha) }
}

/** The cat, feet at [feet]: trots, tucks in a jump, flattens to duck, sprawls when weightless. */
private fun DrawScope.drawCat(feet: Offset, unit: Float, t: Long, e: LyricRunEngine, floatAmount: Float, pulse: Float, night: Float, scheme: ColorScheme) {
    val ink = lerp(scheme.onSurface, scheme.inverseOnSurface, night)
    val eye = lerp(scheme.surface, scheme.inverseSurface, night)
    val s = unit * 0.62f
    val sinceLand = (t - e.lastLandAt).toFloat()
    val squash = when {
        e.ducking -> 0.55f
        e.grounded && sinceLand in 0f..140f -> 1f - 0.22f * (1f - sinceLand / 140f)
        e.grounded -> 1f - 0.05f * pulse
        else -> 1f + (e.vy * 18f).coerceIn(-0.12f, 0.12f)
    }
    val tilt = when {
        floatAmount > 0f -> 18f * sin(t / 700f) * floatAmount
        e.running && t - e.lastHitAt in 0..300 -> -25f * (1f - (t - e.lastHitAt) / 300f)
        !e.grounded -> (-e.vy * 2_600f).coerceIn(-22f, 22f)
        else -> 0f
    }
    // Power-ups around the cat: the shield's bubble, the magnet's pull.
    val bodyCenter = feet - Offset(0f, s * 0.45f)
    if (e.shield) {
        drawCircle(scheme.primary.copy(alpha = 0.16f), s * 0.95f, bodyCenter)
        drawCircle(scheme.primary.copy(alpha = 0.7f), s * 0.95f, bodyCenter, style = Stroke(s * 0.06f))
    }
    if (t < e.magnetUntil) {
        val ring = ((t % 700) / 700f)
        drawCircle(scheme.tertiary.copy(alpha = 0.35f * (1f - ring)), s * (0.7f + 1.2f * ring), bodyCenter, style = Stroke(s * 0.05f))
    }
    rotate(tilt, feet) {
        scale(1f / squash.coerceAtLeast(0.7f), squash, feet) {
            val legH = s * 0.2f
            val bodyW = s * 0.86f
            val bodyH = s * 0.42f
            val bodyLeft = feet.x - bodyW * 0.55f
            val bodyTop = feet.y - legH - bodyH
            // Wings while they last, flapping.
            if (t < e.wingsUntil) {
                val flap = sin(t / 70f)
                val wing = Path().apply {
                    moveTo(bodyLeft + bodyW * 0.45f, bodyTop + bodyH * 0.2f)
                    quadraticTo(bodyLeft + bodyW * 0.1f, bodyTop - s * (0.3f + 0.3f * flap), bodyLeft - s * 0.1f, bodyTop - s * 0.05f * flap)
                    quadraticTo(bodyLeft + bodyW * 0.2f, bodyTop + bodyH * 0.3f, bodyLeft + bodyW * 0.45f, bodyTop + bodyH * 0.2f)
                    close()
                }
                drawPath(wing, scheme.primary)
            }
            // Legs: a trot on the ground, tucked in a jump.
            val run = if (e.grounded) sin(t / 55f) else 0f
            val legW = s * 0.09f
            listOf(0.14f, 0.32f, 0.68f, 0.86f).forEachIndexed { i, fx ->
                val phase = if (i % 2 == 0) run else -run
                val x = bodyLeft + bodyW * fx
                val reach = if (e.grounded) legH else legH * 0.55f
                drawLine(ink, Offset(x, bodyTop + bodyH * 0.8f), Offset(x + phase * s * 0.12f + (if (floatAmount > 0f) (fx - 0.5f) * s * 0.3f else 0f), bodyTop + bodyH * 0.8f + reach), legW, StrokeCap.Round)
            }
            // Tail: a wave that follows the beat.
            val tail = Path().apply {
                moveTo(bodyLeft + bodyW * 0.05f, bodyTop + bodyH * 0.3f)
                val wag = sin(t / 160f) * s * 0.12f + pulse * s * 0.06f
                cubicTo(
                    bodyLeft - s * 0.25f, bodyTop + bodyH * 0.1f,
                    bodyLeft - s * 0.2f, bodyTop - s * 0.3f + wag,
                    bodyLeft - s * 0.38f, bodyTop - s * 0.42f + wag,
                )
            }
            drawPath(tail, ink, style = Stroke(width = s * 0.1f, cap = StrokeCap.Round))
            drawRoundRect(ink, Offset(bodyLeft, bodyTop), Size(bodyW, bodyH), CornerRadius(bodyH * 0.5f))
            // Head with ears.
            val head = Offset(bodyLeft + bodyW * 0.92f, bodyTop - s * 0.02f)
            val hr = s * 0.24f
            val ears = Path().apply {
                moveTo(head.x - hr * 0.85f, head.y - hr * 0.35f); lineTo(head.x - hr * 0.6f, head.y - hr * 1.45f); lineTo(head.x - hr * 0.05f, head.y - hr * 0.75f); close()
                moveTo(head.x + hr * 0.05f, head.y - hr * 0.75f); lineTo(head.x + hr * 0.6f, head.y - hr * 1.45f); lineTo(head.x + hr * 0.85f, head.y - hr * 0.35f); close()
            }
            drawPath(ears, ink)
            drawCircle(ink, hr, head)
            val dazed = e.running && t - e.lastHitAt in 0..700
            if (dazed) {
                // × × after a knock.
                for (ex in listOf(head.x + hr * 0.1f, head.x + hr * 0.62f)) {
                    val ey = head.y - hr * 0.08f
                    drawLine(eye, Offset(ex - hr * 0.13f, ey - hr * 0.13f), Offset(ex + hr * 0.13f, ey + hr * 0.13f), hr * 0.1f, StrokeCap.Round)
                    drawLine(eye, Offset(ex + hr * 0.13f, ey - hr * 0.13f), Offset(ex - hr * 0.13f, ey + hr * 0.13f), hr * 0.1f, StrokeCap.Round)
                }
            } else if (floatAmount > 0.5f) {
                drawArc(eye, 200f, 140f, false, Offset(head.x - hr * 0.1f, head.y - hr * 0.3f), Size(hr * 0.42f, hr * 0.42f), style = Stroke(hr * 0.12f, cap = StrokeCap.Round))
                drawArc(eye, 200f, 140f, false, Offset(head.x + hr * 0.42f, head.y - hr * 0.3f), Size(hr * 0.42f, hr * 0.42f), style = Stroke(hr * 0.12f, cap = StrokeCap.Round))
            } else {
                drawCircle(eye, hr * 0.15f, Offset(head.x + hr * 0.1f, head.y - hr * 0.08f))
                drawCircle(eye, hr * 0.15f, Offset(head.x + hr * 0.62f, head.y - hr * 0.08f))
            }
        }
    }
}
