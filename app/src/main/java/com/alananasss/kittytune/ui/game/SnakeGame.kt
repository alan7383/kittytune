@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.game

import androidx.compose.ui.input.key.key
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.StrokeCap
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SportsEsports
import com.alananasss.kittytune.ui.design.FilledIconButton
import com.alananasss.kittytune.ui.design.FilledTonalButton
import com.alananasss.kittytune.ui.design.FilledTonalIconButton
import com.alananasss.kittytune.ui.design.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.alananasss.kittytune.ui.design.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.SentimentDissatisfied
import com.alananasss.kittytune.ui.design.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.R
import com.alananasss.kittytune.audio.haptics.HapticUtil
import com.alananasss.kittytune.data.BlockManager
import com.alananasss.kittytune.data.wave.MyWave
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.player.PlaybackContext
import com.alananasss.kittytune.ui.player.PlayerViewModel
import com.alananasss.kittytune.ui.widget.pet.PetConfig
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import java.io.File
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * "Eat this playlist" — the KittyTune snake (inspired by Spotify's game of the same name).
 * Every cover the snake swallows starts playing: the playlist becomes the game, the game
 * becomes the playlist. Also runs as a MyWave mode ([SnakeGameMode.WAVE]) where the menu is
 * fresh finds the listener has never heard, so hunting for new music plays like a game.
 */
/** PLAYLIST and WAVE serve covers; CLASSIC serves plain treats and needs no songs at all. */
enum class SnakeGameMode { PLAYLIST, WAVE, CLASSIC }

data class SnakeGameRequest(
    val title: String,
    val mode: SnakeGameMode,
    val tracks: List<Track> = emptyList(),
)

/** Shared launch point (like LikeAllPrompt): ask anywhere, one host shows the game. */
object SnakeGameLauncher {
    const val PREFS = "snake_game"
    const val KEY_BEST = "best_score"

    var pending by mutableStateOf<SnakeGameRequest?>(null)
        private set

    fun launch(request: SnakeGameRequest) {
        if (request.mode == SnakeGameMode.PLAYLIST && request.tracks.isEmpty()) return
        pending = request
    }

    fun dismiss() {
        pending = null
    }

    fun bestScore(context: Context): Int =
        runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_BEST, 0)
        }.getOrDefault(0)

    fun saveBestScore(context: Context, score: Int) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putInt(KEY_BEST, score).apply()
        } catch (_: Throwable) {}
    }

    private const val KEY_MUSIC = "play_music"

    /**
     * Whether a swallowed cover plays its song. Off by default: the snake is a game first, and starting it must not
     * replace what is playing. [changePlayMusic] also remembers the choice.
     */
    var playMusic by mutableStateOf(
        runCatching {
            com.alananasss.kittytune.KittyTuneApp.instance.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_MUSIC, false)
        }.getOrDefault(false)
    )

    fun changePlayMusic(on: Boolean) {
        playMusic = on
        try {
            com.alananasss.kittytune.KittyTuneApp.instance.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_MUSIC, on).apply()
        } catch (_: Throwable) {}
    }

    /** Best score without a context, for the arcade's cards. */
    fun bestScore(): Int = bestScore(com.alananasss.kittytune.KittyTuneApp.instance)
}

// ─── Game model ─────────────────────────────────────────────────────────────────────────

enum class SnakePhase { IDLE, RUNNING, PAUSED, OVER, WIN }

enum class SnakeDirection { UP, DOWN, LEFT, RIGHT }

data class SnakeCell(val x: Int, val y: Int)

/** Something to eat: a cover (its song plays when music is on) or, with no track, a plain treat. */
data class SnakeFood(val track: Track?, val cell: SnakeCell)

/**
 * The snake itself. Pure state, no UI: the screen ticks it and reads the state back.
 * [onEat] fires once per swallowed track, on the tick that swallowed it.
 */
