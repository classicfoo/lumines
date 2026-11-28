package com.classicfoo.lumines

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal class LuminesView(context: Context) : View(context) {
    companion object {
        private const val BACKGROUND = 0xFF090B16.toInt()
        private const val PANEL = 0xFF101528.toInt()
        private const val BOARD = 0xFF080D1A.toInt()
        private const val EMPTY_CELL = 0xFF131B2D.toInt()
        private const val CYAN = 0xFF55E8FF.toInt()
        private const val PINK = 0xFFFF67BF.toInt()
        private const val WHITE = 0xFFF4F7FF.toInt()
        private const val MUTED = 0xFF929BB3.toInt()
        private const val GOLD = 0xFFFFD66E.toInt()
    }

    private val preferences = context.getSharedPreferences("lumines", Context.MODE_PRIVATE)
    private val engine = GameEngine(preferences.getInt("best", 0)) { newBest ->
        preferences.edit().putInt("best", newBest).apply()
    }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()

    private var cellSize = 1f
    private var boardLeft = 0f
    private var boardTop = 0f
    private var boardRight = 0f
    private var boardBottom = 0f
    private var softDropHeld = false
    private var pointerDown = false
    private var multiTouch = false
    private var lifecyclePausedGame = false
    private var downX = 0f
    private var downY = 0f
    private var downAtMillis = 0L
    private var multiDownAtMillis = 0L
    private var maxTravel = 0f
    private var softDropRunnable: Runnable? = null

    init {
        isFocusable = true
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = SystemClock.uptimeMillis()
        engine.advance(now, softDropHeld)
        canvas.drawColor(BACKGROUND)
        calculateBoardGeometry()
        drawAmbientGrid(canvas)
        drawHeader(canvas)
        drawBoard(canvas, now)
        drawFooter(canvas)

        when (engine.mode) {
            GameEngine.Mode.INTRO -> drawOverlay(canvas, "LUMINES", "DROP  ·  MATCH  ·  CLEAR", "Tap anywhere to play", true)
            GameEngine.Mode.PAUSED -> drawOverlay(canvas, "PAUSED", "Your board is waiting", "Tap to resume", false)
            GameEngine.Mode.GAME_OVER -> drawOverlay(
                canvas,
                "GAME OVER",
                "SCORE  ${engine.score.toString().padStart(6, '0')}",
                "Tap to play again",
                false,
            )
            GameEngine.Mode.PLAYING -> Unit
        }

        if (engine.mode == GameEngine.Mode.PLAYING) postInvalidateDelayed(16L)
    }

    private fun calculateBoardGeometry() {
        val usableCellWidth = width * 0.82f / GameEngine.COLUMNS
        val usableCellHeight = height * 0.70f / GameEngine.ROWS
        cellSize = min(usableCellWidth, usableCellHeight).coerceAtLeast(1f)
        val boardWidth = cellSize * GameEngine.COLUMNS
        val boardHeight = cellSize * GameEngine.ROWS
        boardLeft = (width - boardWidth) * 0.5f
        boardTop = (height - boardHeight) * 0.535f
        boardRight = boardLeft + boardWidth
        boardBottom = boardTop + boardHeight
    }

    private fun drawAmbientGrid(canvas: Canvas) {
        fill.color = 0xFF0E1422.toInt()
        val dot = max(1f, height * 0.002f)
        val stepX = max(42f, width * 0.055f)
        val stepY = max(38f, height * 0.11f)
        var y = stepY * 0.6f
        while (y < height) {
            var x = stepX * 0.55f
            while (x < width) {
                canvas.drawCircle(x, y, dot, fill)
                x += stepX
            }
            y += stepY
        }
    }

    private fun drawHeader(canvas: Canvas) {
        val h = height.toFloat()
        val top = h * 0.065f
        val logoSize = h * 0.055f
        val logoLeft = width * 0.035f
        drawMark(canvas, logoLeft, top - logoSize * 0.72f, logoSize)
        drawText(canvas, "LUMINES", logoLeft + logoSize + h * 0.012f, top, h * 0.024f, WHITE, Paint.Align.LEFT, bold = true)

        val statY = top - h * 0.014f
        drawLabelValue(canvas, "SCORE", engine.score.toString().padStart(6, '0'), width * 0.29f, statY, Paint.Align.LEFT)
        drawLabelValue(canvas, "BEST", engine.best.toString().padStart(6, '0'), width * 0.445f, statY, Paint.Align.LEFT)

        val nextCenterX = width * 0.76f
        drawText(canvas, "NEXT", nextCenterX, top - h * 0.013f, h * 0.013f, MUTED, Paint.Align.CENTER, bold = true)
        val previewSize = h * 0.021f
        val previewGap = previewSize * 0.10f
        val previewLeft = nextCenterX - previewSize - previewGap * 0.5f
        val previewTop = top - h * 0.006f
        drawSmallCell(canvas, previewLeft, previewTop, previewSize, engine.previewColors[0])
        drawSmallCell(canvas, previewLeft + previewSize + previewGap, previewTop, previewSize, engine.previewColors[1])
        drawSmallCell(canvas, previewLeft, previewTop + previewSize + previewGap, previewSize, engine.previewColors[2])
        drawSmallCell(canvas, previewLeft + previewSize + previewGap, previewTop + previewSize + previewGap, previewSize, engine.previewColors[3])

        val pauseX = width * 0.955f
        val pauseY = h * 0.066f
        val radius = h * 0.027f
        stroke.color = 0xFF29334A.toInt()
        stroke.strokeWidth = max(1.2f, h * 0.0017f)
        rect.set(pauseX - radius, pauseY - radius, pauseX + radius, pauseY + radius)
        canvas.drawRoundRect(rect, radius * 0.44f, radius * 0.44f, stroke)
        fill.color = WHITE
        val barWidth = radius * 0.17f
        canvas.drawRoundRect(pauseX - radius * 0.3f, pauseY - radius * 0.37f, pauseX - radius * 0.3f + barWidth, pauseY + radius * 0.37f, barWidth, barWidth, fill)
        canvas.drawRoundRect(pauseX + radius * 0.13f, pauseY - radius * 0.37f, pauseX + radius * 0.13f + barWidth, pauseY + radius * 0.37f, barWidth, barWidth, fill)
    }

    private fun drawLabelValue(canvas: Canvas, label: String, value: String, x: Float, y: Float, align: Paint.Align) {
        drawText(canvas, label, x, y - height * 0.011f, height * 0.012f, MUTED, align, bold = true)
        drawText(canvas, value, x, y + height * 0.017f, height * 0.022f, WHITE, align, bold = true)
    }

    private fun drawBoard(canvas: Canvas, now: Long) {
        rect.set(boardLeft - cellSize * 0.12f, boardTop - cellSize * 0.12f, boardRight + cellSize * 0.12f, boardBottom + cellSize * 0.12f)
        fill.color = BOARD
        canvas.drawRoundRect(rect, cellSize * 0.2f, cellSize * 0.2f, fill)
        stroke.color = 0xFF202A40.toInt()
        stroke.strokeWidth = max(1f, cellSize * 0.018f)
        canvas.drawRoundRect(rect, cellSize * 0.2f, cellSize * 0.2f, stroke)

        val gap = cellSize * 0.045f
        for (y in 0 until GameEngine.ROWS) {
            for (x in 0 until GameEngine.COLUMNS) {
                val left = boardLeft + x * cellSize + gap
                val top = boardTop + y * cellSize + gap
                val color = engine.cellAt(x, y)
                val piece = engine.piece
                val pieceColor = if (piece != null && x in piece.x..piece.x + 1 && y in piece.y..piece.y + 1) {
                    piece.colors[(y - piece.y) * 2 + x - piece.x]
                } else {
                    GameEngine.EMPTY
                }
                val displayedColor = if (color != GameEngine.EMPTY) color else pieceColor
                drawCell(canvas, left, top, cellSize - gap * 2f, displayedColor)

                if (color != GameEngine.EMPTY && engine.isMarked(x, y)) {
                    val pulse = (0.5f + 0.5f * kotlin.math.sin(now / 170.0)).toFloat()
                    stroke.color = 0x00FFFFFF or ((100 + (pulse * 110).toInt()) shl 24)
                    stroke.strokeWidth = max(1.2f, cellSize * 0.025f)
                    rect.set(left + gap, top + gap, left + cellSize - gap, top + cellSize - gap)
                    canvas.drawRoundRect(rect, cellSize * 0.08f, cellSize * 0.08f, stroke)
                }
            }
        }

        val progress = engine.sweepProgress.coerceIn(0f, GameEngine.COLUMNS.toFloat())
        val scanX = boardLeft + progress * cellSize
        fill.color = 0x4455E8FF
        canvas.drawRect(scanX - cellSize * 0.14f, boardTop, scanX + cellSize * 0.14f, boardBottom, fill)
        fill.color = CYAN
        canvas.drawRect(scanX - max(1.4f, cellSize * 0.022f), boardTop, scanX + max(1.4f, cellSize * 0.022f), boardBottom, fill)

        val meterY = boardBottom + cellSize * 0.24f
        fill.color = 0xFF1B2337.toInt()
        rect.set(boardLeft, meterY, boardRight, meterY + max(2f, cellSize * 0.045f))
        canvas.drawRoundRect(rect, cellSize, cellSize, fill)
        fill.color = PINK
        rect.set(boardLeft, meterY, boardLeft + cellSize * progress, meterY + max(2f, cellSize * 0.045f))
        canvas.drawRoundRect(rect, cellSize, cellSize, fill)
    }

    private fun drawCell(canvas: Canvas, left: Float, top: Float, size: Float, colorIndex: Int) {
        val radius = size * 0.16f
        rect.set(left, top, left + size, top + size)
        if (colorIndex == GameEngine.EMPTY) {
            fill.color = EMPTY_CELL
            canvas.drawRoundRect(rect, radius, radius, fill)
            return
        }
        val color = if (colorIndex == GameEngine.CYAN) CYAN else PINK
        fill.color = color
        canvas.drawRoundRect(rect, radius, radius, fill)
        fill.color = 0x36FFFFFF
        rect.set(left + size * 0.09f, top + size * 0.075f, left + size * 0.91f, top + size * 0.25f)
        canvas.drawRoundRect(rect, radius * 0.65f, radius * 0.65f, fill)
        fill.color = if (colorIndex == GameEngine.CYAN) 0xFF259CB4.toInt() else 0xFFB03C82.toInt()
        rect.set(left + size * 0.1f, top + size * 0.88f, left + size * 0.9f, top + size * 0.94f)
        canvas.drawRoundRect(rect, size * 0.04f, size * 0.04f, fill)
    }

    private fun drawSmallCell(canvas: Canvas, left: Float, top: Float, size: Float, color: Int) {
        fill.color = if (color == GameEngine.CYAN) CYAN else PINK
        rect.set(left, top, left + size, top + size)
        canvas.drawRoundRect(rect, size * 0.14f, size * 0.14f, fill)
    }

    private fun drawFooter(canvas: Canvas) {
        val y = height * 0.965f
        val size = height * 0.0135f
        val help = "SWIPE  ← →  MOVE     ↑  TURN     ↓  DROP     HOLD  SOFT DROP     2-FINGER TAP  SWAP"
        drawText(canvas, help, width * 0.5f, y, size, MUTED, Paint.Align.CENTER, bold = true)
        drawText(canvas, "LEVEL ${engine.level}    ·    SWEEP ${engine.completedSweeps + 1}    ·    ${engine.bpm} BPM", width * 0.5f, boardTop - height * 0.022f, height * 0.012f, MUTED, Paint.Align.CENTER, bold = true)
    }

    private fun drawMark(canvas: Canvas, left: Float, top: Float, size: Float) {
        val gap = size * 0.055f
        val tile = (size - gap) * 0.5f
        fill.color = CYAN
        rect.set(left, top, left + tile, top + tile)
        canvas.drawRoundRect(rect, size * 0.045f, size * 0.045f, fill)
        fill.color = PINK
        rect.set(left + tile + gap, top, left + size, top + tile)
        canvas.drawRoundRect(rect, size * 0.045f, size * 0.045f, fill)
        rect.set(left, top + tile + gap, left + tile, top + size)
        canvas.drawRoundRect(rect, size * 0.045f, size * 0.045f, fill)
        fill.color = CYAN
        rect.set(left + tile + gap, top + tile + gap, left + size, top + size)
        canvas.drawRoundRect(rect, size * 0.045f, size * 0.045f, fill)
    }

    private fun drawOverlay(canvas: Canvas, title: String, subtitle: String, prompt: String, intro: Boolean) {
        fill.color = 0xC5090B16.toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
        val cardWidth = width * if (intro) 0.52f else 0.44f
        val cardHeight = height * if (intro) 0.59f else 0.45f
        val left = (width - cardWidth) * 0.5f
        val top = (height - cardHeight) * 0.5f
        rect.set(left, top, left + cardWidth, top + cardHeight)
        fill.color = PANEL
        canvas.drawRoundRect(rect, height * 0.035f, height * 0.035f, fill)
        stroke.color = 0xFF27344D.toInt()
        stroke.strokeWidth = max(1.5f, height * 0.002f)
        canvas.drawRoundRect(rect, height * 0.035f, height * 0.035f, stroke)

        val markSize = height * if (intro) 0.09f else 0.07f
        drawMark(canvas, width * 0.5f - markSize * 0.5f, top + cardHeight * 0.11f, markSize)
        drawText(canvas, title, width * 0.5f, top + cardHeight * 0.47f, height * 0.047f, WHITE, Paint.Align.CENTER, bold = true)
        drawText(canvas, subtitle, width * 0.5f, top + cardHeight * 0.63f, height * 0.019f, if (intro) CYAN else MUTED, Paint.Align.CENTER, bold = true)
        if (intro) {
            drawText(canvas, "Build same-colour 2×2 squares before the scan reaches them.", width * 0.5f, top + cardHeight * 0.76f, height * 0.015f, MUTED, Paint.Align.CENTER, bold = false)
        }
        drawText(canvas, prompt.uppercase(), width * 0.5f, top + cardHeight * 0.89f, height * 0.018f, GOLD, Paint.Align.CENTER, bold = true)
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
        canvas.drawText(value, x, y, textPaint)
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
                beginSoftDropTimer()
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                multiTouch = true
                multiDownAtMillis = SystemClock.uptimeMillis()
                maxTravel = 0f
                cancelSoftDropTimer()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (pointerDown && !multiTouch) {
                    for (index in 0 until event.pointerCount) {
                        maxTravel = max(maxTravel, max(abs(event.getX(index) - downX), abs(event.getY(index) - downY)))
                    }
                }
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> return true
            MotionEvent.ACTION_UP -> {
                val now = SystemClock.uptimeMillis()
                cancelSoftDropTimer()
                val wasSoftDropping = softDropHeld
                softDropHeld = false
                pointerDown = false
                val x = event.x
                val y = event.y
                if (engine.mode == GameEngine.Mode.INTRO || engine.mode == GameEngine.Mode.GAME_OVER) {
                    if (!multiTouch) engine.start(now)
                } else if (isPauseHit(x, y) || isPauseHit(downX, downY)) {
                    if (engine.mode == GameEngine.Mode.PLAYING) engine.pause() else if (engine.mode == GameEngine.Mode.PAUSED) engine.resume(now)
                } else if (engine.mode == GameEngine.Mode.PAUSED) {
                    engine.resume(now)
                } else if (engine.mode == GameEngine.Mode.PLAYING) {
                    val dx = x - downX
                    val dy = y - downY
                    val threshold = max(cellSize * 0.68f, 28f)
                    if (multiTouch) {
                        val duration = now - multiDownAtMillis
                        if (duration < 500L) engine.swapColors()
                    } else if (!wasSoftDropping && abs(dx) > threshold && abs(dx) > abs(dy) * 1.15f) {
                        val steps = (abs(dx) / max(cellSize * 0.78f, 25f)).roundToInt().coerceIn(1, 12)
                        repeat(steps) { engine.moveHorizontal(if (dx > 0f) 1 else -1) }
                    } else if (!wasSoftDropping && dy < -threshold && abs(dy) > abs(dx)) {
                        engine.rotateClockwise()
                    } else if (!wasSoftDropping && dy > threshold && abs(dy) > abs(dx)) {
                        engine.hardDrop()
                    } else if (!wasSoftDropping && now - downAtMillis < 500L && maxTravel < threshold) {
                        engine.rotateClockwise()
                    }
                }
                multiTouch = false
                invalidate()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                pointerDown = false
                multiTouch = false
                softDropHeld = false
                cancelSoftDropTimer()
                invalidate()
                return true
            }
        }
        return true
    }

    private fun beginSoftDropTimer() {
        cancelSoftDropTimer()
        if (engine.mode != GameEngine.Mode.PLAYING || !isBoardHit(downX, downY)) return
        val runnable = Runnable {
            if (pointerDown && !multiTouch && engine.mode == GameEngine.Mode.PLAYING) {
                softDropHeld = true
                invalidate()
            }
        }
        softDropRunnable = runnable
        postDelayed(runnable, 240L)
    }

    private fun cancelSoftDropTimer() {
        softDropRunnable?.let(::removeCallbacks)
        softDropRunnable = null
    }

    private fun isPauseHit(x: Float, y: Float): Boolean = x >= width * 0.91f && y <= height * 0.115f

    private fun isBoardHit(x: Float, y: Float): Boolean = x in boardLeft..boardRight && y in boardTop..boardBottom

    fun pauseForLifecycle() {
        if (engine.mode == GameEngine.Mode.PLAYING) {
            lifecyclePausedGame = true
            engine.pause()
            invalidate()
        }
    }

    fun resumeFromLifecycle() {
        if (lifecyclePausedGame) {
            lifecyclePausedGame = false
            engine.resume(SystemClock.uptimeMillis())
            invalidate()
        }
    }
}
