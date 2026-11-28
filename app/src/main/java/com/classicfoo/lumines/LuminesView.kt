package com.classicfoo.lumines

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

internal class LuminesView(context: Context) : View(context) {
    private enum class GestureAxis { UNDECIDED, HORIZONTAL, VERTICAL }
    private enum class GameAction {
        MOVE_LEFT, MOVE_RIGHT, ROTATE_LEFT, ROTATE_RIGHT, HARD_DROP, SWAP_COLORS, PAUSE, RESUME, START
    }

    companion object {
        private const val BACKGROUND = 0xFF080B17.toInt()
        private const val PANEL = 0xFF121A2D.toInt()
        private const val PANEL_LIGHT = 0xFF1A2540.toInt()
        private const val BOARD = 0xFF090F1E.toInt()
        private const val EMPTY_CELL = 0xFF141E33.toInt()
        private const val CYAN = 0xFF55E8FF.toInt()
        private const val PINK = 0xFFFF67BF.toInt()
        private const val WHITE = 0xFFF4F7FF.toInt()
        private const val MUTED = 0xFFA3AEC7.toInt()
        private const val GOLD = 0xFFFFD66E.toInt()
    }

    private val preferences = context.getSharedPreferences("lumines", Context.MODE_PRIVATE)
    private var sfxEnabled = preferences.getBoolean("sfx_enabled", true)
    private var sfxVolume = preferences.getFloat("sfx_volume", 0.72f).coerceIn(0f, 1f)
    private var reduceMotion = preferences.getBoolean("reduce_motion", false)
    private val audio = GameAudio(context, sfxEnabled, sfxVolume)
    private val engine = GameEngine(
        preferences.getInt("best", 0),
        { newBest -> preferences.edit().putInt("best", newBest).apply() },
        ::onGameEvent,
    )

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val rect = RectF()
    private val markPath = Path()
    private val particles = ArrayList<Particle>(80)
    private val random = Random(9421)

    private data class Particle(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        val color: Int,
        val size: Float,
        var age: Float,
        val lifetime: Float,
        val diamond: Boolean,
    )

    private var cellSize = 1f
    private var boardLeft = 0f
    private var boardTop = 0f
    private var boardRight = 0f
    private var boardBottom = 0f

    private val headerSettingsHit = RectF()
    private val headerPauseHit = RectF()
    private val startHit = RectF()
    private val resumeHit = RectF()
    private val pauseSettingsHit = RectF()
    private val restartHit = RectF()
    private val settingsDoneHit = RectF()
    private val sfxToggleHit = RectF()
    private val motionToggleHit = RectF()
    private val volumeHit = RectF()
    private val volumeTrack = RectF()

    private var settingsOpen = false
    private var resumeAfterSettings = false
    private var pointerDown = false
    private var multiTouch = false
    private var activeGesture = false
    private var pauseGesture = false
    private var sliderDragging = false
    private var lifecyclePausedGame = false
    private var gestureAxis = GestureAxis.UNDECIDED
    private var downX = 0f
    private var downY = 0f
    private var gestureOriginX = 0f
    private var gesturePieceColors: IntArray? = null
    private var downAtMillis = 0L
    private var multiDownAtMillis = 0L
    private var maxTravel = 0f
    private var axisLockDistance = 0f
    private var horizontalStepDistance = 0f
    private var rotateSwipeDistance = 0f
    private var dropSwipeDistance = 0f
    private var verticalActionTaken = false
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    private var lastVisualFrameAt = 0L
    private var visualPieceColors: IntArray? = null
    private var visualPieceX = 0f
    private var visualPieceY = 0f
    private var clearFlashAt = 0L
    private var scorePopAt = 0L
    private var toastStartedAt = 0L
    private var comboToastUntil = 0L
    private var toastText = ""
    private var shake = 0f
    private var shakeClock = 0f

    init {
        isFocusable = true
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        calculateBoardGeometry()
        calculateHeaderHitTargets()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = SystemClock.uptimeMillis()
        engine.advance(now)
        updateFrameEffects(now)
        calculateBoardGeometry()
        calculateHeaderHitTargets()

        drawBackdrop(canvas, now)
        drawHeader(canvas, now)
        drawBoard(canvas, now)
        drawFooter(canvas)

        if (settingsOpen) {
            drawSettingsOverlay(canvas, now)
        } else {
            when (engine.mode) {
                GameEngine.Mode.INTRO -> drawIntroOverlay(canvas, now)
                GameEngine.Mode.PAUSED -> drawPauseOverlay(canvas, now)
                GameEngine.Mode.GAME_OVER -> drawGameOverOverlay(canvas, now)
                GameEngine.Mode.PLAYING -> Unit
            }
        }
        drawToast(canvas, now)
        postInvalidateDelayed(if (engine.mode == GameEngine.Mode.PLAYING) 16L else 32L)
    }

    private fun calculateBoardGeometry() {
        if (width <= 0 || height <= 0) return
        val usableCellWidth = width * 0.82f / GameEngine.COLUMNS
        val usableCellHeight = height * 0.77f / GameEngine.ROWS
        cellSize = min(usableCellWidth, usableCellHeight).coerceAtLeast(1f)
        val boardWidth = cellSize * GameEngine.COLUMNS
        val boardHeight = cellSize * GameEngine.ROWS
        boardLeft = (width - boardWidth) * 0.5f
        boardTop = (height - boardHeight) * 0.53f
        boardRight = boardLeft + boardWidth
        boardBottom = boardTop + boardHeight
    }

    private fun calculateHeaderHitTargets() {
        val h = height.toFloat()
        val size = max(h * 0.09f, 36f * resources.displayMetrics.density)
        val settingsX = width * 0.91f
        val pauseX = width * 0.972f
        val centerY = h * 0.066f
        headerSettingsHit.set(settingsX - size * 0.5f, centerY - size * 0.5f, settingsX + size * 0.5f, centerY + size * 0.5f)
        headerPauseHit.set(pauseX - size * 0.5f, centerY - size * 0.5f, pauseX + size * 0.5f, centerY + size * 0.5f)
    }