internal class SnakeEngine(
    val cols: Int,
    val rows: Int,
    tracks: List<Track>,
    /** The wave and the classic game never run dry: an empty board is not a win. */
    private val endless: Boolean = false,
    val onEat: (Track?) -> Unit = {},
) {
    var phase by mutableStateOf(SnakePhase.IDLE)
    var snake by mutableStateOf(listOf<SnakeCell>())
    var direction by mutableStateOf(SnakeDirection.RIGHT)
    var foods by mutableStateOf(listOf<SnakeFood>())
    var score by mutableStateOf(0)
    var speedMs by mutableStateOf(START_SPEED_MS)
    var lastEaten by mutableStateOf<Track?>(null)
    /** The snake one step ago, so the screen can glide between steps instead of jumping cell to cell. */
    var previous: List<SnakeCell> = emptyList()
        private set

    private val turns = ArrayDeque<SnakeDirection>()
    // The menu is eaten in list order: the track that is already playing is not on the board,
    // so the first bite is the NEXT track of the list, then the one after it, and so on.
    private val pool = tracks.toMutableList()
    private var poolIndex = 0

    /** Tracks still waiting to be put on the board. */
    val remaining: Int get() = pool.size - poolIndex

    /** More songs for an endless menu; an empty board gets its next cover at once. */
    fun append(tracks: List<Track>) {
        val known = pool.map { it.id }.toHashSet()
        pool += tracks.filter { it.id !in known }
        if (foods.size < FOODS_ON_BOARD) spawnFood()?.let { foods = foods + it }
    }

    init {
        placeSnake()
        spawnInitialFoods()
    }

    val trackCount: Int get() = pool.size

    private fun placeSnake() {
        val startY = rows / 2
        val startX = cols / 2
        snake = listOf(
            SnakeCell(startX + 1, startY),
            SnakeCell(startX, startY),
            SnakeCell(startX - 1, startY),
        )
        previous = snake
    }

    private fun spawnInitialFoods() {
        foods = emptyList()
        repeat(if (pool.isEmpty() && endless) FOODS_ON_BOARD else min(FOODS_ON_BOARD, pool.size)) { spawnFood()?.let { foods = foods + it } }
    }

    /** A fresh run on the same menu: the board is restocked in list order, the snake goes home. */
    fun reset() {
        turns.clear()
        poolIndex = 0
        direction = SnakeDirection.RIGHT
        score = 0
        speedMs = START_SPEED_MS
        lastEaten = null
        placeSnake()
        spawnInitialFoods()
        phase = SnakePhase.IDLE
    }

    /** Any input or tap starts (or resumes) the run. */
    fun ensureRunning() {
        if (phase == SnakePhase.IDLE || phase == SnakePhase.PAUSED) phase = SnakePhase.RUNNING
    }

    fun pause() {
        if (phase == SnakePhase.RUNNING) phase = SnakePhase.PAUSED
    }

    /** Queues a turn; a direct reverse and a no-op are dropped so the snake cannot bite itself on the spot. */
    fun turn(dir: SnakeDirection) {
        val last = turns.lastOrNull() ?: direction
        if (dir == last || dir == opposite(last)) return
        if (turns.size < 2) turns.add(dir)
    }

    fun step() {
        if (phase != SnakePhase.RUNNING) return
        if (turns.isNotEmpty()) direction = turns.removeFirst()

        val head = snake.first()
        // The edges wrap round: leaving on one side comes back on the other, only biting yourself ends the run.
        val newHead = when (direction) {
            SnakeDirection.UP -> SnakeCell(head.x, (head.y - 1 + rows) % rows)
            SnakeDirection.DOWN -> SnakeCell(head.x, (head.y + 1) % rows)
            SnakeDirection.LEFT -> SnakeCell((head.x - 1 + cols) % cols, head.y)
            SnakeDirection.RIGHT -> SnakeCell((head.x + 1) % cols, head.y)
        }
        previous = snake

        val food = foods.firstOrNull { it.cell == newHead }
        if (food == null) {
            val body = snake.dropLast(1) // the tail cell is vacated this tick, it is safe to enter
            if (body.any { it == newHead }) {
                phase = SnakePhase.OVER
                return
            }
            snake = listOf(newHead) + body
        } else {
            if (snake.any { it == newHead }) {
                phase = SnakePhase.OVER
                return
            }
            snake = listOf(newHead) + snake
            foods = foods - food
            score++
            speedMs = (speedMs - SPEED_STEP_MS).coerceAtLeast(MIN_SPEED_MS)
            lastEaten = food.track
            onEat(food.track)
            spawnFood()?.let { foods = foods + it }
            if (foods.isEmpty() && !endless) phase = SnakePhase.WIN
        }
    }

    private fun spawnFood(): SnakeFood? {
        // No songs at all (the classic game): an endless supply of treats.
        val treat = pool.isEmpty() && endless
        if (!treat && poolIndex >= pool.size) return null
        val occupied = snake.toHashSet() + foods.map { it.cell }
        val free = mutableListOf<SnakeCell>()
        for (x in 0 until cols) for (y in 0 until rows) {
            val cell = SnakeCell(x, y)
            if (cell !in occupied) free.add(cell)
        }
        if (free.isEmpty()) return null
        val track = if (treat) null else pool[poolIndex++]
        return SnakeFood(track, free.random())
    }

    private fun opposite(dir: SnakeDirection): SnakeDirection = when (dir) {
        SnakeDirection.UP -> SnakeDirection.DOWN
        SnakeDirection.DOWN -> SnakeDirection.UP
        SnakeDirection.LEFT -> SnakeDirection.RIGHT
        SnakeDirection.RIGHT -> SnakeDirection.LEFT
    }

    private companion object {
        const val FOODS_ON_BOARD = 1
        /** A brisk start that ramps up with every swallowed track. */
        const val START_SPEED_MS = 160f
        const val SPEED_STEP_MS = 4f
        const val MIN_SPEED_MS = 75f
    }
}

