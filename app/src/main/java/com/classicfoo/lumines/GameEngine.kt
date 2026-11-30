package com.classicfoo.lumines

import java.util.Random
import kotlin.math.abs
import kotlin.math.max

internal class GameEngine(
    initialBest: Int,
    private val onBestChanged: (Int) -> Unit,
    private val onEvent: (Event) -> Unit = {},
) {
    enum class Mode { INTRO, PLAYING, PAUSED, GAME_OVER }

    data class Piece(val x: Int, val y: Int, val colors: IntArray)
    data class MarkedSquare(val x: Int, val y: Int, val color: Int)
    data class BoardCell(val x: Int, val y: Int, val color: Int)
    enum class EventType { STARTED, PAUSED, RESUMED, MOVED, ROTATED, SWAPPED, HARD_DROPPED, LOCKED, CLEARED, SWEEP, GAME_OVER }
    data class Event(
        val type: EventType,
        val x: Int = 0,
        val y: Int = 0,
        val colors: IntArray = intArrayOf(),
        val cells: List<BoardCell> = emptyList(),
        val value: Int = 0,
        val combo: Int = 0,
        val points: Int = 0,
    )
    private data class SquareMark(val x: Int, val y: Int, val color: Int, val sweep: Int)

    companion object {
        const val COLUMNS = 16
        const val ROWS = 10
        const val EMPTY = -1
        const val CYAN = 0
        const val PINK = 1
        const val START_BPM = 108
        private const val MIN_BPM = 105
        private const val MAX_BPM = 140
        private const val BPM_RISE_PER_LEVEL = 2
        private const val BPM_VARIATION = 3
        private const val BEATS_PER_SWEEP = 8
        private const val START_GRAVITY_INTERVAL_MS = 760f
        private const val MIN_GRAVITY_INTERVAL_MS = 420f
        private const val GRAVITY_INTERVAL_STEP_MS = 28f
        private const val GRAVITY_VARIATION_MS = 30
        private const val START_LEVEL_CLEAR_GOAL = 4
        private const val MAX_LEVEL_CLEAR_GOAL = 8
    }

    private val random = Random()
    private val board = Array(ROWS) { IntArray(COLUMNS) { EMPTY } }
    private val marks = mutableListOf<SquareMark>()
    private var currentColors = randomColors()
    private var nextColors = randomColors()
    private var currentPiece: Piece? = null
    private var gravityElapsed = 0f
    private var sweepElapsed = 0f
    private var activeGravityIntervalMillis = START_GRAVITY_INTERVAL_MS
    private var lastFrameMillis = 0L
    private var squaresClearedThisSweep = 0

    var mode = Mode.INTRO
        private set
    var score = 0
        private set
    var best = initialBest
        private set
    var level = 1
        private set
    var bpm = START_BPM
        private set
    var completedSweeps = 0
        private set
    var squaresCleared = 0
        private set
    var squaresClearedInLevel = 0
        private set
    var comboStreak = 0
        private set
    val squaresRequiredForNextLevel: Int
        get() = (START_LEVEL_CLEAR_GOAL + (level - 1) / 3).coerceAtMost(MAX_LEVEL_CLEAR_GOAL)
    val piece: Piece? get() = currentPiece
    val previewColors: IntArray get() = nextColors
    val sweepProgress: Float
        get() = COLUMNS * (sweepElapsed / sweepDurationMillis()).coerceIn(0f, 1f)

    fun cellAt(x: Int, y: Int): Int = if (x in 0 until COLUMNS && y in 0 until ROWS) board[y][x] else EMPTY

    fun isMarked(x: Int, y: Int): Boolean = marks.any { x in it.x..it.x + 1 && y in it.y..it.y + 1 }

    fun markedSquares(): List<MarkedSquare> = marks.map { MarkedSquare(it.x, it.y, it.color) }

    fun projectedLandingY(): Int {
        val falling = currentPiece ?: return 0
        var landingY = falling.y
        while (canPlace(falling.x, landingY + 1, falling.colors)) landingY++
        return landingY
    }

    fun start(nowMillis: Long) {
        for (row in board) row.fill(EMPTY)
        marks.clear()
        score = 0
        level = 1
        bpm = START_BPM
        completedSweeps = 0
        squaresCleared = 0
        squaresClearedInLevel = 0
        squaresClearedThisSweep = 0
        comboStreak = 0
        sweepElapsed = 0f
        gravityElapsed = 0f
        activeGravityIntervalMillis = START_GRAVITY_INTERVAL_MS
        chooseLevelPace()
        currentColors = randomColors()
        nextColors = randomColors()
        lastFrameMillis = nowMillis
        mode = Mode.PLAYING
        spawnPiece()
        onEvent(Event(EventType.STARTED))
    }

    fun pause() {
        if (mode == Mode.PLAYING) {
            mode = Mode.PAUSED
            onEvent(Event(EventType.PAUSED))
        }
    }

    fun resume(nowMillis: Long) {
        if (mode == Mode.PAUSED) {
            mode = Mode.PLAYING
            lastFrameMillis = nowMillis
            onEvent(Event(EventType.RESUMED))
        }
    }

    fun advance(nowMillis: Long) {
        if (mode != Mode.PLAYING) {
            lastFrameMillis = nowMillis
            return
        }

        val delta = (nowMillis - lastFrameMillis).coerceIn(0L, 100L).toFloat()
        lastFrameMillis = nowMillis
        sweepElapsed += delta
        gravityElapsed += delta

        var duration = sweepDurationMillis()
        while (sweepElapsed >= duration && mode == Mode.PLAYING) {
            sweepElapsed -= duration
            resolveReadySquares(COLUMNS.toFloat())
            finishSweep()
            completedSweeps += 1
            duration = sweepDurationMillis()
        }
        resolveReadySquares(sweepProgress)

        val interval = gravityIntervalMillis()
        while (gravityElapsed >= interval && mode == Mode.PLAYING) {
            gravityElapsed -= interval
            moveDown()
        }
    }

    fun moveHorizontal(direction: Int) {
        val falling = currentPiece ?: return
        val step = direction.coerceIn(-1, 1)
        val targetX = falling.x + step
        if (canPlace(targetX, falling.y, falling.colors)) {
            currentPiece = falling.copy(x = targetX)
            onEvent(Event(EventType.MOVED, x = targetX, y = falling.y, value = step))
        }
    }

    fun rotateClockwise() {
        val falling = currentPiece ?: return
        val colors = falling.colors
        currentPiece = falling.copy(colors = intArrayOf(colors[2], colors[0], colors[3], colors[1]))
        onEvent(Event(EventType.ROTATED, x = falling.x, y = falling.y, value = 1))
    }

    fun rotateCounterClockwise() {
        val falling = currentPiece ?: return
        val colors = falling.colors
        currentPiece = falling.copy(colors = intArrayOf(colors[1], colors[3], colors[0], colors[2]))
        onEvent(Event(EventType.ROTATED, x = falling.x, y = falling.y, value = -1))
    }

    fun swapColors() {
        val falling = currentPiece ?: return
        currentPiece = falling.copy(colors = IntArray(4) { 1 - falling.colors[it] })
        onEvent(Event(EventType.SWAPPED, x = falling.x, y = falling.y))
    }

    fun hardDrop() {
        val falling = currentPiece ?: return
        var y = falling.y
        while (canPlace(falling.x, y + 1, falling.colors)) y++
        val didDrop = y > falling.y
        if (didDrop) {
            addScore((y - falling.y) * 2)
            onEvent(Event(EventType.HARD_DROPPED, x = falling.x, y = y, colors = falling.colors.copyOf(), value = y - falling.y))
        }
        currentPiece = falling.copy(y = y)
        lockPiece(hardDrop = didDrop)
    }

    private fun gravityIntervalMillis(): Float = activeGravityIntervalMillis

    private fun chooseLevelPace() {
        val sweepFraction = (sweepElapsed / sweepDurationMillis()).coerceIn(0f, 1f)
        val gravityFraction = (gravityElapsed / activeGravityIntervalMillis).coerceIn(0f, 1f)

        val baseBpm = (START_BPM + (level - 1) * BPM_RISE_PER_LEVEL).coerceAtMost(MAX_BPM)
        bpm = (baseBpm + random.nextInt(BPM_VARIATION * 2 + 1) - BPM_VARIATION)
            .coerceIn(MIN_BPM, MAX_BPM)

        val baseGravityInterval = max(
            MIN_GRAVITY_INTERVAL_MS,
            START_GRAVITY_INTERVAL_MS - (level - 1) * GRAVITY_INTERVAL_STEP_MS,
        )
        activeGravityIntervalMillis = (baseGravityInterval + random.nextInt(GRAVITY_VARIATION_MS * 2 + 1) - GRAVITY_VARIATION_MS)
            .coerceAtLeast(MIN_GRAVITY_INTERVAL_MS)

        sweepElapsed = sweepFraction * sweepDurationMillis()
        gravityElapsed = gravityFraction * activeGravityIntervalMillis
    }

    private fun sweepDurationMillis(): Float = BEATS_PER_SWEEP * 60_000f / bpm

    private fun finishSweep() {
        if (squaresClearedThisSweep >= 4) {
            comboStreak += 1
            addScore(250 + (comboStreak - 1) * 60)
        } else {
            comboStreak = 0
        }
        onEvent(Event(EventType.SWEEP, value = squaresClearedThisSweep, combo = comboStreak))
        squaresClearedThisSweep = 0
    }

    private fun moveDown() {
        val falling = currentPiece ?: return
        if (canPlace(falling.x, falling.y + 1, falling.colors)) {
            currentPiece = falling.copy(y = falling.y + 1)
        } else {
            lockPiece()
        }
    }

    private fun spawnPiece() {
        currentColors = nextColors
        nextColors = randomColors()
        val candidate = Piece(COLUMNS / 2 - 1, 0, currentColors.copyOf())
        if (canPlace(candidate.x, candidate.y, candidate.colors)) {
            currentPiece = candidate
        } else {
            currentPiece = null
            enterGameOver()
        }
    }

    private fun lockPiece(hardDrop: Boolean = false) {
        val falling = currentPiece ?: return
        for (dy in 0..1) {
            for (dx in 0..1) {
                val y = falling.y + dy
                val x = falling.x + dx
                if (y < 0) {
                    currentPiece = null
                    enterGameOver()
                    return
                }
                board[y][x] = falling.colors[dy * 2 + dx]
            }
        }
        currentPiece = null
        settleColumns()
        refreshMarks(sweepProgress)
        onEvent(Event(EventType.LOCKED, x = falling.x, y = falling.y, colors = falling.colors.copyOf(), value = if (hardDrop) 1 else 0))
        spawnPiece()
    }

    private fun canPlace(x: Int, y: Int, colors: IntArray): Boolean {
        for (dy in 0..1) {
            for (dx in 0..1) {
                val bx = x + dx
                val by = y + dy
                if (bx !in 0 until COLUMNS) return false
                if (by >= ROWS) return false
                if (by >= 0 && board[by][bx] != EMPTY) return false
            }
        }
        return true
    }

    private fun randomColors(): IntArray = IntArray(4) { random.nextInt(2) }

    private fun settleColumns() {
        for (x in 0 until COLUMNS) {
            var writeY = ROWS - 1
            for (readY in ROWS - 1 downTo 0) {
                val color = board[readY][x]
                if (color != EMPTY) board[writeY--][x] = color
            }
            while (writeY >= 0) board[writeY--][x] = EMPTY
        }
    }

    private fun refreshMarks(progress: Float) {
        val old = marks.associateBy { markKey(it.x, it.y, it.color) }
        val found = mutableListOf<SquareMark>()
        for (y in 0 until ROWS - 1) {
            for (x in 0 until COLUMNS - 1) {
                val color = board[y][x]
                if (color != EMPTY && board[y][x + 1] == color &&
                    board[y + 1][x] == color && board[y + 1][x + 1] == color
                ) {
                    val prior = old[markKey(x, y, color)]
                    val eligibleSweep = prior?.sweep ?: if (x + 2f <= progress) completedSweeps + 1 else completedSweeps
                    found += SquareMark(x, y, color, eligibleSweep)
                }
            }
        }
        marks.clear()
        marks.addAll(found)
    }

    private fun resolveReadySquares(progress: Float) {
        var guard = 0
        while (guard++ < ROWS * COLUMNS) {
            refreshMarks(progress)
            val ready = connectedGroups().firstOrNull { group ->
                group.all { it.sweep <= completedSweeps } &&
                    progress >= (group.maxOfOrNull { it.x + 2 } ?: COLUMNS).toFloat()
            } ?: return

            val removed = HashSet<Int>()
            for (mark in ready) {
                for (dy in 0..1) for (dx in 0..1) removed += (mark.y + dy) * COLUMNS + mark.x + dx
            }
            val clearedCells = removed.map { index ->
                val y = index / COLUMNS
                val x = index % COLUMNS
                BoardCell(x, y, board[y][x])
            }
            for (index in removed) board[index / COLUMNS][index % COLUMNS] = EMPTY
            marks.removeAll(ready.toSet())
            settleColumns()

            val squareCount = ready.size
            squaresCleared += squareCount
            squaresClearedThisSweep += squareCount
            squaresClearedInLevel += squareCount
            while (squaresClearedInLevel >= squaresRequiredForNextLevel) {
                squaresClearedInLevel -= squaresRequiredForNextLevel
                level += 1
                chooseLevelPace()
            }
            val points = squareCount * 100 + removed.size * 20
            addScore(points)
            onEvent(Event(EventType.CLEARED, cells = clearedCells, value = squareCount, points = points))
        }
    }

    private fun addScore(points: Int) {
        score += points
        if (score > best) {
            best = score
            onBestChanged(best)
        }
    }

    private fun enterGameOver() {
        if (mode != Mode.GAME_OVER) {
            mode = Mode.GAME_OVER
            onEvent(Event(EventType.GAME_OVER))
        }
    }

    private fun connectedGroups(): List<List<SquareMark>> {
        if (marks.isEmpty()) return emptyList()
        val visited = BooleanArray(marks.size)
        val groups = mutableListOf<List<SquareMark>>()
        for (start in marks.indices) {
            if (visited[start]) continue
            val queue = ArrayDeque<Int>()
            val group = mutableListOf<SquareMark>()
            queue.addLast(start)
            visited[start] = true
            while (queue.isNotEmpty()) {
                val current = queue.removeFirst()
                val a = marks[current]
                group += a
                for (other in marks.indices) {
                    if (!visited[other] && squaresTouch(a, marks[other])) {
                        visited[other] = true
                        queue.addLast(other)
                    }
                }
            }
            groups += group
        }
        return groups
    }

    private fun squaresTouch(a: SquareMark, b: SquareMark): Boolean {
        val dx = abs(a.x - b.x)
        val dy = abs(a.y - b.y)
        return a.color == b.color && max(0, dx - 1) + max(0, dy - 1) <= 1
    }

    private fun markKey(x: Int, y: Int, color: Int): Int = (y * COLUMNS + x) * 2 + color
}