    private fun drawBackdrop(canvas: Canvas, now: Long) {
        canvas.drawColor(BACKGROUND)
        fill.color = 0xFF0C1324.toInt()
        rect.set(0f, 0f, width.toFloat(), height * 0.18f)
        canvas.drawRect(rect, fill)

        val drift = if (reduceMotion) 0f else sin(now * 0.00035).toFloat() * height * 0.012f
        fill.color = 0x153B68A0
        canvas.drawCircle(width * 0.16f + drift, height * 0.22f, height * 0.24f, fill)
        fill.color = 0x142A97A7
        canvas.drawCircle(width * 0.81f - drift, height * 0.73f, height * 0.28f, fill)

        val dotRadius = max(1f, height * 0.0017f)
        val stepX = max(44f, width * 0.052f)
        val stepY = max(36f, height * 0.105f)
        var row = 0
        var y = stepY * 0.52f
        while (y < height) {
            var x = stepX * 0.5f + if (row % 2 == 0) 0f else stepX * 0.5f
            while (x < width) {
                val twinkle = if (reduceMotion) 0.5f else 0.28f + 0.4f * (0.5f + 0.5f * sin(now * 0.0011 + x * 0.013 + y * 0.021).toFloat())
                fill.color = withAlpha(WHITE, twinkle * 0.12f)
                canvas.drawCircle(x, y, dotRadius * (0.8f + twinkle), fill)
                x += stepX
            }
            y += stepY
            row++
        }
        fill.color = 0x1822304A
        for (i in 0..4) {
            val lineX = width * (0.09f + i * 0.205f) + drift * (if (i % 2 == 0) 1f else -1f)
            canvas.drawRect(lineX, 0f, lineX + 1f, height.toFloat(), fill)
        }
    }

    private fun drawHeader(canvas: Canvas, now: Long) {
        val h = height.toFloat()
        val top = h * 0.067f
        val logoSize = h * 0.052f
        val logoLeft = width * 0.035f
        drawMark(canvas, logoLeft, top - logoSize * 0.56f, logoSize)
        drawText(canvas, "LUMINES", logoLeft + logoSize + h * 0.012f, top, h * 0.024f, WHITE, Paint.Align.LEFT, true)
        drawText(canvas, "SQUARE PUZZLE", logoLeft + logoSize + h * 0.012f, top + h * 0.018f, h * 0.0095f, MUTED, Paint.Align.LEFT, true)

        val scorePulse = if (scorePopAt == 0L) 1f else {
            val elapsed = now - scorePopAt
            if (elapsed > 420L) 1f else 1f + 0.12f * (1f - elapsed / 420f) * sin(elapsed * 0.036).toFloat().coerceAtLeast(0f)
        }
        drawLabelValue(canvas, "SCORE", engine.score.toString().padStart(6, '0'), width * 0.29f, top - h * 0.002f, Paint.Align.LEFT, scorePulse)
        drawLabelValue(canvas, "BEST", engine.best.toString().padStart(6, '0'), width * 0.445f, top - h * 0.002f, Paint.Align.LEFT)

        val nextCenterX = width * 0.765f
        drawText(canvas, "NEXT", nextCenterX, top - h * 0.012f, h * 0.011f, MUTED, Paint.Align.CENTER, true)
        val previewSize = h * 0.0205f
        val previewGap = previewSize * 0.13f
        val previewLeft = nextCenterX - previewSize - previewGap * 0.5f
        val previewTop = top - h * 0.004f
        drawSmallCell(canvas, previewLeft, previewTop, previewSize, engine.previewColors[0])
        drawSmallCell(canvas, previewLeft + previewSize + previewGap, previewTop, previewSize, engine.previewColors[1])
        drawSmallCell(canvas, previewLeft, previewTop + previewSize + previewGap, previewSize, engine.previewColors[2])
        drawSmallCell(canvas, previewLeft + previewSize + previewGap, previewTop + previewSize + previewGap, previewSize, engine.previewColors[3])

        drawSettingsIcon(canvas, headerSettingsHit.centerX(), headerSettingsHit.centerY(), h * 0.022f, now)
        drawPauseIcon(canvas, headerPauseHit.centerX(), headerPauseHit.centerY(), h * 0.023f)
    }

    private fun drawLabelValue(
        canvas: Canvas,
        label: String,
        value: String,
        x: Float,
        y: Float,
        align: Paint.Align,
        scale: Float = 1f,
    ) {
        drawText(canvas, label, x, y - height * 0.011f, height * 0.011f, MUTED, align, true)
        drawText(canvas, value, x, y + height * 0.017f, height * 0.021f * scale, WHITE, align, true)
    }

    private fun drawSettingsIcon(canvas: Canvas, cx: Float, cy: Float, radius: Float, now: Long) {
        val breathing = if (reduceMotion) 0f else 0.08f * (0.5f + 0.5f * sin(now * 0.003).toFloat())
        stroke.color = withAlpha(CYAN, 0.42f + breathing)
        stroke.strokeWidth = max(1.3f, height * 0.0018f)
        canvas.drawCircle(cx, cy, radius * 1.38f, stroke)
        stroke.color = WHITE
        stroke.strokeWidth = max(1.3f, height * 0.002f)
        canvas.drawCircle(cx, cy, radius * 0.55f, stroke)
        for (i in 0 until 8) {
            val angle = Math.PI * i / 4.0
            val inner = radius * 0.75f
            val outer = radius * 1.08f
            canvas.drawLine(
                cx + (kotlin.math.cos(angle) * inner).toFloat(),
                cy + (kotlin.math.sin(angle) * inner).toFloat(),
                cx + (kotlin.math.cos(angle) * outer).toFloat(),
                cy + (kotlin.math.sin(angle) * outer).toFloat(),
                stroke,
            )
        }
    }

    private fun drawPauseIcon(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        stroke.color = 0xFF52607C.toInt()
        stroke.strokeWidth = max(1.2f, height * 0.0016f)
        rect.set(cx - radius * 1.5f, cy - radius * 1.5f, cx + radius * 1.5f, cy + radius * 1.5f)
        canvas.drawRoundRect(rect, radius * 0.56f, radius * 0.56f, stroke)
        fill.color = WHITE
        val barWidth = radius * 0.3f
        canvas.drawRoundRect(cx - radius * 0.58f, cy - radius * 0.69f, cx - radius * 0.58f + barWidth, cy + radius * 0.69f, barWidth * 0.5f, barWidth * 0.5f, fill)
        canvas.drawRoundRect(cx + radius * 0.28f, cy - radius * 0.69f, cx + radius * 0.28f + barWidth, cy + radius * 0.69f, barWidth * 0.5f, barWidth * 0.5f, fill)
    }

    private fun drawBoard(canvas: Canvas, now: Long) {
        rect.set(boardLeft - cellSize * 0.14f, boardTop - cellSize * 0.14f, boardRight + cellSize * 0.14f, boardBottom + cellSize * 0.14f)
        fill.color = 0xFF030712.toInt()
        canvas.drawRoundRect(rect, cellSize * 0.22f, cellSize * 0.22f, fill)
        fill.color = BOARD
        rect.inset(cellSize * 0.015f, cellSize * 0.015f)
        canvas.drawRoundRect(rect, cellSize * 0.20f, cellSize * 0.20f, fill)
        stroke.color = 0xFF2A3856.toInt()
        stroke.strokeWidth = max(1.2f, cellSize * 0.018f)
        canvas.drawRoundRect(rect, cellSize * 0.20f, cellSize * 0.20f, stroke)

        val impact = if (reduceMotion) 0f else shake
        val joltX = if (impact == 0f) 0f else sin(shakeClock * 39.0).toFloat() * cellSize * 0.07f * impact
        val joltY = if (impact == 0f) 0f else sin(shakeClock * 31.0 + 1.7).toFloat() * cellSize * 0.045f * impact
        canvas.save()
        canvas.translate(joltX, joltY)
        val gap = cellSize * 0.045f
        for (y in 0 until GameEngine.ROWS) {
            for (x in 0 until GameEngine.COLUMNS) {
                val left = boardLeft + x * cellSize + gap
                val top = boardTop + y * cellSize + gap
                val color = engine.cellAt(x, y)
                drawCell(canvas, left, top, cellSize - gap * 2f, color)
            }
        }

        drawLandingGuide(canvas, gap)
        drawFallingPiece(canvas, now, gap)
        drawMarkedSquares(canvas, now)
        drawSweepBeam(canvas, now)
        drawClearFlash(canvas, now)
        drawParticles(canvas)
        drawSweepMeter(canvas)
        canvas.restore()
    }