// ─── Host ───────────────────────────────────────────────────────────────────────────────

/** Put once near the top of the window; shows the game whenever [SnakeGameLauncher.launch] has been called. */
@Composable
fun SnakeGameHost(playerViewModel: PlayerViewModel) {
    val request = SnakeGameLauncher.pending ?: return
    Dialog(
        onDismissRequest = { SnakeGameLauncher.dismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        SnakeGameScreen(
            request = request,
            playerViewModel = playerViewModel,
            onClose = { SnakeGameLauncher.dismiss() },
        )
    }
}

// ─── Screen ─────────────────────────────────────────────────────────────────────────────

private const val COLS = 15
private const val ROWS = 21

/** Same navigation id the "My Wave" card uses, so wave playback keeps topping itself up. */
private const val MY_WAVE_NAV_ID = "my_wave"

@Composable
fun SnakeGameScreen(
    request: SnakeGameRequest,
    playerViewModel: PlayerViewModel,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val isWave = request.mode == SnakeGameMode.WAVE
    val isClassic = request.mode == SnakeGameMode.CLASSIC

    // The wave gathers its own menu: fresh finds, one batch per run.
    var waveReloadKey by remember { mutableStateOf(0) }
    var waveTracks by remember { mutableStateOf<List<Track>?>(null) }
    if (isWave) {
        LaunchedEffect(waveReloadKey) {
            waveTracks = runCatching {
                MyWave.nextBatch(MyWave.WaveMode.DISCOVER, exclude = emptySet())
            }.getOrDefault(emptyList())
        }
    }

    val menu = when (request.mode) {
        SnakeGameMode.PLAYLIST -> request.tracks
        SnakeGameMode.WAVE -> waveTracks
        SnakeGameMode.CLASSIC -> emptyList()
    }
    val sourceTracks = remember(menu) {
        menu?.let { BlockManager.filterBlocked(it).distinctBy(Track::id) }
    }

    var best by remember { mutableStateOf(SnakeGameLauncher.bestScore(context)) }

    Surface(modifier = Modifier.fillMaxSize(), color = scheme.surfaceContainerLow) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                GameBadge()
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(if (isClassic) R.string.arcade_snake else if (isWave) R.string.game_wave_title else R.string.game_eat_playlist),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        if (isClassic) stringResource(R.string.snake_classic_sub) else request.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                // Songs or no songs: off by default, so a game never starts a mix on its own.
                val musicOn = SnakeGameLauncher.playMusic
                val waveTitle = stringResource(R.string.wave_title)
                FilledTonalIconToggleButton(
                    checked = musicOn,
                    onCheckedChange = { on ->
                        SnakeGameLauncher.changePlayMusic(on)
                        // The classic board has no songs to play: switching music on serves the wave instead.
                        if (on && isClassic) SnakeGameLauncher.launch(SnakeGameRequest(waveTitle, SnakeGameMode.WAVE))
                    },
                    shapes = IconButtonDefaults.toggleableShapes(),
                ) {
                    Icon(if (musicOn) Icons.Rounded.MusicNote else Icons.Rounded.MusicOff, contentDescription = stringResource(R.string.snake_play_music))
                }
                Spacer(Modifier.width(6.dp))
                // The other games of the arcade, one tap away.
                FilledTonalIconButton(
                    onClick = hapticAction(HapticKind.UI) {
                        SnakeGameLauncher.dismiss()
                        ArcadeLauncher.open()
                    },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.Apps, contentDescription = stringResource(R.string.arcade_title))
                }
                Spacer(Modifier.width(6.dp))
                FilledTonalIconButton(
                    onClick = hapticAction(HapticKind.UI, onClose),
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.btn_close))
                }
            }
            Spacer(Modifier.height(14.dp))

            when {
                isWave && waveTracks == null -> GameMessage(stringResource(R.string.game_loading), loading = true)
                !isClassic && sourceTracks.isNullOrEmpty() -> GameMessage(stringResource(R.string.game_empty))
                else -> SnakeGameBoardArea(
                    sourceTracks = sourceTracks.orEmpty(),
                    isClassic = isClassic,
                    request = request,
                    playerViewModel = playerViewModel,
                    isWave = isWave,
                    best = best,
                    onBest = {
                        if (it > best) {
                            best = it
                            SnakeGameLauncher.saveBestScore(context, it)
                        }
                    },
                    onRestartWave = {
                        waveReloadKey++
                        waveTracks = null
                    },
                    onClose = onClose,
                )
            }
        }
    }
}