    private fun drawCell(canvas: Canvas, left: Float, top: Float, size: Float, colorIndex: Int, opacity: Float = 1f) {
        val radius = size * 0.17f
        rect.set(left, top, left + size, top + size)
        if (colorIndex == GameEngine.EMPTY) {
            fill.color = withAlpha(EMPTY_CELL, opacity)
            canvas.drawRoundRect(rect, radius, radius, fill)
            fill.color = 0x1D7886A3
            rect.set(left + size * 0.12f, top + size * 0.1f, left + size * 0.88f, top + size * 0.9f)
            canvas.drawRoundRect(rect, radius * 0.8f, radius * 0.8f, fill)
            return
        }
        val color = if (colorIndex == GameEngine.CYAN) CYAN else PINK
        fill.color = withAlpha(color, opacity)
        rect.set(left, top, left + size, top + size)
        canvas.drawRoundRect(rect, radius, radius, fill)
        fill.color = withAlpha(WHITE, opacity * 0.22f)
        rect.set(left + size * 0.09f, top + size * 0.075f, left + size * 0.91f, top + size * 0.25f)
        canvas.drawRoundRect(rect, radius * 0.65f, radius * 0.65f, fill)
        fill.color = withAlpha(if (colorIndex == GameEngine.CYAN) 0xFF259CB4.toInt() else 0xFFB03C82.toInt(), opacity)
        rect.set(left + size * 0.1f, top + size * 0.88f, left + size * 0.9f, top + size * 0.94f)
        canvas.drawRoundRect(rect, size * 0.04f, size * 0.04f, fill)
    }

    private fun drawLandingGuide(canvas: Canvas, gap: Float) {
        val piece = engine.piece ?: return
        if (engine.mode != GameEngine.Mode.PLAYING) return
        val landingY = engine.projectedLandingY()
        if (landingY == piece.y) return
        for (dy in 0..1) {
            for (dx in 0..1) {
                val left = boardLeft + (piece.x + dx) * cellSize + gap
                val top = boardTop + (landingY + dy) * cellSize + gap
                val size = cellSize - gap * 2f
                fill.color = withAlpha(if (piece.colors[dy * 2 + dx] == GameEngine.CYAN) CYAN else PINK, 0.14f)
                rect.set(left, top, left + size, top + size)
                canvas.drawRoundRect(rect, size * 0.16f, size * 0.16f, fill)
                stroke.color = withAlpha(WHITE, 0.28f)
                stroke.strokeWidth = max(1f, cellSize * 0.018f)
                canvas.drawRoundRect(rect, size * 0.16f, size * 0.16f, stroke)
            }
        }
    }

    private fun drawFallingPiece(canvas: Canvas, now: Long, gap: Float) {
        val current = engine.piece ?: run {
            visualPieceColors = null
            return
        }
        if (visualPieceColors !== current.colors) {
            visualPieceColors = current.colors
            visualPieceX = current.x.toFloat()
            visualPieceY = current.y.toFloat()
        } else {
            val factor = if (lastVisualFrameAt == 0L) 1f else 1f - kotlin.math.exp(-16f / 54f)
            visualPieceX += (current.x - visualPieceX) * factor
            visualPieceY += (current.y - visualPieceY) * factor
            if (abs(visualPieceX - current.x) < 0.015f) visualPieceX = current.x.toFloat()
            if (abs(visualPieceY - current.y) < 0.015f) visualPieceY = current.y.toFloat()
        }
        lastVisualFrameAt = now
        val idlePulse = if (reduceMotion) 1f else 1f + 0.018f * sin(now * 0.006).toFloat()
        val gapInCell = cellSize * 0.045f
        for (dy in 0..1) {
            for (dx in 0..1) {
                val left = boardLeft + (visualPieceX + dx) * cellSize + gapInCell
                val top = boardTop + (visualPieceY + dy) * cellSize + gapInCell
                val size = (cellSize - gapInCell * 2f) * idlePulse
                val inset = (cellSize - gapInCell * 2f - size) * 0.5f
                drawCell(canvas, left + inset, top + inset, size, current.colors[dy * 2 + dx])
            }
        }
    }

    private fun drawMarkedSquares(canvas: Canvas, now: Long) {
        val marks = engine.markedSquares()
        if (marks.isEmpty()) return
        val gap = cellSize * 0.045f
        val pulse = if (reduceMotion) 0.86f else 0.68f + 0.32f * (0.5f + 0.5f * sin(now * 0.010).toFloat())
        for (mark in marks) {
            val left = boardLeft + mark.x * cellSize + gap * 0.8f
            val top = boardTop + mark.y * cellSize + gap * 0.8f
            val right = boardLeft + (mark.x + 2) * cellSize - gap * 0.8f
            val bottom = boardTop + (mark.y + 2) * cellSize - gap * 0.8f

            fill.color = withAlpha(GOLD, 0.11f * pulse)
            rect.set(left + cellSize * 0.05f, top + cellSize * 0.05f, right - cellSize * 0.05f, bottom - cellSize * 0.05f)
            canvas.drawRoundRect(rect, cellSize * 0.16f, cellSize * 0.16f, fill)

            stroke.color = withAlpha(GOLD, pulse)
            stroke.strokeWidth = max(2.6f, cellSize * 0.075f)
            rect.set(left, top, right, bottom)
            canvas.drawRoundRect(rect, cellSize * 0.13f, cellSize * 0.13f, stroke)

            stroke.color = withAlpha(WHITE, 0.72f * pulse)
            stroke.strokeWidth = max(1.3f, cellSize * 0.022f)
            rect.inset(cellSize * 0.065f, cellSize * 0.065f)
            canvas.drawRoundRect(rect, cellSize * 0.1f, cellSize * 0.1f, stroke)

            val cx = (left + right) * 0.5f
            val cy = (top + bottom) * 0.5f
            val ray = cellSize * 0.15f
            stroke.color = withAlpha(GOLD, 0.96f * pulse)
            stroke.strokeWidth = max(1.6f, cellSize * 0.03f)
            canvas.drawLine(cx - ray, cy, cx + ray, cy, stroke)
            canvas.drawLine(cx, cy - ray, cx, cy + ray, stroke)
            fill.color = withAlpha(WHITE, 0.96f * pulse)
            canvas.drawCircle(cx, cy, max(2f, cellSize * 0.045f), fill)
        }
    }

    private fun drawSweepBeam(canvas: Canvas, now: Long) {
        val progress = engine.sweepProgress.coerceIn(0f, GameEngine.COLUMNS.toFloat())
        val scanX = boardLeft + progress * cellSize
        val glow = if (reduceMotion) 0.45f else 0.36f + 0.18f * (0.5f + 0.5f * sin(now * 0.008).toFloat())
        fill.color = withAlpha(CYAN, 0.08f + glow * 0.18f)
        canvas.drawRect(scanX - cellSize * 0.24f, boardTop, scanX + cellSize * 0.24f, boardBottom, fill)
        fill.color = withAlpha(CYAN, 0.24f + glow * 0.28f)
        canvas.drawRect(scanX - cellSize * 0.09f, boardTop, scanX + cellSize * 0.09f, boardBottom, fill)
        fill.color = WHITE
        canvas.drawRect(scanX - max(1.8f, cellSize * 0.022f), boardTop, scanX + max(1.8f, cellSize * 0.022f), boardBottom, fill)
        fill.color = withAlpha(CYAN, 0.75f)
        canvas.drawCircle(scanX, boardTop, cellSize * 0.12f, fill)
        canvas.drawCircle(scanX, boardBottom, cellSize * 0.12f, fill)
    }

    private fun drawClearFlash(canvas: Canvas, now: Long) {
        if (clearFlashAt == 0L || reduceMotion) return
        val elapsed = now - clearFlashAt
        if (elapsed !in 0L..240L) return
        val opacity = (1f - elapsed / 240f) * 0.17f
        fill.color = withAlpha(WHITE, opacity)
        canvas.drawRect(boardLeft, boardTop, boardRight, boardBottom, fill)
    }

    private fun drawSweepMeter(canvas: Canvas) {
        val progress = engine.sweepProgress.coerceIn(0f, GameEngine.COLUMNS.toFloat())
        val meterY = boardBottom + cellSize * 0.19f
        val meterHeight = max(3f, cellSize * 0.045f)
        fill.color = 0xFF1C2841.toInt()
        rect.set(boardLeft, meterY, boardRight, meterY + meterHeight)
        canvas.drawRoundRect(rect, meterHeight, meterHeight, fill)
        fill.color = PINK
        rect.set(boardLeft, meterY, boardLeft + cellSize * progress, meterY + meterHeight)
        canvas.drawRoundRect(rect, meterHeight, meterHeight, fill)
        fill.color = withAlpha(WHITE, 0.72f)
        canvas.drawCircle(boardLeft + cellSize * progress, meterY + meterHeight * 0.5f, meterHeight * 1.4f, fill)
        stroke.color = 0x334B658A
        stroke.strokeWidth = max(1f, height * 0.001f)
        for (index in 1 until GameEngine.COLUMNS) {
            val x = boardLeft + cellSize * index
            canvas.drawLine(x, meterY - meterHeight * 0.4f, x, meterY + meterHeight * 1.4f, stroke)
        }
    }

    private fun drawCellParticles(canvas: Canvas, particle: Particle, alpha: Float) {
        fill.color = withAlpha(particle.color, alpha)
        val size = particle.size * (0.72f + 0.4f * (1f - particle.age / particle.lifetime))
        if (particle.diamond) {
            markPath.reset()
            markPath.moveTo(particle.x, particle.y - size)
            markPath.lineTo(particle.x + size * 0.7f, particle.y)
            markPath.lineTo(particle.x, particle.y + size)
            markPath.lineTo(particle.x - size * 0.7f, particle.y)
            markPath.close()
            canvas.drawPath(markPath, fill)
        } else {
            canvas.drawCircle(particle.x, particle.y, size * 0.55f, fill)
        }
    }

    private fun drawParticles(canvas: Canvas) {
        if (particles.isEmpty()) return
        for (particle in particles) {
            val alpha = (1f - particle.age / particle.lifetime).coerceIn(0f, 1f)
            drawCellParticles(canvas, particle, alpha)
        }
    }

    private fun drawFooter(canvas: Canvas) {
        val statusY = height * 0.946f
        val combo = if (engine.comboStreak > 0) "    •    COMBO ×" + engine.comboStreak else ""
        val status = "LEVEL " + engine.level + "    •    SWEEP " + (engine.completedSweeps + 1) + "    •    " + engine.bpm + " BPM" + combo
        drawText(canvas, status, width * 0.5f, statusY, height * 0.014f, MUTED, Paint.Align.CENTER, true)
        val help = "DRAG  ← →  MOVE     TAP LEFT / RIGHT  TURN     SWIPE  ↓  HARD DROP     TWO FINGERS  SWAP"
        drawText(canvas, help, width * 0.5f, height * 0.978f, height * 0.0145f, WHITE, Paint.Align.CENTER, true)
    }

    private fun drawSmallCell(canvas: Canvas, left: Float, top: Float, size: Float, color: Int) {
        fill.color = if (color == GameEngine.CYAN) CYAN else PINK
        rect.set(left, top, left + size, top + size)
        canvas.drawRoundRect(rect, size * 0.16f, size * 0.16f, fill)
        fill.color = 0x44FFFFFF
        rect.set(left + size * 0.12f, top + size * 0.1f, left + size * 0.88f, top + size * 0.28f)
        canvas.drawRoundRect(rect, size * 0.1f, size * 0.1f, fill)
    }

    private fun drawMark(canvas: Canvas, left: Float, top: Float, size: Float) {
        val gap = size * 0.055f
        val tile = (size - gap) * 0.5f
        val colors = intArrayOf(CYAN, PINK, PINK, CYAN)
        for (index in colors.indices) {
            val x = left + (index % 2) * (tile + gap)
            val y = top + (index / 2) * (tile + gap)
            fill.color = colors[index]
            rect.set(x, y, x + tile, y + tile)
            canvas.drawRoundRect(rect, size * 0.045f, size * 0.045f, fill)
            fill.color = 0x40FFFFFF
            rect.set(x + tile * 0.11f, y + tile * 0.09f, x + tile * 0.89f, y + tile * 0.28f)
            canvas.drawRoundRect(rect, size * 0.03f, size * 0.03f, fill)
        }
    }