@Composable
private fun SnakeGameBoardArea(
    sourceTracks: List<Track>,
    isClassic: Boolean,
    request: SnakeGameRequest,
    playerViewModel: PlayerViewModel,
    isWave: Boolean,
    best: Int,
    onBest: (Int) -> Unit,
    onRestartWave: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    // The snake wears the pet cat's coat: fur for the body, its eyes and markings for the face.
    val pet = remember { PetConfig.load(context) }

    val engine = remember(sourceTracks) {
        SnakeEngine(COLS, ROWS, sourceTracks.drop(1).ifEmpty { sourceTracks }, endless = isWave || isClassic) {
            HapticUtil.performUIHaptic(context)
        }
    }
    // Every song the board can serve: the first batch, then what the wave adds while the snake eats.
    var menu by remember(engine) { mutableStateOf(sourceTracks) }
    if (isWave) {
        LaunchedEffect(engine, engine.remaining < 2) {
            if (engine.remaining >= 2) return@LaunchedEffect
            val more = runCatching { MyWave.nextBatch(MyWave.WaveMode.DISCOVER, exclude = menu.map { it.id }.toSet()) }.getOrDefault(emptyList())
            val fresh = BlockManager.filterBlocked(more).distinctBy(Track::id).filter { t -> menu.none { it.id == t.id } }
            if (fresh.isNotEmpty()) {
                menu = menu + fresh
                engine.append(fresh)
            }
        }
    }
    TrackGamePlaytime(GameId.SNAKE, active = engine.phase == SnakePhase.RUNNING, needsInput = false)

    // Start and steering share the same entry point. Pausing the game keeps the selected song. With music off (the
    // default) nothing is ever played: the covers are just food.
    val musicOn = SnakeGameLauncher.playMusic && !isClassic
    val bannerTrack = if (!musicOn || engine.phase == SnakePhase.IDLE) null else engine.lastEaten ?: sourceTracks.firstOrNull()
    var queueStarted by remember(engine) { mutableStateOf(false) }
    LaunchedEffect(engine, bannerTrack) {
        val track = bannerTrack ?: return@LaunchedEffect
        val startMs = TrackHighlights.startMs(context, track)
        ensureActive()
        val queue = menu
        if (queue.none { it.id == track.id }) return@LaunchedEffect
        if (!queueStarted || !playerViewModel.playTrackInQueue(track.id, startAtPositionMs = startMs)) {
            playerViewModel.playPlaylist(
                tracks = queue,
                startIndex = queue.indexOfFirst { it.id == track.id },
                context = if (isWave) PlaybackContext(request.title, navigationId = MY_WAVE_NAV_ID) else null,
                maintainPlayerState = true,
                respectShuffle = false,
                startAtPositionMs = startMs,
            )
            queueStarted = true
        }
    }

    val restart: () -> Unit = {
        if (isWave) onRestartWave() // the wave loads a fresh batch; the board re-enters on its own
        engine.reset()
    }
    val togglePause: () -> Unit = {
        when (engine.phase) {
            SnakePhase.RUNNING -> engine.pause()
            SnakePhase.IDLE, SnakePhase.PAUSED -> engine.ensureRunning()
            SnakePhase.OVER, SnakePhase.WIN -> restart()
        }
    }

    // The ticker runs on frames, not on a restarted delay: steps land on time whatever else the app is doing, and
    // the snake glides between cells. Brisk at first, frantic once the menu is half eaten.
    val stepProgress = remember(engine) { mutableFloatStateOf(1f) }
    LaunchedEffect(engine, engine.phase) {
        if (engine.phase != SnakePhase.RUNNING) return@LaunchedEffect
        var elapsed = 0f
        runGameFrames { dt ->
            elapsed += dt * 1000f
            val period = engine.speedMs
            if (elapsed >= period) {
                elapsed = (elapsed - period).coerceAtMost(period * 0.5f)
                engine.step()
            }
            stepProgress.floatValue = (elapsed / engine.speedMs).coerceIn(0f, 1f)
            engine.phase == SnakePhase.RUNNING
        }
    }

    // Records the best the moment a run ends.
    LaunchedEffect(engine.phase) {
        if (engine.phase == SnakePhase.OVER || engine.phase == SnakePhase.WIN) onBest(engine.score)
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScoreCards(engine.score, best, engine.trackCount)
        NowPlayingCard(bannerTrack) {
            onClose()
            playerViewModel.isPlayerExpanded = true
        }
        SnakeBoard(
            engine = engine,
            progress = { stepProgress.floatValue },
            pet = pet,
            isWave = isWave,
            isClassic = isClassic,
            best = best,
            onStart = engine::ensureRunning,
            onRestart = restart,
            onClose = onClose,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
        DirectionPad(
            phase = engine.phase,
            onTurn = { direction ->
                engine.turn(direction)
                engine.ensureRunning()
            },
            onTogglePause = togglePause,
        )
    }
}

/** The board itself: the grid, the covers to eat, the snake, and what to do when it is not running. */
@Composable
private fun SnakeBoard(
    engine: SnakeEngine,
    progress: () -> Float,
    pet: com.alananasss.kittytune.ui.widget.pet.PetSettings,
    isWave: Boolean,
    isClassic: Boolean,
    best: Int,
    onStart: () -> Unit,
    onRestart: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    var dragAccum by remember { mutableStateOf(Offset.Zero) }
    val gridColor = scheme.outlineVariant.copy(alpha = 0.45f)
    val glowColor = scheme.tertiary
    val treatColor = scheme.tertiary
    val treatEye = scheme.onTertiary

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val cell = min(constraints.maxWidth.toFloat() / COLS, constraints.maxHeight.toFloat() / ROWS)
        val cellDp = with(density) { cell.toDp() }
        val boardW = with(density) { (cell * COLS).toDp() }
        val boardH = with(density) { (cell * ROWS).toDp() }

        Box(
            modifier = Modifier
                .size(boardW, boardH)
                .clip(RoundedCornerShape(28.dp))
                .background(scheme.surfaceContainerLowest)
                .pointerInput(engine) {
                    detectDragGestures(
                        onDragStart = { dragAccum = Offset.Zero },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            dragAccum += dragAmount
                            val threshold = cell * 0.85f
                            if (abs(dragAccum.x) > threshold || abs(dragAccum.y) > threshold) {
                                val dir = if (abs(dragAccum.x) > abs(dragAccum.y)) {
                                    if (dragAccum.x > 0) SnakeDirection.RIGHT else SnakeDirection.LEFT
                                } else {
                                    if (dragAccum.y > 0) SnakeDirection.DOWN else SnakeDirection.UP
                                }
                                engine.turn(dir)
                                engine.ensureRunning()
                                dragAccum = Offset.Zero
                            }
                        },
                    )
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawGrid(cell, gridColor)
                drawFoodsGlow(engine.foods, cell, glowColor)
                drawTreats(engine.foods, cell, treatColor, treatEye)
                drawSnake(
                    engine.snake, engine.previous, if (engine.phase == SnakePhase.RUNNING) progress() else 1f, cell,
                    fur = Color(pet.palette.fur),
                    shade = Color(pet.palette.shade),
                    mark = Color(pet.palette.mark),
                    eyeColor = Color(pet.eyeColor),
                )
            }

            engine.foods.forEach { food ->
                val track = food.track ?: return@forEach // treats are drawn on the canvas
                val appeared = remember(track.id, food.cell) { Animatable(0.4f) }
                LaunchedEffect(track.id, food.cell) {
                    appeared.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 500f))
                }
                AsyncImage(
                    model = trackImageModel(track),
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .offset { IntOffset((food.cell.x * cell).roundToInt(), (food.cell.y * cell).roundToInt()) }
                        .size(cellDp)
                        .padding(2.5.dp)
                        .graphicsLayer {
                            scaleX = appeared.value
                            scaleY = appeared.value
                        }
                        .clip(RoundedCornerShape(8.dp))
                        .background(scheme.surfaceContainerHighest),
                )
            }

            val overlayAlpha by animateFloatAsState(
                targetValue = if (engine.phase == SnakePhase.RUNNING) 0f else 1f,
                label = "overlay",
            )
            if (overlayAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = overlayAlpha }
                        .background(scheme.scrim.copy(alpha = 0.45f))
                        .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    when (engine.phase) {
                        SnakePhase.IDLE -> GameOverlayCard(
                            title = stringResource(if (isWave) R.string.game_wave_idle else R.string.game_idle),
                            body = stringResource(if (isClassic || !SnakeGameLauncher.playMusic) R.string.snake_treat_hint else R.string.game_eat_hint),
                            primary = { BigPlayButton(onStart) },
                        )
                        SnakePhase.PAUSED -> GameOverlayCard(
                            title = stringResource(R.string.game_paused),
                            primary = { BigPlayButton(onStart) },
                        )
                        SnakePhase.OVER -> GameOverlayCard(
                            title = stringResource(R.string.game_over),
                            body = stringResource(R.string.game_score, engine.score) + "  ·  " + stringResource(R.string.game_best, best),
                            icon = Icons.Rounded.SentimentDissatisfied,
                            primary = { RestartButtons(onRestart, onClose) },
                        )
                        SnakePhase.WIN -> GameOverlayCard(
                            title = stringResource(if (isWave) R.string.game_wave_finished else R.string.game_finished_title),
                            body = stringResource(R.string.game_finished_text, engine.score),
                            icon = Icons.Rounded.EmojiEvents,
                            primary = { RestartButtons(onRestart, onClose) },
                        )
                        SnakePhase.RUNNING -> Unit
                    }
                }
            }
        }
    }
}

// ─── Pieces ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun GameBadge() {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(MaterialShapes.Cookie9Sided.toShape())
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.SportsEsports, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(26.dp))
    }
}

/** Songs eaten (the score), the best run, and how far through the menu this run is. */
@Composable
private fun ScoreCards(score: Int, best: Int, total: Int) {
    val scheme = MaterialTheme.colorScheme
    val scoreScale = remember { Animatable(1f) }
    LaunchedEffect(score) {
        if (score > 0) {
            scoreScale.snapTo(1.25f)
            scoreScale.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 600f))
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = RoundedCornerShape(22.dp), color = scheme.primaryContainer, modifier = Modifier.weight(1f)) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.MusicNote, null, tint = scheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(stringResource(R.string.game_score_label), style = MaterialTheme.typography.labelSmall, color = scheme.onPrimaryContainer)
                    Text(
                        if (total > 0) "$score / $total" else "$score",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onPrimaryContainer,
                        modifier = Modifier.graphicsLayer {
                            scaleX = scoreScale.value
                            scaleY = scoreScale.value
                        },
                    )
                }
            }
        }
        Surface(shape = RoundedCornerShape(22.dp), color = scheme.surfaceContainerHigh, modifier = Modifier.weight(1f)) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.EmojiEvents, null, tint = scheme.tertiary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(stringResource(R.string.game_best_label), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                    Text("$best", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/** The song the last cover played; a tap opens the player on it. */
@Composable
private fun NowPlayingCard(track: Track?, onOpenPlayer: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    AnimatedVisibility(
        visible = track != null,
        enter = fadeIn() + scaleIn(initialScale = 0.92f),
        exit = fadeOut() + scaleOut(targetScale = 0.92f),
    ) {
        FilledTonalButton(
            onClick = hapticAction(HapticKind.UI, onOpenPlayer),
            shapes = ButtonDefaults.shapes(),
            contentPadding = PaddingValues(10.dp),
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = scheme.secondaryContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            AsyncImage(
                model = trackImageModel(track),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(scheme.surfaceContainerHighest),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.game_now_playing), style = MaterialTheme.typography.labelSmall, color = scheme.primary, fontWeight = FontWeight.Bold)
                Text(
                    listOfNotNull(track?.title, track?.displayArtist?.takeIf { it.isNotBlank() }).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
        }
    }
}

/** A cross of arrows around pause / play, under the thumb. Swiping on the board steers too. */
@Composable
private fun DirectionPad(phase: SnakePhase, onTurn: (SnakeDirection) -> Unit, onTogglePause: () -> Unit) {
    val running = phase == SnakePhase.RUNNING
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        PadButton(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.game_up)) { onTurn(SnakeDirection.UP) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PadButton(Icons.Rounded.KeyboardArrowLeft, stringResource(R.string.game_left)) { onTurn(SnakeDirection.LEFT) }
            FilledIconButton(
                onClick = hapticAction(HapticKind.MEDIUM, onTogglePause),
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(PAD_BUTTON_SIZE),
            ) {
                Icon(
                    if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(if (running) R.string.action_pause else R.string.btn_play),
                    modifier = Modifier.size(28.dp),
                )
            }
            PadButton(Icons.Rounded.KeyboardArrowRight, stringResource(R.string.game_right)) { onTurn(SnakeDirection.RIGHT) }
        }
        PadButton(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.game_down)) { onTurn(SnakeDirection.DOWN) }
    }
}