    private fun drawIntroOverlay(canvas: Canvas, now: Long) {
        drawOverlayScrim(canvas)
        val card = centerCard(width * 0.56f, height * 0.80f)
        drawPanel(canvas, card, now)
        val logoSize = height * 0.10f
        drawMark(canvas, width * 0.5f - logoSize * 0.5f, card.top + card.height() * 0.105f, logoSize)
        drawText(canvas, "LUMINES", width * 0.5f, card.top + card.height() * 0.40f, height * 0.054f, WHITE, Paint.Align.CENTER, true)
        drawText(canvas, "DROP  ·  MATCH  ·  CLEAR", width * 0.5f, card.top + card.height() * 0.49f, height * 0.019f, CYAN, Paint.Align.CENTER, true)
        drawText(canvas, "Make same-colour squares. Let the beam sweep them away.", width * 0.5f, card.top + card.height() * 0.60f, height * 0.015f, MUTED, Paint.Align.CENTER, false)
        drawText(canvas, "DRAG  ← →  MOVE     ·     SWIPE  ↑  TURN", width * 0.5f, card.top + card.height() * 0.68f, height * 0.015f, WHITE, Paint.Align.CENTER, true)
        drawText(canvas, "SWIPE  ↓  HARD DROP     ·     TWO FINGERS  SWAP", width * 0.5f, card.top + card.height() * 0.75f, height * 0.014f, MUTED, Paint.Align.CENTER, true)
        drawButton(canvas, startHit, width * 0.5f, card.top + card.height() * 0.875f, card.width() * 0.50f, height * 0.092f, "START RUN", CYAN, true, now)
    }

    private fun drawPauseOverlay(canvas: Canvas, now: Long) {
        drawOverlayScrim(canvas)
        val card = centerCard(width * 0.48f, height * 0.74f)
        drawPanel(canvas, card, now)
        val logoSize = height * 0.078f
        drawMark(canvas, width * 0.5f - logoSize * 0.5f, card.top + card.height() * 0.11f, logoSize)
        drawText(canvas, "PAUSED", width * 0.5f, card.top + card.height() * 0.38f, height * 0.046f, WHITE, Paint.Align.CENTER, true)
        drawText(canvas, "SCORE  " + engine.score.toString().padStart(6, '0') + "    ·    BEST  " + engine.best.toString().padStart(6, '0'), width * 0.5f, card.top + card.height() * 0.48f, height * 0.016f, MUTED, Paint.Align.CENTER, true)
        drawButton(canvas, resumeHit, width * 0.5f, card.top + card.height() * 0.62f, card.width() * 0.70f, height * 0.095f, "RESUME", CYAN, true, now)
        drawButton(canvas, pauseSettingsHit, width * 0.385f, card.top + card.height() * 0.80f, card.width() * 0.38f, height * 0.082f, "SETTINGS", PINK, false, now)
        drawButton(canvas, restartHit, width * 0.615f, card.top + card.height() * 0.80f, card.width() * 0.38f, height * 0.082f, "RESTART", GOLD, false, now)
    }

    private fun drawGameOverOverlay(canvas: Canvas, now: Long) {
        drawOverlayScrim(canvas)
        val card = centerCard(width * 0.50f, height * 0.70f)
        drawPanel(canvas, card, now)
        val logoSize = height * 0.075f
        drawMark(canvas, width * 0.5f - logoSize * 0.5f, card.top + card.height() * 0.10f, logoSize)
        drawText(canvas, "GAME OVER", width * 0.5f, card.top + card.height() * 0.39f, height * 0.044f, WHITE, Paint.Align.CENTER, true)
        drawText(canvas, "SCORE  " + engine.score.toString().padStart(6, '0'), width * 0.5f, card.top + card.height() * 0.51f, height * 0.021f, CYAN, Paint.Align.CENTER, true)
        drawText(canvas, "BEST  " + engine.best.toString().padStart(6, '0') + "    ·    " + engine.squaresCleared + " SQUARES CLEARED", width * 0.5f, card.top + card.height() * 0.60f, height * 0.015f, MUTED, Paint.Align.CENTER, true)
        drawButton(canvas, startHit, width * 0.5f, card.top + card.height() * 0.79f, card.width() * 0.55f, height * 0.095f, "PLAY AGAIN", CYAN, true, now)
    }

    private fun drawSettingsOverlay(canvas: Canvas, now: Long) {
        drawOverlayScrim(canvas)
        val card = centerCard(width * 0.57f, height * 0.80f)
        drawPanel(canvas, card, now)
        drawText(canvas, "SETTINGS", width * 0.5f, card.top + card.height() * 0.17f, height * 0.043f, WHITE, Paint.Align.CENTER, true)
        drawText(canvas, "MAKE THE GAME FEEL RIGHT", width * 0.5f, card.top + card.height() * 0.24f, height * 0.014f, MUTED, Paint.Align.CENTER, true)

        val labelX = card.left + card.width() * 0.13f
        val toggleCenterX = card.left + card.width() * 0.83f
        val effectsY = card.top + card.height() * 0.38f
        drawText(canvas, "SOUND EFFECTS", labelX, effectsY + height * 0.006f, height * 0.019f, WHITE, Paint.Align.LEFT, true)
        drawToggle(canvas, sfxToggleHit, toggleCenterX, effectsY, sfxEnabled, CYAN)
        sfxToggleHit.set(card.left + card.width() * 0.10f, effectsY - height * 0.05f, card.right - card.width() * 0.10f, effectsY + height * 0.05f)
        drawText(canvas, if (sfxEnabled) "ON" else "OFF", card.left + card.width() * 0.70f, effectsY + height * 0.006f, height * 0.012f, if (sfxEnabled) CYAN else MUTED, Paint.Align.RIGHT, true)

        val volumeLabelY = card.top + card.height() * 0.51f
        drawText(canvas, "EFFECTS VOLUME", labelX, volumeLabelY, height * 0.016f, WHITE, Paint.Align.LEFT, true)
        drawText(canvas, (sfxVolume * 100f).toInt().toString() + "%", card.right - card.width() * 0.13f, volumeLabelY, height * 0.016f, CYAN, Paint.Align.RIGHT, true)
        val sliderLeft = card.left + card.width() * 0.13f
        val sliderRight = card.right - card.width() * 0.13f
        val sliderY = card.top + card.height() * 0.59f
        volumeHit.set(sliderLeft, sliderY - height * 0.045f, sliderRight, sliderY + height * 0.045f)
        volumeTrack.set(sliderLeft, sliderY - height * 0.006f, sliderRight, sliderY + height * 0.006f)
        fill.color = 0xFF293550.toInt()
        canvas.drawRoundRect(volumeTrack, height * 0.01f, height * 0.01f, fill)
        fill.color = CYAN
        rect.set(volumeTrack.left, volumeTrack.top, volumeTrack.left + volumeTrack.width() * sfxVolume, volumeTrack.bottom)
        canvas.drawRoundRect(rect, height * 0.01f, height * 0.01f, fill)
        fill.color = WHITE
        canvas.drawCircle(sliderLeft + volumeTrack.width() * sfxVolume, sliderY, height * 0.022f, fill)
        fill.color = CYAN
        canvas.drawCircle(sliderLeft + volumeTrack.width() * sfxVolume, sliderY, height * 0.011f, fill)

        val motionY = card.top + card.height() * 0.71f
        drawText(canvas, "REDUCE MOTION", labelX, motionY + height * 0.006f, height * 0.019f, WHITE, Paint.Align.LEFT, true)
        drawText(canvas, "CALMER VISUAL EFFECTS", labelX, motionY + height * 0.03f, height * 0.011f, MUTED, Paint.Align.LEFT, false)
        drawToggle(canvas, motionToggleHit, toggleCenterX, motionY, reduceMotion, PINK)
        motionToggleHit.set(card.left + card.width() * 0.10f, motionY - height * 0.05f, card.right - card.width() * 0.10f, motionY + height * 0.05f)
        drawButton(canvas, settingsDoneHit, width * 0.5f, card.top + card.height() * 0.87f, card.width() * 0.43f, height * 0.09f, "DONE", CYAN, true, now)
    }