@Composable
private fun PadButton(icon: ImageVector, desc: String, onClick: () -> Unit) {
    FilledTonalIconButton(
        onClick = hapticAction(HapticKind.LIGHT, onClick),
        shapes = IconButtonDefaults.shapes(),
        modifier = Modifier.size(PAD_BUTTON_SIZE),
    ) {
        Icon(icon, contentDescription = desc, modifier = Modifier.size(30.dp))
    }
}

private val PAD_BUTTON_SIZE = 60.dp

@Composable
private fun GameOverlayCard(
    title: String,
    body: String? = null,
    icon: ImageVector? = null,
    primary: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(32.dp), color = scheme.surfaceContainerHigh, modifier = Modifier.widthIn(max = 320.dp)) {
        Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (icon != null) {
                Box(
                    modifier = Modifier.size(64.dp).clip(MaterialShapes.SoftBurst.toShape()).background(scheme.tertiaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, null, tint = scheme.onTertiaryContainer, modifier = Modifier.size(32.dp))
                }
                Spacer(Modifier.height(14.dp))
            }
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            if (body != null) {
                Spacer(Modifier.height(6.dp))
                Text(body, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(18.dp))
            primary()
        }
    }
}

@Composable
private fun BigPlayButton(onClick: () -> Unit) {
    FilledIconButton(
        onClick = hapticAction(HapticKind.STRONG, onClick),
        shapes = IconButtonDefaults.shapes(),
        modifier = Modifier.size(80.dp),
    ) {
        Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.btn_play), modifier = Modifier.size(40.dp))
    }
}