    private fun drawOverlayScrim(canvas: Canvas) {
        fill.color = 0xD8080B17.toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
    }

    private fun centerCard(cardWidth: Float, cardHeight: Float): RectF =
        RectF((width - cardWidth) * 0.5f, (height - cardHeight) * 0.5f, (width + cardWidth) * 0.5f, (height + cardHeight) * 0.5f)

    private fun drawPanel(canvas: Canvas, panel: RectF, now: Long) {
        val breathe = if (reduceMotion) 0f else 0.035f * (0.5f + 0.5f * sin(now * 0.002).toFloat())
        fill.color = 0xFF050916.toInt()
        rect.set(panel.left + height * 0.008f, panel.top + height * 0.012f, panel.right + height * 0.008f, panel.bottom + height * 0.012f)
        canvas.drawRoundRect(rect, height * 0.035f, height * 0.035f, fill)
        fill.color = PANEL
        canvas.drawRoundRect(panel, height * 0.035f, height * 0.035f, fill)
        stroke.color = withAlpha(CYAN, 0.42f + breathe)
        stroke.strokeWidth = max(1.5f, height * 0.002f)
        canvas.drawRoundRect(panel, height * 0.035f, height * 0.035f, stroke)
        fill.color = withAlpha(WHITE, 0.045f)
        rect.set(panel.left + height * 0.012f, panel.top + height * 0.012f, panel.right - height * 0.012f, panel.top + height * 0.024f)
        canvas.drawRoundRect(rect, height * 0.006f, height * 0.006f, fill)
    }

    private fun drawButton(
        canvas: Canvas,
        hit: RectF,
        cx: Float,
        cy: Float,
        buttonWidth: Float,
        buttonHeight: Float,
        label: String,
        accent: Int,
        primary: Boolean,
        now: Long,
    ) {
        hit.set(cx - buttonWidth * 0.5f, cy - buttonHeight * 0.5f, cx + buttonWidth * 0.5f, cy + buttonHeight * 0.5f)
        val pulse = if (reduceMotion) 0f else (0.5f + 0.5f * sin(now * 0.003).toFloat())
        val scale = 1f + pulse * 0.008f
        canvas.save()
        canvas.scale(scale, scale, cx, cy)
        rect.set(hit.left - height * 0.006f, hit.top - height * 0.006f, hit.right + height * 0.006f, hit.bottom + height * 0.006f)
        fill.color = withAlpha(accent, if (primary) 0.15f + pulse * 0.07f else 0.06f + pulse * 0.05f)
        canvas.drawRoundRect(rect, buttonHeight * 0.34f, buttonHeight * 0.34f, fill)
        rect.set(hit)
        fill.color = if (primary) accent else PANEL_LIGHT
        canvas.drawRoundRect(rect, buttonHeight * 0.31f, buttonHeight * 0.31f, fill)
        stroke.color = if (primary) withAlpha(WHITE, 0.48f) else withAlpha(accent, 0.86f)
        stroke.strokeWidth = max(1.5f, height * 0.002f)
        canvas.drawRoundRect(rect, buttonHeight * 0.31f, buttonHeight * 0.31f, stroke)
        drawText(canvas, label, cx, cy + height * 0.006f, height * 0.019f, if (primary) 0xFF07111E.toInt() else WHITE, Paint.Align.CENTER, true)
        canvas.restore()
    }

    private fun drawToggle(canvas: Canvas, hit: RectF, cx: Float, cy: Float, on: Boolean, accent: Int) {
        val width = height * 0.092f
        val heightOf = height * 0.049f
        hit.set(cx - width * 0.5f, cy - heightOf * 0.5f, cx + width * 0.5f, cy + heightOf * 0.5f)
        rect.set(hit)
        fill.color = if (on) withAlpha(accent, 0.72f) else 0xFF35415A.toInt()
        canvas.drawRoundRect(rect, heightOf * 0.5f, heightOf * 0.5f, fill)
        fill.color = WHITE
        val knobX = if (on) hit.right - heightOf * 0.5f else hit.left + heightOf * 0.5f
        canvas.drawCircle(knobX, cy, heightOf * 0.36f, fill)
    }

    private fun drawToast(canvas: Canvas, now: Long) {
        if (settingsOpen || toastText.isEmpty() || now >= comboToastUntil) return
        val remain = (comboToastUntil - now).coerceAtLeast(0L)
        val alpha = min(1f, remain / 220f)
        val age = (now - toastStartedAt).coerceAtLeast(0L)
        val rise = if (reduceMotion) 0f else (1f - kotlin.math.exp(-age / 110f)) * height * 0.014f
        val pop = if (reduceMotion) 1f else 1f + 0.10f * kotlin.math.exp(-age / 125f)
        val y = boardTop - height * 0.005f - rise
        drawText(canvas, toastText, width * 0.5f, y, height * 0.022f * pop, withAlpha(GOLD, alpha), Paint.Align.CENTER, true)
    }

    private fun drawText(
        canvas: Canvas,
        value: String,
        x: Float,
        y: Float,
        size: Float,
        color: Int,
        align: Paint.Align,
        bold: Boolean,
    ) {
        textPaint.textSize = size
        textPaint.color = color
        textPaint.textAlign = align
        textPaint.typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
        textPaint.clearShadowLayer()
        if (color == GOLD || color == WHITE) textPaint.setShadowLayer(size * 0.18f, 0f, 0f, withAlpha(color, 0.32f))
        canvas.drawText(value, x, y, textPaint)
        textPaint.clearShadowLayer()
    }

    private fun withAlpha(color: Int, alpha: Float): Int =
        (color and 0x00FFFFFF) or ((alpha.coerceIn(0f, 1f) * 255f).toInt() shl 24)

    private fun updateFrameEffects(now: Long) {
        if (lastVisualFrameAt == 0L) lastVisualFrameAt = now
        val dt = ((now - lastVisualFrameAt).coerceIn(0L, 50L) / 1000f).coerceAtLeast(0.001f)
        // Piece interpolation has its own clock; this timestamp also bounds particle motion.
        if (particles.isNotEmpty()) {
            for (particle in particles) {
                particle.x += particle.vx * dt
                particle.y += particle.vy * dt
                particle.vy += cellSize * dt * 0.75f
                particle.age += dt
            }
            particles.removeAll { it.age >= it.lifetime }
        }
        if (shake > 0f) shake = max(0f, shake - dt * 2.8f)
        shakeClock += dt
        lastVisualFrameAt = now
    }