@Composable
private fun RestartButtons(onRestart: () -> Unit, onClose: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Button(onClick = hapticAction(HapticKind.MEDIUM, onRestart), shapes = ButtonDefaults.shapes(), modifier = Modifier.height(52.dp)) {
            Icon(Icons.Rounded.Refresh, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.game_restart))
        }
        TextButton(onClick = hapticAction(HapticKind.UI, onClose), shapes = ButtonDefaults.shapes()) {
            Text(stringResource(R.string.btn_close))
        }
    }
}

@Composable
private fun GameMessage(text: String, loading: Boolean = false) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxSize().padding(32.dp),
    ) {
        if (loading) {
            ContainedLoadingIndicator(Modifier.size(64.dp))
        } else {
            Box(
                modifier = Modifier.size(72.dp).clip(MaterialShapes.Cookie12Sided.toShape()).background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.SportsEsports, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(32.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

// ─── Canvas drawing ─────────────────────────────────────────────────────────────────────


private fun DrawScope.drawGrid(cell: Float, color: Color) {
    for (x in 1 until COLS) {
        for (y in 1 until ROWS) {
            drawCircle(
                color = color,
                radius = cell * 0.045f,
                center = Offset(x * cell, y * cell),
            )
        }
    }
}

private fun DrawScope.drawFoodsGlow(foods: List<SnakeFood>, cell: Float, color: Color) {
    foods.forEach { food ->
        drawCircle(
            color = color.copy(alpha = 0.26f),
            radius = cell * 0.72f,
            center = Offset(
                food.cell.x * cell + cell / 2f,
                food.cell.y * cell + cell / 2f,
            ),
        )
    }
}

/** A plain treat: a little fish, nose toward the right. */
private fun DrawScope.drawTreats(foods: List<SnakeFood>, cell: Float, color: Color, eye: Color) {
    foods.forEach { food ->
        if (food.track != null) return@forEach
        val cx = food.cell.x * cell + cell / 2f
        val cy = food.cell.y * cell + cell / 2f
        drawOval(color, Offset(cx - cell * 0.3f, cy - cell * 0.2f), Size(cell * 0.5f, cell * 0.4f))
        drawTriangle(Offset(cx - cell * 0.2f, cy), Offset(cx - cell * 0.42f, cy - cell * 0.18f), Offset(cx - cell * 0.42f, cy + cell * 0.18f), color)
        drawCircle(eye, cell * 0.045f, Offset(cx + cell * 0.08f, cy - cell * 0.04f))
    }
}

private fun DrawScope.drawSnake(
    snake: List<SnakeCell>,
    previous: List<SnakeCell>,
    progress: Float,
    cell: Float,
    fur: Color,
    shade: Color,
    mark: Color,
    eyeColor: Color,
) {
    val ink = Color(0xFF101015)
    // Each segment glides from where it was a step ago; one that wrapped round the edge just appears.
    val points = snake.mapIndexed { i, seg ->
        val from = previous.getOrNull(i) ?: previous.lastOrNull() ?: seg
        val far = abs(from.x - seg.x) + abs(from.y - seg.y) > 1
        val t = if (far) 1f else progress
        Offset((from.x + (seg.x - from.x) * t + 0.5f) * cell, (from.y + (seg.y - from.y) * t + 0.5f) * cell)
    }
    val bodyWidth = cell * 0.78f
    for (i in points.indices.reversed()) {
        val color = if (i == 0) fur else fur.copy(alpha = (0.95f - i * 0.015f).coerceAtLeast(0.55f))
        val width = bodyWidth * (1f - (i.toFloat() / (points.size + 6)) * 0.35f)
        if (i + 1 < points.size) {
            val a = points[i]
            val b = points[i + 1]
            if ((a - b).getDistance() < cell * 1.5f) drawLine(color, a, b, strokeWidth = width, cap = StrokeCap.Round)
        }
        drawCircle(color, width / 2f, points[i])
    }
    // A darker stripe now and then: the coat's markings along the back.
    points.forEachIndexed { i, p -> if (i > 0 && i % 3 == 0) drawCircle(shade.copy(alpha = 0.55f), bodyWidth * 0.16f, p) }

    // The head is the pet cat's face: its fur, its eye colour, its markings for the nose.
    val headPoint = points.firstOrNull() ?: return
    val cx = headPoint.x
    val cy = headPoint.y
    val earSize = cell * 0.2f
    val leftEar = listOf(
        Offset(cx - cell * 0.26f, cy - cell * 0.12f),
        Offset(cx - cell * 0.3f, cy - cell * 0.12f - earSize),
        Offset(cx - cell * 0.06f, cy - cell * 0.26f),
    )
    val rightEar = listOf(
        Offset(cx + cell * 0.26f, cy - cell * 0.12f),
        Offset(cx + cell * 0.3f, cy - cell * 0.12f - earSize),
        Offset(cx + cell * 0.06f, cy - cell * 0.26f),
    )
    listOf(leftEar, rightEar).forEach { ear ->
        drawTriangle(ear[0], ear[1], ear[2], fur)
        // Inner ear tinted with the coat's shade colour.
        val c = centroid(ear)
        val inner = ear.map { p -> Offset(p.x * 0.45f + c.x * 0.55f, p.y * 0.45f + c.y * 0.55f) }
        drawTriangle(inner[0], inner[1], inner[2], shade)
    }
    // Eyes in the pet's eye colour, with a dark socket and a catchlight.
    val eyeRadius = cell * 0.07f
    listOf(
        Offset(cx - cell * 0.16f, cy + cell * 0.02f),
        Offset(cx + cell * 0.16f, cy + cell * 0.02f),
    ).forEach { center ->
        drawCircle(ink, eyeRadius * 1.45f, center)
        drawCircle(eyeColor, eyeRadius, center)
        drawCircle(
            Color.White.copy(alpha = 0.85f), eyeRadius * 0.32f,
            Offset(center.x - eyeRadius * 0.3f, center.y - eyeRadius * 0.35f),
        )
    }
    // Nose in the coat's marking colour.
    drawCircle(mark, eyeRadius * 0.62f, Offset(cx, cy + cell * 0.18f))
}

private fun centroid(points: List<Offset>): Offset = Offset(
    points.sumOf { it.x.toDouble() }.toFloat() / points.size,
    points.sumOf { it.y.toDouble() }.toFloat() / points.size,
)

private fun DrawScope.drawTriangle(a: Offset, b: Offset, c: Offset, color: Color) {
    val path = Path().apply {
        moveTo(a.x, a.y)
        lineTo(b.x, b.y)
        lineTo(c.x, c.y)
        close()
    }
    drawPath(path, color)
}

private fun trackImageModel(track: Track?): Any {
    if (track == null) return ""
    val art = track.thumbnailUrl
    return if (art.startsWith("/")) File(art) else art
}

/** Which way a key steers, whatever the keyboard: arrows, WASD (QWERTY), ZQSD (AZERTY), the number pad, a d-pad. */
internal fun steeringFor(key: androidx.compose.ui.input.key.Key, char: Char? = null): SnakeDirection? {
    val k = androidx.compose.ui.input.key.Key
    val lower = char?.lowercaseChar()
    return when {
        key == k.DirectionUp || key == k.NumPad8 || key == k.W || key == k.Z || lower == 'z' || lower == 'w' -> SnakeDirection.UP
        key == k.DirectionDown || key == k.NumPad2 || key == k.NumPad5 || key == k.S || lower == 's' -> SnakeDirection.DOWN
        key == k.DirectionLeft || key == k.NumPad4 || key == k.A || key == k.Q || lower == 'q' || lower == 'a' -> SnakeDirection.LEFT
        key == k.DirectionRight || key == k.NumPad6 || key == k.D || lower == 'd' -> SnakeDirection.RIGHT
        else -> null
    }
}

internal fun steeringFor(event: androidx.compose.ui.input.key.KeyEvent): SnakeDirection? {
    val code = event.nativeKeyEvent.unicodeChar
    val char = if (code > 0) code.toChar() else null
    return steeringFor(event.key, char)
}