    private fun spawnBurst(x: Float, y: Float, color: Int, count: Int, impulse: Float = 1f) {
        if (reduceMotion) return
        repeat(count) {
            if (particles.size >= 84) particles.removeAt(0)
            val angle = random.nextFloat() * (Math.PI * 2.0).toFloat()
            val speed = cellSize * (0.7f + random.nextFloat() * 2.2f) * impulse
            particles += Particle(
                x, y,
                kotlin.math.cos(angle) * speed,
                kotlin.math.sin(angle).toFloat() * speed - cellSize * 0.18f,
                color,
                cellSize * (0.035f + random.nextFloat() * 0.075f),
                0f,
                0.38f + random.nextFloat() * 0.34f,
                random.nextBoolean(),
            )
        }
    }

    private fun onGameEvent(event: GameEngine.Event) {
        val now = SystemClock.uptimeMillis()
        when (event.type) {
            GameEngine.EventType.STARTED -> audio.play(GameAudio.Cue.UI)
            GameEngine.EventType.PAUSED, GameEngine.EventType.RESUMED -> audio.play(GameAudio.Cue.UI)
            GameEngine.EventType.MOVED -> audio.play(GameAudio.Cue.MOVE)
            GameEngine.EventType.ROTATED -> audio.play(GameAudio.Cue.TURN)
            GameEngine.EventType.SWAPPED -> audio.play(GameAudio.Cue.SWAP)
            GameEngine.EventType.HARD_DROPPED -> {
                audio.play(GameAudio.Cue.LAND)
                shake = min(1f, shake + 0.10f)
                invalidate()
            }
            GameEngine.EventType.LOCKED -> {
                if (event.value == 0) audio.play(GameAudio.Cue.LAND)
                val centerX = boardLeft + (event.x + 1f) * cellSize
                val centerY = boardTop + (event.y + 1f) * cellSize
                spawnBurst(centerX, centerY, if (event.colors.firstOrNull() == GameEngine.PINK) PINK else CYAN, if (event.value == 1) 8 else 3, if (event.value == 1) 1.35f else 0.62f)
                if (event.value == 0) shake = min(1f, shake + 0.025f)
                invalidate()
            }
            GameEngine.EventType.CLEARED -> {
                audio.play(GameAudio.Cue.CLEAR)
                calculateBoardGeometry()
                for (cell in event.cells) {
                    val cx = boardLeft + (cell.x + 0.5f) * cellSize
                    val cy = boardTop + (cell.y + 0.5f) * cellSize
                    spawnBurst(cx, cy, if (cell.color == GameEngine.PINK) PINK else CYAN, 5)
                }
                if (!reduceMotion && now - clearFlashAt >= 350L) clearFlashAt = now
                scorePopAt = now
                toastText = if (event.value > 1) "SQUARES ×" + event.value + "   +" + event.points else "SQUARE CLEAR   +" + event.points
                toastStartedAt = now
                comboToastUntil = now + 850L
                shake = min(1f, shake + 0.28f)
                invalidate()
            }
            GameEngine.EventType.SWEEP -> {
                if (event.combo > 0) {
                    audio.play(GameAudio.Cue.COMBO)
                    toastText = "COMBO ×" + event.combo + "!"
                    toastStartedAt = now
                    comboToastUntil = now + 1_100L
                }
                invalidate()
            }
            GameEngine.EventType.GAME_OVER -> {
                audio.play(GameAudio.Cue.GAME_OVER)
                toastText = "KEEP THE RHYTHM"
                toastStartedAt = now
                comboToastUntil = now + 1_000L
                shake = min(1f, shake + 0.08f)
                invalidate()
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pointerDown = true
                multiTouch = false
                downX = event.x
                downY = event.y
                downAtMillis = SystemClock.uptimeMillis()
                maxTravel = 0f
                gestureAxis = GestureAxis.UNDECIDED
                verticalActionTaken = false

                if (settingsOpen) {
                    sliderDragging = volumeHit.contains(downX, downY)
                    if (sliderDragging) setVolumeFromX(downX)
                    return true
                }

                pauseGesture = headerPauseHit.contains(downX, downY)
                activeGesture = engine.mode == GameEngine.Mode.PLAYING && isPlayGestureZone(downX, downY)
                gestureOriginX = downX
                gesturePieceColors = engine.piece?.colors
                axisLockDistance = max(touchSlop * 1.6f, cellSize * 0.32f)
                horizontalStepDistance = max(touchSlop * 3f, cellSize * 0.9f)
                val density = resources.displayMetrics.density
                rotateSwipeDistance = max(cellSize, 32f * density)
                dropSwipeDistance = max(cellSize * 1.2f, 44f * density)
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (pointerDown && !settingsOpen && activeGesture && engine.mode == GameEngine.Mode.PLAYING) {
                    multiTouch = true
                    multiDownAtMillis = SystemClock.uptimeMillis()
                    maxTravel = 0f
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (settingsOpen && sliderDragging) {
                    setVolumeFromX(event.x)
                } else if (pointerDown && !multiTouch) {
                    updateGesture(event.x, event.y)
                }
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> return true
            MotionEvent.ACTION_UP -> {
                val now = SystemClock.uptimeMillis()
                if (settingsOpen) {
                    val wasSlider = sliderDragging
                    if (wasSlider) setVolumeFromX(event.x)
                    sliderDragging = false
                    val tap = maxTravel < axisLockDistance && now - downAtMillis < 700L
                    if (tap && !wasSlider) handleSettingsTap(event.x, event.y, now)
                    if (wasSlider) audio.play(GameAudio.Cue.UI)
                    pointerDown = false
                    invalidate()
                    return true
                }

                if (pointerDown && !multiTouch) updateGesture(event.x, event.y)
                val wasMultiTouch = multiTouch
                val hadPlayGesture = activeGesture
                val hadPauseGesture = pauseGesture
                val tapDuration = now - downAtMillis
                val multiTapDuration = now - multiDownAtMillis
                val tap = maxTravel < axisLockDistance && tapDuration < 500L
                pointerDown = false

                if (tap && headerSettingsHit.contains(event.x, event.y)) {
                    openSettings(now)
                } else if (tap && (hadPauseGesture || headerPauseHit.contains(event.x, event.y))) {
                    if (engine.mode == GameEngine.Mode.PLAYING) perform(GameAction.PAUSE, now)
                    else if (engine.mode == GameEngine.Mode.PAUSED) perform(GameAction.RESUME, now)
                } else {
                    when (engine.mode) {
                        GameEngine.Mode.INTRO -> if (!wasMultiTouch) perform(GameAction.START, now)
                        GameEngine.Mode.GAME_OVER -> if (!wasMultiTouch) perform(GameAction.START, now)
                        GameEngine.Mode.PAUSED -> if (!wasMultiTouch) handlePauseTap(event.x, event.y, now, tap)
                        GameEngine.Mode.PLAYING -> {
                            if (wasMultiTouch) {
                                if (hadPlayGesture && multiTapDuration < 500L) perform(GameAction.SWAP_COLORS, now)
                            } else if (hadPlayGesture && gestureAxis == GestureAxis.UNDECIDED && tap) {
                                perform(if (downX < width * 0.5f) GameAction.ROTATE_LEFT else GameAction.ROTATE_RIGHT, now)
                            }
                        }
                    }
                }
                multiTouch = false
                activeGesture = false
                pauseGesture = false
                invalidate()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                pointerDown = false
                multiTouch = false
                activeGesture = false
                pauseGesture = false
                sliderDragging = false
                invalidate()
                return true
            }
        }
        return true
    }

    private fun handleSettingsTap(x: Float, y: Float, now: Long) {
        when {
            sfxToggleHit.contains(x, y) -> setSfxEnabled(!sfxEnabled)
            motionToggleHit.contains(x, y) -> {
                reduceMotion = !reduceMotion
                preferences.edit().putBoolean("reduce_motion", reduceMotion).apply()
                if (reduceMotion) particles.clear()
                audio.play(GameAudio.Cue.UI)
            }
            settingsDoneHit.contains(x, y) -> closeSettings(now)
        }
    }

    private fun handlePauseTap(x: Float, y: Float, now: Long, tap: Boolean) {
        if (!tap) return
        when {
            resumeHit.contains(x, y) -> perform(GameAction.RESUME, now)
            pauseSettingsHit.contains(x, y) -> openSettings(now)
            restartHit.contains(x, y) -> perform(GameAction.START, now)
            else -> perform(GameAction.RESUME, now)
        }
    }

    private fun setSfxEnabled(enabled: Boolean) {
        sfxEnabled = enabled
        audio.setEnabled(enabled)
        preferences.edit().putBoolean("sfx_enabled", enabled).apply()
        audio.play(GameAudio.Cue.UI)
        invalidate()
    }

    private fun setVolumeFromX(x: Float) {
        if (volumeTrack.width() <= 0f) return
        val next = ((x - volumeTrack.left) / volumeTrack.width()).coerceIn(0f, 1f)
        if (abs(next - sfxVolume) < 0.006f) return
        sfxVolume = next
        audio.setVolume(next)
        preferences.edit().putFloat("sfx_volume", next).apply()
        invalidate()
    }

    private fun openSettings(now: Long) {
        resumeAfterSettings = engine.mode == GameEngine.Mode.PLAYING
        if (resumeAfterSettings) engine.pause()
        settingsOpen = true
        audio.play(GameAudio.Cue.UI)
        invalidate()
    }

    private fun closeSettings(now: Long) {
        settingsOpen = false
        if (resumeAfterSettings && engine.mode == GameEngine.Mode.PAUSED) engine.resume(now)
        resumeAfterSettings = false
        audio.play(GameAudio.Cue.UI)
        invalidate()
    }

    private fun updateGesture(x: Float, y: Float) {
        val dx = x - downX
        val dy = y - downY
        maxTravel = max(maxTravel, max(abs(dx), abs(dy)))
        if (!activeGesture || multiTouch || engine.mode != GameEngine.Mode.PLAYING) return

        if (gestureAxis == GestureAxis.UNDECIDED) {
            if (maxTravel < axisLockDistance) return
            gestureAxis = if (abs(dx) >= abs(dy)) GestureAxis.HORIZONTAL else GestureAxis.VERTICAL
        }

        when (gestureAxis) {
            GestureAxis.UNDECIDED -> Unit
            GestureAxis.HORIZONTAL -> moveTowardHorizontalPosition(x)
            GestureAxis.VERTICAL -> if (!verticalActionTaken) {
                if (dy <= -rotateSwipeDistance) {
                    perform(GameAction.ROTATE_RIGHT)
                    verticalActionTaken = true
                } else if (dy >= dropSwipeDistance) {
                    perform(GameAction.HARD_DROP)
                    verticalActionTaken = true
                }
            }
        }
        invalidate()
    }

    private fun moveTowardHorizontalPosition(x: Float) {
        var piece = engine.piece ?: return
        if (piece.colors !== gesturePieceColors) {
            gestureOriginX = x
            gesturePieceColors = piece.colors
            return
        }
        var guard = 0
        while (abs(x - gestureOriginX) >= horizontalStepDistance && guard++ < GameEngine.COLUMNS) {
            val direction = if (x > gestureOriginX) 1 else -1
            perform(if (direction > 0) GameAction.MOVE_RIGHT else GameAction.MOVE_LEFT)
            val moved = engine.piece ?: return
            if (moved.colors !== gesturePieceColors) {
                gestureOriginX = x
                gesturePieceColors = moved.colors
                return
            }
            if (moved.x == piece.x) {
                gestureOriginX = x
                return
            }
            piece = moved
            gestureOriginX += direction * horizontalStepDistance
        }
    }

    private fun isPlayGestureZone(x: Float, y: Float): Boolean =
        x in 0f..width.toFloat() && y >= height * 0.105f && y <= height * 0.995f

    private fun perform(action: GameAction, nowMillis: Long = SystemClock.uptimeMillis()) {
        when (action) {
            GameAction.MOVE_LEFT -> engine.moveHorizontal(-1)
            GameAction.MOVE_RIGHT -> engine.moveHorizontal(1)
            GameAction.ROTATE_LEFT -> engine.rotateCounterClockwise()
            GameAction.ROTATE_RIGHT -> engine.rotateClockwise()
            GameAction.HARD_DROP -> engine.hardDrop()
            GameAction.SWAP_COLORS -> engine.swapColors()
            GameAction.PAUSE -> engine.pause()
            GameAction.RESUME -> engine.resume(nowMillis)
            GameAction.START -> {
                settingsOpen = false
                resumeAfterSettings = false
                particles.clear()
                toastText = ""
                toastStartedAt = 0L
                clearFlashAt = 0L
                scorePopAt = 0L
                engine.start(nowMillis)
            }
        }
    }

    fun pauseForLifecycle() {
        if (engine.mode == GameEngine.Mode.PLAYING) {
            lifecyclePausedGame = true
            pointerDown = false
            multiTouch = false
            activeGesture = false
            pauseGesture = false
            perform(GameAction.PAUSE)
            invalidate()
        }
    }

    fun resumeFromLifecycle() {
        if (lifecyclePausedGame) {
            lifecyclePausedGame = false
            perform(GameAction.RESUME, SystemClock.uptimeMillis())
            invalidate()
        }
    }

    override fun onDetachedFromWindow() {
        audio.release()
        super.onDetachedFromWindow()
    }
}
