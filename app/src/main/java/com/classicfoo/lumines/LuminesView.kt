package com.classicfoo.lumines

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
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

internal class LuminesView(context: Context, private val background: ProceduralBackgroundView) : View(context) {
    private enum class GestureAxis { UNDECIDED, HORIZONTAL, VERTICAL }
    private enum class GameAction {
        MOVE_LEFT, MOVE_RIGHT, ROTATE_LEFT, ROTATE_RIGHT, HARD_DROP, SWAP_COLORS, PAUSE, RESUME, START
    }

    companion object {
        private const val PANEL = LuminesVisualTheme.PANEL
        private const val PANEL_LIGHT = LuminesVisualTheme.PANEL_LIGHT
        private const val BOARD = LuminesVisualTheme.BOARD
        private const val GRID = LuminesVisualTheme.GRID
        private const val WHITE = LuminesVisualTheme.WHITE
        private const val MUTED = LuminesVisualTheme.MUTED
        private const val GOLD = LuminesVisualTheme.GOLD
    }

    private val preferences = context.getSharedPreferences("lumines", Context.MODE_PRIVATE)
    private var sfxEnabled = preferences.getBoolean("sfx_enabled", true)
    private var sfxVolume = preferences.getFloat("sfx_volume", 0.72f).coerceIn(0f, 1f)
    private var musicEnabled = preferences.getBoolean("music_enabled", true)
    private var musicVolume = preferences.getFloat("music_volume", 0.74f).coerceIn(0f, 1f)
    private var reduceMotion = preferences.getBoolean("reduce_motion", false)
    private val audio = GameAudio(context, sfxEnabled, sfxVolume)
    private val music = GameMusic(context, musicEnabled, musicVolume)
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
    private val tileBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val boardFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val boardGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val boardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val iconButtonFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconButtonBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val headerDividerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val footerLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val rect = RectF()
    private val markPath = Path()
    private val observedMarkedSquares = HashSet<Int>()
    private val visibleMarkedSquares = HashSet<Int>()
    private val cogUnitPath = makeCogPath()
    private val particles = ArrayList<Particle>(80)
    private val random = Random(9421)
    private val paletteRandom = Random.Default
    private var activePalette = LuminesVisualTheme.STARTING_PALETTE
    private val accentColor: Int get() = activePalette.accent
    private val secondaryColor: Int get() = activePalette.secondary
    private val accentHighlight: Int get() = activePalette.accentHighlight
    private val secondaryHighlight: Int get() = activePalette.secondaryHighlight
    private var firstTileBitmap: Bitmap? = null
    private var secondTileBitmap: Bitmap? = null
    private var boardBorderShader: Shader? = null
    private var settingsBorderShader: Shader? = null
    private var pauseBorderShader: Shader? = null
    private var pressedHeaderControl = 0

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
    private val titleSettingsHit = RectF()
    private val musicToggleHit = RectF()
    private val resumeHit = RectF()
    private val pauseSettingsHit = RectF()
    private val restartHit = RectF()
    private val restartConfirmCancelHit = RectF()
    private val restartConfirmHit = RectF()
    private val settingsDoneHit = RectF()
    private val settingsTutorialHit = RectF()
    private val tutorialBackHit = RectF()
    private val sfxToggleHit = RectF()
    private val motionToggleHit = RectF()
    private val musicVolumeHit = RectF()
    private val musicVolumeTrack = RectF()
    private val volumeHit = RectF()
    private val volumeTrack = RectF()

    private var settingsOpen = false
    private var tutorialOpen = false
    private var restartConfirmOpen = false
    private var resumeAfterSettings = false
    private var pointerDown = false
    private var multiTouch = false
    private var activeGesture = false
    private var pauseGesture = false
    private var sliderDragging = false
    private var draggingMusicVolume = false
    private var lifecyclePausedGame = false
    private var lifecyclePausedMusic = false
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
    private var observedLevel = engine.level
    private var scorePopAt = 0L
    private var toastStartedAt = 0L
    private var comboToastUntil = 0L
    private var toastText = ""
    private var shake = 0f
    private var shakeClock = 0f

    init {
        isFocusable = true
        setLayerType(LAYER_TYPE_HARDWARE, null)
        music.setPlaying(true)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        calculateBoardGeometry()
        calculateHeaderHitTargets()
        buildCachedGraphics(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = SystemClock.uptimeMillis()
        engine.advance(now)
        syncMusicAndLevel(now)
        updateFrameEffects(now)
        calculateBoardGeometry()
        calculateHeaderHitTargets()
        val beatPhase = (engine.sweepProgress * 0.5f) % 1f
        background.updateGameState(
            nowMillis = now,
            currentBeatPhase = beatPhase,
            currentBpm = engine.bpm,
            playing = engine.mode == GameEngine.Mode.PLAYING,
            paused = engine.mode == GameEngine.Mode.PAUSED || lifecyclePausedMusic,
            motionReduced = reduceMotion,
        )
        drawBackdrop(canvas)

        if (settingsOpen) {
            if (engine.mode != GameEngine.Mode.INTRO) {
                drawHeader(canvas, now)
                drawBoard(canvas, now)
                drawFooter(canvas)
            }
            if (tutorialOpen) drawTutorialOverlay(canvas, now) else drawSettingsOverlay(canvas, now)
        } else {
            when (engine.mode) {
                GameEngine.Mode.INTRO -> drawTitleScreen(canvas, now)
                GameEngine.Mode.PLAYING -> {
                    drawHeader(canvas, now)
                    drawBoard(canvas, now)
                    drawFooter(canvas)
                }
                GameEngine.Mode.PAUSED -> {
                    drawHeader(canvas, now)
                    drawBoard(canvas, now)
                    drawFooter(canvas)
                    drawPauseOverlay(canvas, now)
                    if (restartConfirmOpen) drawRestartConfirmation(canvas, now)
                }
                GameEngine.Mode.GAME_OVER -> {
                    drawHeader(canvas, now)
                    drawBoard(canvas, now)
                    drawFooter(canvas)
                    drawGameOverOverlay(canvas, now)
                }
            }
        }
        if (!settingsOpen && engine.mode != GameEngine.Mode.INTRO) drawToast(canvas, now)
        postInvalidateDelayed(if (engine.mode == GameEngine.Mode.PLAYING) 16L else 32L)
    }

    private fun syncMusicAndLevel(now: Long) {
        if (engine.level != observedLevel && engine.mode == GameEngine.Mode.PLAYING) {
            observedLevel = engine.level
            chooseNextPalette()
            background.onLevelChanged(engine.level, now)
            toastText = "LEVEL " + engine.level + "   ·   " + engine.bpm + " BPM"
            toastStartedAt = now
            comboToastUntil = now + 1_250L
            audio.play(GameAudio.Cue.COMBO)
        }
        val screenAllowsMusic = engine.mode == GameEngine.Mode.INTRO || engine.mode == GameEngine.Mode.PLAYING
        music.setPlaying(screenAllowsMusic && !lifecyclePausedMusic)
    }

    private fun calculateBoardGeometry() {
        if (width <= 0 || height <= 0) return
        val usableCellWidth = width * 0.84f / GameEngine.COLUMNS
        val usableCellHeight = height * 0.82f / GameEngine.ROWS
        cellSize = min(usableCellWidth, usableCellHeight).coerceAtLeast(1f)
        val boardWidth = cellSize * GameEngine.COLUMNS
        val boardHeight = cellSize * GameEngine.ROWS
        boardLeft = (width - boardWidth) * 0.5f
        boardTop = height * 0.105f
        boardRight = boardLeft + boardWidth
        boardBottom = boardTop + boardHeight
    }

    private fun calculateHeaderHitTargets() {
        val h = height.toFloat()
        val size = max(h * 0.09f, 36f * resources.displayMetrics.density)
        val settingsX = width * 0.91f
        val pauseX = width * 0.972f
        val centerY = h * 0.054f
        headerSettingsHit.set(settingsX - size * 0.5f, centerY - size * 0.5f, settingsX + size * 0.5f, centerY + size * 0.5f)
        headerPauseHit.set(pauseX - size * 0.5f, centerY - size * 0.5f, pauseX + size * 0.5f, centerY + size * 0.5f)
        val titleButtonWidth = min(width * 0.24f, h * 0.88f)
        titleSettingsHit.set(width * 0.5f - titleButtonWidth * 0.55f, h * 0.79f, width * 0.5f + titleButtonWidth * 0.55f, h * 0.87f)
    }

    private fun buildCachedGraphics(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        firstTileBitmap?.recycle()
        secondTileBitmap?.recycle()
        firstTileBitmap = createTileBitmap(
            activePalette.first.color,
            activePalette.first.top,
            activePalette.first.highlight,
            activePalette.first.dark,
        )
        secondTileBitmap = createTileBitmap(
            activePalette.second.color,
            activePalette.second.top,
            activePalette.second.highlight,
            activePalette.second.dark,
        )
        boardBorderShader = SweepGradient(
            (boardLeft + boardRight) * 0.5f,
            (boardTop + boardBottom) * 0.5f,
            intArrayOf(secondaryHighlight, activePalette.first.dark, accentColor, accentHighlight, secondaryHighlight),
            floatArrayOf(0f, 0.24f, 0.50f, 0.76f, 1f),
        )
        settingsBorderShader = iconBorderShader(headerSettingsHit)
        pauseBorderShader = iconBorderShader(headerPauseHit)
    }

    private fun iconBorderShader(hit: RectF): Shader {
        val visibleSize = max(1f, hit.width() * 0.78f)
        val left = hit.centerX() - visibleSize * 0.5f
        val top = hit.centerY() - visibleSize * 0.5f
        return LinearGradient(
            left, top, left + visibleSize, top + visibleSize,
            intArrayOf(accentColor, accentHighlight, secondaryHighlight),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    private fun applyPalette(palette: LuminesColorTheme) {
        if (activePalette == palette) return
        activePalette = palette
        buildCachedGraphics(width, height)
        background.setTheme(palette)
        invalidate()
    }

    private fun chooseNextPalette() {
        val choices = LuminesVisualTheme.LEVEL_PALETTES.filter { it != activePalette }
        if (choices.isNotEmpty()) applyPalette(choices[paletteRandom.nextInt(choices.size)])
    }

    private fun createTileBitmap(color: Int, top: Int, highlight: Int, deep: Int): Bitmap {
        val tilePixels = max(40, (cellSize * LuminesVisualTheme.TILE_BITMAP_RESOLUTION_SCALE).toInt()).coerceAtMost(256)
        val bitmapPixels = (tilePixels * (1f + 2f * LuminesVisualTheme.TILE_BLEED_RATIO)).toInt().coerceAtLeast(tilePixels + 2)
        val bitmap = Bitmap.createBitmap(bitmapPixels, bitmapPixels, Bitmap.Config.ARGB_8888)
        val bitmapCanvas = Canvas(bitmap)
        val margin = (bitmapPixels - tilePixels) * 0.5f
        val body = RectF(margin, margin, margin + tilePixels, margin + tilePixels)
        val radius = tilePixels * LuminesVisualTheme.TILE_CORNER_RATIO

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = withAlpha(color, LuminesVisualTheme.TILE_GLOW_OPACITY)
            maskFilter = BlurMaskFilter(tilePixels * LuminesVisualTheme.TILE_GLOW_RATIO, BlurMaskFilter.Blur.NORMAL)
        }
        bitmapCanvas.drawRoundRect(body, radius, radius, glowPaint)
        glowPaint.maskFilter = null

        val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                body.left, body.top, body.right, body.bottom,
                intArrayOf(top, color, deep),
                floatArrayOf(0f, LuminesVisualTheme.TILE_GRADIENT_MID_STOP, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        bitmapCanvas.drawRoundRect(body, radius, radius, tilePaint)

        val topLightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                body.left, body.top, body.left, body.bottom,
                intArrayOf(withAlpha(0xFFFFFFFF.toInt(), 0.60f), withAlpha(highlight, 0.20f), 0x00FFFFFF, 0x00000000),
                floatArrayOf(0f, LuminesVisualTheme.TILE_TOP_HIGHLIGHT_STOP, 0.42f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        bitmapCanvas.drawRoundRect(body, radius, radius, topLightPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1f, tilePixels * LuminesVisualTheme.TILE_BORDER_RATIO)
            this.color = withAlpha(highlight, 0.86f)
        }
        val borderInset = borderPaint.strokeWidth * 0.5f
        body.inset(borderInset, borderInset)
        bitmapCanvas.drawRoundRect(body, radius, radius, borderPaint)
        borderPaint.color = withAlpha(highlight, 0.50f)
        borderPaint.strokeWidth = max(1f, tilePixels * 0.011f)
        bitmapCanvas.drawLine(body.left + radius, body.top + borderInset, body.right - radius, body.top + borderInset, borderPaint)
        bitmapCanvas.drawLine(body.left + borderInset, body.top + radius, body.left + borderInset, body.bottom - radius, borderPaint)
        borderPaint.color = withAlpha(deep, 0.42f)
        bitmapCanvas.drawLine(body.left + radius, body.bottom - borderInset, body.right - radius, body.bottom - borderInset, borderPaint)
        return bitmap
    }

    private fun makeCogPath(): Path {
        val path = Path()
        val offsets = floatArrayOf(-22.5f, -12f, -12f, 12f, 12f, 22.5f)
        val radii = floatArrayOf(0.66f, 0.66f, 1f, 1f, 0.66f, 0.66f)
        for (tooth in 0 until 8) {
            val center = tooth * 45f
            for (point in offsets.indices) {
                val angle = Math.toRadians((center + offsets[point]).toDouble())
                val radius = radii[point]
                val x = kotlin.math.cos(angle).toFloat() * radius
                val y = kotlin.math.sin(angle).toFloat() * radius
                if (tooth == 0 && point == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
        }
        path.close()
        return path
    }

    private fun drawBackdrop(canvas: Canvas) {
        canvas.drawColor(0x00000000, PorterDuff.Mode.CLEAR)
    }

    private fun drawTitleScreen(canvas: Canvas, now: Long) {
        val h = height.toFloat()
        val logoSize = h * 0.16f
        val logoLeft = (width - logoSize) * 0.5f
        val logoTop = h * 0.255f
        val rotation = titleLogoRotation(now)
        canvas.save()
        canvas.rotate(rotation, width * 0.5f, logoTop + logoSize * 0.5f)
        drawMark(canvas, logoLeft, logoTop, logoSize)
        canvas.restore()

        drawTrackedText(canvas, "LUMINES", width * 0.5f, h * 0.535f, h * 0.072f, h * 0.015f, WHITE)
        val beat = 0.5f + 0.5f * sin(now * (Math.PI * 2.0 * engine.bpm / 60_000.0)).toFloat()
        drawButton(
            canvas, startHit, width * 0.5f, h * 0.695f,
            min(width * 0.24f, h * 0.88f), h * 0.09f,
            "PLAY", accentColor, true, now, beat,
        )
        drawText(canvas, "SETTINGS", width * 0.5f, h * 0.825f, h * 0.016f, MUTED, Paint.Align.CENTER, true)
        drawText(
            canvas,
            "BEST  " + engine.best.toString().padStart(6, '0'),
            width * 0.5f,
            h * 0.963f,
            h * 0.014f,
            withAlpha(MUTED, 0.76f),
            Paint.Align.CENTER,
            true,
        )
    }

    private fun titleLogoRotation(now: Long): Float {
        if (reduceMotion) return 0f
        val rotationPeriod = (8f * 60_000f / engine.bpm).toLong().coerceAtLeast(1L)
        val cycle = (now % rotationPeriod) / rotationPeriod.toFloat()
        fun ease(value: Float): Float {
            val t = value.coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
        return when {
            cycle < 0.14f -> 90f * ease(cycle / 0.14f)
            cycle < 0.55f -> 90f
            cycle < 0.69f -> 90f * (1f - ease((cycle - 0.55f) / 0.14f))
            else -> 0f
        }
    }

    private fun drawTrackedText(canvas: Canvas, value: String, centerX: Float, y: Float, size: Float, spacing: Float, color: Int) {
        textPaint.textSize = size
        textPaint.color = color
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        textPaint.clearShadowLayer()
        val widths = value.map { textPaint.measureText(it.toString()) }
        val totalWidth = widths.sum() + spacing * (value.length - 1).coerceAtLeast(0)
        var x = centerX - totalWidth * 0.5f
        value.forEachIndexed { index, character ->
            val char = character.toString()
            canvas.drawText(char, x, y, textPaint)
            x += widths[index] + spacing
        }
    }

    private fun drawHeader(canvas: Canvas, now: Long) {
        val h = height.toFloat()
        val top = h * 0.03f
        val scorePulse = if (scorePopAt == 0L) 1f else {
            val elapsed = now - scorePopAt
            if (elapsed > 420L) 1f else 1f + 0.12f * (1f - elapsed / 420f) * sin(elapsed * 0.036).toFloat().coerceAtLeast(0f)
        }
        drawText(canvas, "SCORE", width * 0.045f, top + h * 0.01f, h * 0.012f, MUTED, Paint.Align.LEFT, true)
        drawText(canvas, engine.score.toString().padStart(6, '0'), width * 0.045f, top + h * 0.058f, h * 0.041f * scorePulse, WHITE, Paint.Align.LEFT, true, tabular = true)
        headerDividerPaint.color = withAlpha(accentHighlight, 0.30f)
        headerDividerPaint.strokeWidth = max(1f, h * 0.0017f)
        canvas.drawLine(width * 0.192f, top + h * 0.012f, width * 0.192f, top + h * 0.062f, headerDividerPaint)
        drawText(canvas, "BEST", width * 0.22f, top + h * 0.01f, h * 0.011f, MUTED, Paint.Align.LEFT, true)
        drawText(canvas, engine.best.toString().padStart(6, '0'), width * 0.22f, top + h * 0.052f, h * 0.024f, WHITE, Paint.Align.LEFT, true, tabular = true)

        val nextCenterX = width * 0.765f
        drawText(canvas, "NEXT", nextCenterX, top + h * 0.005f, h * 0.011f, MUTED, Paint.Align.CENTER, true)
        val previewSize = h * 0.022f
        val previewGap = previewSize * 0.13f
        val previewLeft = nextCenterX - previewSize - previewGap * 0.5f
        val previewTop = top + h * 0.014f
        drawSmallCell(canvas, previewLeft, previewTop, previewSize, engine.previewColors[0])
        drawSmallCell(canvas, previewLeft + previewSize + previewGap, previewTop, previewSize, engine.previewColors[1])
        drawSmallCell(canvas, previewLeft, previewTop + previewSize + previewGap, previewSize, engine.previewColors[2])
        drawSmallCell(canvas, previewLeft + previewSize + previewGap, previewTop + previewSize + previewGap, previewSize, engine.previewColors[3])

        drawSettingsIcon(canvas, headerSettingsHit.centerX(), headerSettingsHit.centerY(), h * 0.022f, now)
        drawPauseIcon(canvas, headerPauseHit.centerX(), headerPauseHit.centerY(), h * 0.022f, now)
    }

    private fun drawSettingsIcon(canvas: Canvas, cx: Float, cy: Float, radius: Float, now: Long) {
        drawHeaderIconButton(
            canvas, cx, cy, radius, settingsBorderShader,
            pressed = pressedHeaderControl == 1,
            gear = true,
            now = now,
        )
    }

    private fun drawPauseIcon(canvas: Canvas, cx: Float, cy: Float, radius: Float, now: Long) {
        drawHeaderIconButton(
            canvas, cx, cy, radius, pauseBorderShader,
            pressed = pressedHeaderControl == 2,
            gear = false,
            now = now,
        )
    }

    private fun drawHeaderIconButton(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        borderShader: Shader?,
        pressed: Boolean,
        gear: Boolean,
        now: Long,
    ) {
        val size = radius * 3.25f
        val pressScale = if (pressed) 0.94f else 1f
        val breathing = if (reduceMotion) 0f else 0.5f + 0.5f * sin(now * 0.003).toFloat()
        canvas.save()
        canvas.scale(pressScale, pressScale, cx, cy)
        rect.set(cx - size * 0.5f, cy - size * 0.5f, cx + size * 0.5f, cy + size * 0.5f)
        iconButtonFillPaint.color = withAlpha(LuminesVisualTheme.PANEL, 0.88f)
        canvas.drawRoundRect(rect, size * 0.18f, size * 0.18f, iconButtonFillPaint)

        iconButtonBorderPaint.shader = null
        iconButtonBorderPaint.color = withAlpha(accentColor, 0.10f)
        iconButtonBorderPaint.strokeWidth = max(2f, size * 0.12f)
        canvas.drawRoundRect(rect, size * 0.18f, size * 0.18f, iconButtonBorderPaint)

        iconButtonBorderPaint.shader = borderShader
        iconButtonBorderPaint.alpha = if (pressed) 255 else (190 + breathing * 42f).toInt()
        iconButtonBorderPaint.strokeWidth = max(1.2f, size * 0.045f)
        canvas.drawRoundRect(rect, size * 0.18f, size * 0.18f, iconButtonBorderPaint)
        iconButtonBorderPaint.shader = null
        iconButtonBorderPaint.alpha = 255

        if (gear) {
            canvas.save()
            canvas.translate(cx, cy)
            canvas.scale(radius * 0.78f, radius * 0.78f)
            iconPaint.color = WHITE
            canvas.drawPath(cogUnitPath, iconPaint)
            iconPaint.color = LuminesVisualTheme.PANEL
            canvas.drawCircle(0f, 0f, 0.32f, iconPaint)
            iconPaint.color = accentHighlight
            iconPaint.style = Paint.Style.STROKE
            iconPaint.strokeWidth = 0.09f
            canvas.drawCircle(0f, 0f, 0.30f, iconPaint)
            iconPaint.style = Paint.Style.FILL
            canvas.restore()
        } else {
            iconPaint.color = WHITE
            val barWidth = radius * 0.25f
            val barHeight = radius * 1.15f
            val top = cy - barHeight * 0.5f
            val bottom = cy + barHeight * 0.5f
            canvas.drawRoundRect(cx - radius * 0.46f, top, cx - radius * 0.46f + barWidth, bottom, barWidth * 0.5f, barWidth * 0.5f, iconPaint)
            canvas.drawRoundRect(cx + radius * 0.21f, top, cx + radius * 0.21f + barWidth, bottom, barWidth * 0.5f, barWidth * 0.5f, iconPaint)
        }
        canvas.restore()
    }

    private fun drawBoard(canvas: Canvas, now: Long) {
        val boardRadius = cellSize * LuminesVisualTheme.BOARD_CORNER_RATIO
        rect.set(boardLeft, boardTop, boardRight, boardBottom)
        boardGlowPaint.color = withAlpha(accentColor, LuminesVisualTheme.BOARD_GLOW_ORANGE_ALPHA)
        boardGlowPaint.strokeWidth = max(2f, cellSize * LuminesVisualTheme.BOARD_GLOW_ORANGE_WIDTH_RATIO)
        canvas.drawRoundRect(rect, boardRadius, boardRadius, boardGlowPaint)
        boardGlowPaint.color = withAlpha(secondaryColor, LuminesVisualTheme.BOARD_GLOW_WHITE_ALPHA)
        boardGlowPaint.strokeWidth = max(1.3f, cellSize * LuminesVisualTheme.BOARD_GLOW_WHITE_WIDTH_RATIO)
        canvas.drawRoundRect(rect, boardRadius, boardRadius, boardGlowPaint)

        boardFillPaint.color = BOARD
        canvas.drawRoundRect(rect, boardRadius, boardRadius, boardFillPaint)
        gridPaint.color = withAlpha(GRID, LuminesVisualTheme.BOARD_GRID_ALPHA)
        gridPaint.strokeWidth = max(0.8f, cellSize * LuminesVisualTheme.BOARD_GRID_WIDTH_RATIO)
        for (x in 1 until GameEngine.COLUMNS) {
            val gridX = boardLeft + x * cellSize
            canvas.drawLine(gridX, boardTop + boardRadius * 0.15f, gridX, boardBottom - boardRadius * 0.15f, gridPaint)
        }
        for (y in 1 until GameEngine.ROWS) {
            val gridY = boardTop + y * cellSize
            canvas.drawLine(boardLeft + boardRadius * 0.15f, gridY, boardRight - boardRadius * 0.15f, gridY, gridPaint)
        }

        val impact = if (reduceMotion) 0f else shake
        val joltX = if (impact == 0f) 0f else sin(shakeClock * 39.0).toFloat() * cellSize * 0.07f * impact
        val joltY = if (impact == 0f) 0f else sin(shakeClock * 31.0 + 1.7).toFloat() * cellSize * 0.045f * impact
        canvas.save()
        canvas.translate(joltX, joltY)
        val gap = cellSize * (1f - LuminesVisualTheme.TILE_FILL_RATIO) * 0.5f
        for (y in 0 until GameEngine.ROWS) {
            for (x in 0 until GameEngine.COLUMNS) {
                val left = boardLeft + x * cellSize + gap
                val top = boardTop + y * cellSize + gap
                val color = engine.cellAt(x, y)
                if (color != GameEngine.EMPTY) drawCell(canvas, left, top, cellSize - gap * 2f, color)
            }
        }

        drawLandingGuide(canvas, gap)
        drawFallingPiece(canvas, now, gap)
        drawMarkedSquares(canvas, now)
        drawSweepBeam(canvas)
        drawClearFlash(canvas, now)
        drawParticles(canvas)
        drawSweepMeter(canvas)
        canvas.restore()

        rect.set(boardLeft, boardTop, boardRight, boardBottom)
        boardBorderPaint.shader = boardBorderShader
        boardBorderPaint.color = WHITE
        boardBorderPaint.alpha = 235
        boardBorderPaint.strokeWidth = max(1.2f, cellSize * LuminesVisualTheme.BOARD_BORDER_WIDTH_RATIO)
        canvas.drawRoundRect(rect, boardRadius, boardRadius, boardBorderPaint)
        boardBorderPaint.shader = null
        boardBorderPaint.alpha = 255
    }

    private fun drawCell(canvas: Canvas, left: Float, top: Float, size: Float, colorIndex: Int, opacity: Float = 1f) {
        if (colorIndex == GameEngine.EMPTY) return
        val bitmap = if (colorIndex == GameEngine.CYAN) firstTileBitmap else secondTileBitmap
        if (bitmap == null || bitmap.isRecycled) return
        val bleed = size * LuminesVisualTheme.TILE_BLEED_RATIO
        rect.set(left - bleed, top - bleed, left + size + bleed, top + size + bleed)
        tileBitmapPaint.alpha = (opacity.coerceIn(0f, 1f) * 255f).toInt()
        canvas.drawBitmap(bitmap, null, rect, tileBitmapPaint)
        tileBitmapPaint.alpha = 255
    }

    private fun drawGhostCell(canvas: Canvas, left: Float, top: Float, size: Float, colorIndex: Int) {
        val color = if (colorIndex == GameEngine.CYAN) accentColor else secondaryColor
        val radius = size * LuminesVisualTheme.TILE_CORNER_RATIO
        rect.set(left, top, left + size, top + size)
        fill.color = withAlpha(color, 0.12f)
        canvas.drawRoundRect(rect, radius, radius, fill)
        stroke.color = withAlpha(color, 0.66f)
        stroke.strokeWidth = max(1f, cellSize * 0.015f)
        canvas.drawRoundRect(rect, radius, radius, stroke)
        stroke.color = withAlpha(WHITE, 0.34f)
        stroke.strokeWidth = max(0.7f, cellSize * 0.008f)
        rect.inset(cellSize * 0.035f, cellSize * 0.035f)
        canvas.drawRoundRect(rect, radius * 0.72f, radius * 0.72f, stroke)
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
                drawGhostCell(canvas, left, top, size, piece.colors[dy * 2 + dx])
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
        val gapInCell = cellSize * (1f - LuminesVisualTheme.TILE_FILL_RATIO) * 0.5f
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
        visibleMarkedSquares.clear()
        var newlyMarked = 0
        for (mark in marks) {
            val key = (mark.x shl 8) or (mark.y shl 1) or mark.color
            visibleMarkedSquares.add(key)
            if (key !in observedMarkedSquares) newlyMarked++
        }
        observedMarkedSquares.retainAll(visibleMarkedSquares)
        observedMarkedSquares.addAll(visibleMarkedSquares)
        if (newlyMarked > 0) background.onSquaresMarked(newlyMarked, now)
        if (marks.isEmpty()) return
        val gap = cellSize * (1f - LuminesVisualTheme.TILE_FILL_RATIO) * 0.5f
        val beatPhase = (engine.sweepProgress * 0.5f) % 1f
        val pulse = if (reduceMotion) 0.88f else 0.72f + 0.28f * (0.5f + 0.5f * kotlin.math.cos(beatPhase * Math.PI * 2.0).toFloat())
        for (mark in marks) {
            val left = boardLeft + mark.x * cellSize + gap * 0.8f
            val top = boardTop + mark.y * cellSize + gap * 0.8f
            val right = boardLeft + (mark.x + 2) * cellSize - gap * 0.8f
            val bottom = boardTop + (mark.y + 2) * cellSize - gap * 0.8f

            fill.color = withAlpha(GOLD, 0.11f * pulse)
            rect.set(left + cellSize * 0.05f, top + cellSize * 0.05f, right - cellSize * 0.05f, bottom - cellSize * 0.05f)
            canvas.drawRoundRect(rect, cellSize * 0.16f, cellSize * 0.16f, fill)

            rect.set(left, top, right, bottom)
            stroke.color = withAlpha(GOLD, 0.15f * pulse)
            stroke.strokeWidth = max(4f, cellSize * 0.13f)
            canvas.drawRoundRect(rect, cellSize * 0.14f, cellSize * 0.14f, stroke)

            stroke.color = withAlpha(GOLD, 0.96f * pulse)
            stroke.strokeWidth = max(1.7f, cellSize * 0.036f)
            canvas.drawRoundRect(rect, cellSize * 0.13f, cellSize * 0.13f, stroke)

            stroke.color = withAlpha(WHITE, 0.88f * pulse)
            stroke.strokeWidth = max(0.9f, cellSize * 0.012f)
            rect.inset(cellSize * 0.045f, cellSize * 0.045f)
            canvas.drawRoundRect(rect, cellSize * 0.1f, cellSize * 0.1f, stroke)

            val cx = (left + right) * 0.5f
            val cy = (top + bottom) * 0.5f
            val rayX = cellSize * 0.12f
            val rayY = cellSize * 0.16f
            markPath.reset()
            markPath.moveTo(cx, cy - rayY)
            markPath.lineTo(cx + rayX * 0.40f, cy - rayX * 0.40f)
            markPath.lineTo(cx + rayX, cy)
            markPath.lineTo(cx + rayX * 0.40f, cy + rayX * 0.40f)
            markPath.lineTo(cx, cy + rayY)
            markPath.lineTo(cx - rayX * 0.40f, cy + rayX * 0.40f)
            markPath.lineTo(cx - rayX, cy)
            markPath.lineTo(cx - rayX * 0.40f, cy - rayX * 0.40f)
            markPath.close()
            fill.color = withAlpha(GOLD, 0.72f * pulse)
            canvas.drawCircle(cx, cy, cellSize * 0.15f, fill)
            fill.color = withAlpha(WHITE, 0.98f * pulse)
            canvas.drawPath(markPath, fill)
        }
    }

    private fun drawSweepBeam(canvas: Canvas) {
        val progress = engine.sweepProgress.coerceIn(0f, GameEngine.COLUMNS.toFloat())
        val scanX = boardLeft + progress * cellSize
        val beatPhase = (engine.sweepProgress * 0.5f) % 1f
        val pulse = if (reduceMotion) 0.45f else 0.5f + 0.5f * kotlin.math.cos(beatPhase * Math.PI * 2.0).toFloat()
        fill.color = withAlpha(accentColor, 0.022f + pulse * 0.018f)
        canvas.drawRect(scanX - cellSize * 1.12f, boardTop, scanX - cellSize * 0.26f, boardBottom, fill)
        fill.color = withAlpha(accentColor, 0.06f + pulse * 0.025f)
        canvas.drawRect(scanX - cellSize * 0.27f, boardTop, scanX - cellSize * 0.10f, boardBottom, fill)
        fill.color = withAlpha(accentColor, 0.11f + pulse * 0.06f)
        canvas.drawRect(scanX - cellSize * 0.11f, boardTop, scanX + cellSize * 0.11f, boardBottom, fill)
        fill.color = withAlpha(accentColor, 0.26f + pulse * 0.10f)
        canvas.drawRect(scanX - cellSize * 0.045f, boardTop, scanX + cellSize * 0.045f, boardBottom, fill)
        fill.color = withAlpha(WHITE, 0.90f)
        canvas.drawRect(scanX - max(1.2f, cellSize * 0.012f), boardTop, scanX + max(1.2f, cellSize * 0.012f), boardBottom, fill)
        fill.color = withAlpha(accentColor, 0.10f + pulse * 0.04f)
        canvas.drawCircle(scanX, boardTop, cellSize * 0.24f, fill)
        canvas.drawCircle(scanX, boardBottom, cellSize * 0.24f, fill)
        fill.color = withAlpha(accentColor, 0.88f)
        canvas.drawCircle(scanX, boardTop, cellSize * 0.10f, fill)
        canvas.drawCircle(scanX, boardBottom, cellSize * 0.10f, fill)
        fill.color = withAlpha(WHITE, 0.96f)
        canvas.drawCircle(scanX, boardTop, cellSize * 0.045f, fill)
        canvas.drawCircle(scanX, boardBottom, cellSize * 0.045f, fill)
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
        val meterY = boardBottom + cellSize * 0.045f
        val meterHeight = max(2f, cellSize * 0.026f)
        fill.color = LuminesVisualTheme.SWEEP_TRACK
        rect.set(boardLeft, meterY, boardRight, meterY + meterHeight)
        canvas.drawRoundRect(rect, meterHeight, meterHeight, fill)
        fill.color = secondaryColor
        rect.set(boardLeft, meterY, boardLeft + cellSize * progress, meterY + meterHeight)
        canvas.drawRoundRect(rect, meterHeight, meterHeight, fill)
        fill.color = withAlpha(WHITE, 0.72f)
        canvas.drawCircle(boardLeft + cellSize * progress, meterY + meterHeight * 0.5f, meterHeight * 1.4f, fill)
        stroke.color = LuminesVisualTheme.SWEEP_TICK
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
        val statusY = height * 0.972f
        val combo = if (engine.comboStreak > 0) "    •    COMBO ×" + engine.comboStreak else ""
        val status = "LEVEL " + engine.level + "    •    SWEEP " + (engine.completedSweeps + 1) + "    •    " + engine.bpm + " BPM" + combo
        val fontSize = height * 0.014f
        textPaint.textSize = fontSize
        textPaint.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        val textWidth = textPaint.measureText(status)
        val center = width * 0.5f
        val sideGap = height * 0.035f
        val lineY = statusY - height * 0.006f
        footerLinePaint.strokeWidth = max(1f, height * 0.0016f)
        footerLinePaint.color = withAlpha(accentColor, 0.10f)
        canvas.drawLine(width * 0.08f, lineY, center - textWidth * 0.5f - sideGap, lineY, footerLinePaint)
        canvas.drawLine(center + textWidth * 0.5f + sideGap, lineY, width * 0.92f, lineY, footerLinePaint)
        footerLinePaint.strokeWidth = max(1f, height * 0.0022f)
        footerLinePaint.color = withAlpha(accentColor, 0.30f)
        canvas.drawLine(width * 0.36f, lineY, center - textWidth * 0.5f - sideGap, lineY, footerLinePaint)
        canvas.drawLine(center + textWidth * 0.5f + sideGap, lineY, width * 0.64f, lineY, footerLinePaint)
        drawText(canvas, status, center, statusY, fontSize, MUTED, Paint.Align.CENTER, true)
    }

    private fun drawSmallCell(canvas: Canvas, left: Float, top: Float, size: Float, color: Int) {
        drawCell(canvas, left, top, size, color)
    }

    private fun drawMark(canvas: Canvas, left: Float, top: Float, size: Float) {
        val gap = size * 0.04f
        val tile = (size - gap) * 0.5f
        val colors = intArrayOf(LuminesVisualTheme.ORANGE, LuminesVisualTheme.TILE_WHITE, LuminesVisualTheme.TILE_WHITE, LuminesVisualTheme.ORANGE)
        for (index in colors.indices) {
            val x = left + (index % 2) * (tile + gap)
            val y = top + (index / 2) * (tile + gap)
            fill.color = colors[index]
            rect.set(x, y, x + tile, y + tile)
            canvas.drawRoundRect(rect, size * 0.012f, size * 0.012f, fill)
        }
    }

    private fun drawPauseOverlay(canvas: Canvas, now: Long) {
        drawOverlayScrim(canvas)
        val card = centerCard(width * 0.44f, height * 0.66f)
        drawPanel(canvas, card, now, LuminesVisualTheme.PANEL_BORDER)
        drawText(canvas, "PAUSED", width * 0.5f, card.top + card.height() * 0.22f, height * 0.043f, WHITE, Paint.Align.CENTER, true)

        val scoreX = width * 0.405f
        val bestX = width * 0.595f
        val labelY = card.top + card.height() * 0.37f
        val valueY = card.top + card.height() * 0.47f
        drawText(canvas, "SCORE", scoreX, labelY, height * 0.012f, MUTED, Paint.Align.CENTER, true)
        drawText(canvas, engine.score.toString().padStart(6, '0'), scoreX, valueY, height * 0.026f, WHITE, Paint.Align.CENTER, true)
        drawText(canvas, "BEST", bestX, labelY, height * 0.012f, MUTED, Paint.Align.CENTER, true)
        drawText(canvas, engine.best.toString().padStart(6, '0'), bestX, valueY, height * 0.026f, WHITE, Paint.Align.CENTER, true)

        val buttonWidth = card.width() * 0.62f
        val buttonHeight = height * 0.075f
        drawButton(canvas, resumeHit, width * 0.5f, card.top + card.height() * 0.59f, buttonWidth, buttonHeight, "RESUME", accentColor, true, now)
        drawButton(canvas, pauseSettingsHit, width * 0.5f, card.top + card.height() * 0.74f, buttonWidth, buttonHeight, "SETTINGS", PANEL_LIGHT, false, now)
        drawButton(canvas, restartHit, width * 0.5f, card.top + card.height() * 0.89f, buttonWidth, buttonHeight, "RESTART", PANEL_LIGHT, false, now)
    }

    private fun drawRestartConfirmation(canvas: Canvas, now: Long) {
        drawOverlayScrim(canvas)
        val card = centerCard(width * 0.40f, height * 0.40f)
        drawPanel(canvas, card, now, LuminesVisualTheme.PANEL_BORDER)
        drawText(canvas, "RESTART RUN?", width * 0.5f, card.top + card.height() * 0.27f, height * 0.034f, WHITE, Paint.Align.CENTER, true)
        drawText(canvas, "Your score and board will be lost.", width * 0.5f, card.top + card.height() * 0.40f, height * 0.016f, MUTED, Paint.Align.CENTER, false)
        val buttonWidth = card.width() * 0.68f
        val buttonHeight = height * 0.072f
        drawButton(canvas, restartConfirmCancelHit, width * 0.5f, card.top + card.height() * 0.61f, buttonWidth, buttonHeight, "CANCEL", PANEL_LIGHT, false, now)
        drawButton(canvas, restartConfirmHit, width * 0.5f, card.top + card.height() * 0.83f, buttonWidth, buttonHeight, "RESTART", PANEL_LIGHT, false, now)
    }

    private fun drawGameOverOverlay(canvas: Canvas, now: Long) {
        drawOverlayScrim(canvas)
        val card = centerCard(width * 0.50f, height * 0.70f)
        drawPanel(canvas, card, now)
        val logoSize = height * 0.075f
        drawMark(canvas, width * 0.5f - logoSize * 0.5f, card.top + card.height() * 0.10f, logoSize)
        drawText(canvas, "GAME OVER", width * 0.5f, card.top + card.height() * 0.39f, height * 0.044f, WHITE, Paint.Align.CENTER, true)
        drawText(canvas, "SCORE  " + engine.score.toString().padStart(6, '0'), width * 0.5f, card.top + card.height() * 0.51f, height * 0.021f, accentColor, Paint.Align.CENTER, true)
        drawText(canvas, "BEST  " + engine.best.toString().padStart(6, '0') + "    ·    " + engine.squaresCleared + " SQUARES CLEARED", width * 0.5f, card.top + card.height() * 0.60f, height * 0.015f, MUTED, Paint.Align.CENTER, true)
        drawButton(canvas, startHit, width * 0.5f, card.top + card.height() * 0.79f, card.width() * 0.55f, height * 0.095f, "PLAY AGAIN", accentColor, true, now)
    }

    private fun drawSettingsOverlay(canvas: Canvas, now: Long) {
        drawOverlayScrim(canvas)
        val card = centerCard(width * 0.57f, height * 0.96f)
        drawPanel(canvas, card, now)
        drawText(canvas, "SETTINGS", width * 0.5f, card.top + card.height() * 0.105f, height * 0.040f, WHITE, Paint.Align.CENTER, true)
        drawText(canvas, "AUDIO  ·  DISPLAY", width * 0.5f, card.top + card.height() * 0.17f, height * 0.013f, MUTED, Paint.Align.CENTER, true)

        val labelX = card.left + card.width() * 0.13f
        val toggleCenterX = card.left + card.width() * 0.83f
        val sliderLeft = card.left + card.width() * 0.13f
        val sliderRight = card.right - card.width() * 0.13f
        val statusX = card.left + card.width() * 0.70f

        val musicY = card.top + card.height() * 0.26f
        drawText(canvas, "MUSIC", labelX, musicY + height * 0.006f, height * 0.019f, WHITE, Paint.Align.LEFT, true)
        drawToggle(canvas, musicToggleHit, toggleCenterX, musicY, musicEnabled, accentColor)
        musicToggleHit.set(card.left + card.width() * 0.10f, musicY - height * 0.05f, card.right - card.width() * 0.10f, musicY + height * 0.05f)
        drawText(canvas, if (musicEnabled) "ON" else "OFF", statusX, musicY + height * 0.006f, height * 0.012f, if (musicEnabled) accentColor else MUTED, Paint.Align.RIGHT, true)
        drawText(canvas, "D MINOR FOCUS  ·  SOURCE TEMPO", labelX, card.top + card.height() * 0.315f, height * 0.0125f, MUTED, Paint.Align.LEFT, false)
        val musicVolumeLabelY = card.top + card.height() * 0.375f
        drawText(canvas, "MUSIC VOLUME", labelX, musicVolumeLabelY, height * 0.015f, WHITE, Paint.Align.LEFT, true)
        drawText(canvas, (musicVolume * 100f).toInt().toString() + "%", card.right - card.width() * 0.13f, musicVolumeLabelY, height * 0.015f, accentColor, Paint.Align.RIGHT, true)
        drawVolumeSlider(canvas, musicVolumeHit, musicVolumeTrack, sliderLeft, sliderRight, card.top + card.height() * 0.425f, musicVolume, accentColor)

        val effectsY = card.top + card.height() * 0.525f
        drawText(canvas, "SOUND EFFECTS", labelX, effectsY + height * 0.006f, height * 0.019f, WHITE, Paint.Align.LEFT, true)
        drawToggle(canvas, sfxToggleHit, toggleCenterX, effectsY, sfxEnabled, accentColor)
        sfxToggleHit.set(card.left + card.width() * 0.10f, effectsY - height * 0.05f, card.right - card.width() * 0.10f, effectsY + height * 0.05f)
        drawText(canvas, if (sfxEnabled) "ON" else "OFF", statusX, effectsY + height * 0.006f, height * 0.012f, if (sfxEnabled) accentColor else MUTED, Paint.Align.RIGHT, true)
        val effectsVolumeLabelY = card.top + card.height() * 0.625f
        drawText(canvas, "EFFECTS VOLUME", labelX, effectsVolumeLabelY, height * 0.015f, WHITE, Paint.Align.LEFT, true)
        drawText(canvas, (sfxVolume * 100f).toInt().toString() + "%", card.right - card.width() * 0.13f, effectsVolumeLabelY, height * 0.015f, accentColor, Paint.Align.RIGHT, true)
        drawVolumeSlider(canvas, volumeHit, volumeTrack, sliderLeft, sliderRight, card.top + card.height() * 0.675f, sfxVolume, accentColor)

        val motionY = card.top + card.height() * 0.77f
        drawText(canvas, "REDUCE MOTION", labelX, motionY + height * 0.006f, height * 0.019f, WHITE, Paint.Align.LEFT, true)
        drawText(canvas, "CALMER VISUAL EFFECTS", labelX, motionY + height * 0.03f, height * 0.011f, MUTED, Paint.Align.LEFT, false)
        drawToggle(canvas, motionToggleHit, toggleCenterX, motionY, reduceMotion, secondaryColor)
        motionToggleHit.set(card.left + card.width() * 0.10f, motionY - height * 0.05f, card.right - card.width() * 0.10f, motionY + height * 0.05f)
        drawButton(canvas, settingsTutorialHit, width * 0.5f, card.top + card.height() * 0.875f, card.width() * 0.48f, height * 0.060f, "HOW TO PLAY", PANEL_LIGHT, false, now)
        drawButton(canvas, settingsDoneHit, width * 0.5f, card.top + card.height() * 0.96f, card.width() * 0.43f, height * 0.064f, "DONE", accentColor, true, now)
    }

    private fun drawVolumeSlider(
        canvas: Canvas,
        hit: RectF,
        track: RectF,
        left: Float,
        right: Float,
        y: Float,
        value: Float,
        accent: Int,
    ) {
        hit.set(left, y - height * 0.045f, right, y + height * 0.045f)
        track.set(left, y - height * 0.006f, right, y + height * 0.006f)
        fill.color = LuminesVisualTheme.SWEEP_TRACK
        canvas.drawRoundRect(track, height * 0.01f, height * 0.01f, fill)
        fill.color = accent
        rect.set(track.left, track.top, track.left + track.width() * value, track.bottom)
        canvas.drawRoundRect(rect, height * 0.01f, height * 0.01f, fill)
        fill.color = WHITE
        canvas.drawCircle(left + track.width() * value, y, height * 0.022f, fill)
        fill.color = accent
        canvas.drawCircle(left + track.width() * value, y, height * 0.011f, fill)
    }

    private fun drawTutorialOverlay(canvas: Canvas, now: Long) {
        drawOverlayScrim(canvas)
        drawText(canvas, "TOUCH CONTROLS", width * 0.5f, height * 0.20f, height * 0.039f, WHITE, Paint.Align.CENTER, true)
        drawText(canvas, "Build matching 2×2 squares. The sweep clears them.", width * 0.5f, height * 0.285f, height * 0.017f, MUTED, Paint.Align.CENTER, false)

        val rows = listOf(
            "DRAG LEFT / RIGHT" to "MOVE BLOCK",
            "TAP LEFT / RIGHT" to "TURN BLOCK",
            "SWIPE UP" to "TURN BLOCK",
            "SWIPE DOWN" to "HARD DROP",
            "TWO FINGERS" to "SWAP COLORS",
        )
        val left = width * 0.32f
        val right = width * 0.68f
        rows.forEachIndexed { index, row ->
            val y = height * (0.39f + index * 0.075f)
            drawText(canvas, row.first, left, y, height * 0.016f, accentColor, Paint.Align.LEFT, true)
            drawText(canvas, row.second, right, y, height * 0.016f, WHITE, Paint.Align.RIGHT, true)
        }
        drawButton(canvas, tutorialBackHit, width * 0.5f, height * 0.86f, width * 0.25f, height * 0.075f, "BACK TO SETTINGS", PANEL_LIGHT, false, now)
    }

    private fun drawOverlayScrim(canvas: Canvas) {
        fill.color = LuminesVisualTheme.OVERLAY_SCRIM
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
    }

    private fun centerCard(cardWidth: Float, cardHeight: Float): RectF =
        RectF((width - cardWidth) * 0.5f, (height - cardHeight) * 0.5f, (width + cardWidth) * 0.5f, (height + cardHeight) * 0.5f)

    private fun drawPanel(canvas: Canvas, panel: RectF, now: Long, borderColor: Int = LuminesVisualTheme.PANEL_BORDER) {
        fill.color = PANEL
        canvas.drawRoundRect(panel, height * 0.018f, height * 0.018f, fill)
        stroke.color = borderColor
        stroke.strokeWidth = max(1f, height * 0.0012f)
        canvas.drawRoundRect(panel, height * 0.018f, height * 0.018f, stroke)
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
        pulseOverride: Float? = null,
    ) {
        hit.set(cx - buttonWidth * 0.5f, cy - buttonHeight * 0.5f, cx + buttonWidth * 0.5f, cy + buttonHeight * 0.5f)
        val pulse = if (reduceMotion) 0f else pulseOverride ?: (0.5f + 0.5f * sin(now * 0.002).toFloat())
        val scale = 1f + if (primary) pulse * 0.004f else 0f
        canvas.save()
        canvas.scale(scale, scale, cx, cy)
        if (primary && pulseOverride != null) {
            rect.set(hit.left - height * 0.009f, hit.top - height * 0.009f, hit.right + height * 0.009f, hit.bottom + height * 0.009f)
            fill.color = withAlpha(accent, 0.025f + pulse * 0.055f)
            canvas.drawRoundRect(rect, buttonHeight * 0.16f, buttonHeight * 0.16f, fill)
        }
        rect.set(hit)
        fill.color = if (primary) accent else PANEL_LIGHT
        canvas.drawRoundRect(rect, buttonHeight * 0.14f, buttonHeight * 0.14f, fill)
        stroke.color = if (primary) withAlpha(WHITE, 0.12f + pulse * 0.10f) else LuminesVisualTheme.PANEL_BORDER
        stroke.strokeWidth = max(0.8f, height * 0.001f)
        canvas.drawRoundRect(rect, buttonHeight * 0.14f, buttonHeight * 0.14f, stroke)
        drawText(canvas, label, cx, cy + height * 0.006f, height * 0.019f, if (primary) LuminesVisualTheme.PRIMARY_BUTTON_TEXT else WHITE, Paint.Align.CENTER, true)
        canvas.restore()
    }

    private fun drawToggle(canvas: Canvas, hit: RectF, cx: Float, cy: Float, on: Boolean, accent: Int) {
        val width = height * 0.092f
        val heightOf = height * 0.049f
        hit.set(cx - width * 0.5f, cy - heightOf * 0.5f, cx + width * 0.5f, cy + heightOf * 0.5f)
        rect.set(hit)
        fill.color = if (on) withAlpha(accent, 0.72f) else LuminesVisualTheme.TOGGLE_OFF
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
        val color = if (toastText.startsWith("LEVEL ")) accentColor else GOLD
        drawText(canvas, toastText, width * 0.5f, y, height * 0.022f * pop, withAlpha(color, alpha), Paint.Align.CENTER, true)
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
        tabular: Boolean = false,
    ) {
        textPaint.textSize = size
        textPaint.color = color
        textPaint.textAlign = align
        textPaint.typeface = Typeface.create(if (tabular) "sans-serif-monospace" else "sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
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
                spawnBurst(centerX, centerY, if (event.colors.firstOrNull() == GameEngine.PINK) secondaryColor else accentColor, if (event.value == 1) 8 else 3, if (event.value == 1) 1.35f else 0.62f)
                if (event.value == 0) shake = min(1f, shake + 0.025f)
                invalidate()
            }
            GameEngine.EventType.CLEARED -> {
                audio.play(GameAudio.Cue.CLEAR)
                calculateBoardGeometry()
                var centerX = 0f
                var centerY = 0f
                for (cell in event.cells) {
                    centerX += (cell.x + 0.5f) / GameEngine.COLUMNS
                    centerY += (cell.y + 0.5f) / GameEngine.ROWS
                }
                if (event.cells.isNotEmpty()) {
                    centerX /= event.cells.size
                    centerY /= event.cells.size
                    centerX = (boardLeft + centerX * boardRight.minus(boardLeft)) / width.coerceAtLeast(1)
                    centerY = (boardTop + centerY * boardBottom.minus(boardTop)) / height.coerceAtLeast(1)
                } else {
                    centerX = 0.5f
                    centerY = 0.5f
                }
                background.onSquareCleared(event.value, now, centerX, centerY)
                for (cell in event.cells) {
                    val cx = boardLeft + (cell.x + 0.5f) * cellSize
                    val cy = boardTop + (cell.y + 0.5f) * cellSize
                    spawnBurst(cx, cy, if (cell.color == GameEngine.PINK) secondaryColor else accentColor, 5)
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
                    background.onCombo(event.combo, event.value, now)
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
                pressedHeaderControl = when {
                    !settingsOpen && headerSettingsHit.contains(event.x, event.y) -> 1
                    !settingsOpen && headerPauseHit.contains(event.x, event.y) -> 2
                    else -> 0
                }
                downAtMillis = SystemClock.uptimeMillis()
                maxTravel = 0f
                gestureAxis = GestureAxis.UNDECIDED
                verticalActionTaken = false

                if (settingsOpen) {
                    axisLockDistance = max(touchSlop * 1.6f, cellSize * 0.32f)
                    draggingMusicVolume = !tutorialOpen && musicVolumeHit.contains(downX, downY)
                    sliderDragging = !tutorialOpen && (draggingMusicVolume || volumeHit.contains(downX, downY))
                    if (sliderDragging) setVolumeFromX(downX, draggingMusicVolume)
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
                if (pressedHeaderControl != 0 && !headerSettingsHit.contains(event.x, event.y) && !headerPauseHit.contains(event.x, event.y)) {
                    pressedHeaderControl = 0
                    invalidate()
                }
                if (settingsOpen && sliderDragging) {
                    setVolumeFromX(event.x, draggingMusicVolume)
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
                    if (wasSlider) setVolumeFromX(event.x, draggingMusicVolume)
                    sliderDragging = false
                    draggingMusicVolume = false
                    val tap = maxTravel < axisLockDistance && now - downAtMillis < 700L
                    if (tap && !wasSlider) {
                        if (tutorialOpen) handleTutorialTap(event.x, event.y, now)
                        else handleSettingsTap(event.x, event.y, now)
                    }
                    if (wasSlider) audio.play(GameAudio.Cue.UI)
                    pointerDown = false
                    pressedHeaderControl = 0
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
                pressedHeaderControl = 0

                if (restartConfirmOpen) {
                    if (tap) handleRestartConfirmationTap(event.x, event.y, now)
                    multiTouch = false
                    activeGesture = false
                    pauseGesture = false
                    invalidate()
                    return true
                }

                if (engine.mode == GameEngine.Mode.INTRO) {
                    if (tap && titleSettingsHit.contains(event.x, event.y)) openSettings(now)
                    else if (tap && startHit.contains(event.x, event.y)) perform(GameAction.START, now)
                } else if (tap && headerSettingsHit.contains(event.x, event.y)) {
                    openSettings(now)
                } else if (tap && (hadPauseGesture || headerPauseHit.contains(event.x, event.y))) {
                    if (engine.mode == GameEngine.Mode.PLAYING) perform(GameAction.PAUSE, now)
                    else if (engine.mode == GameEngine.Mode.PAUSED) perform(GameAction.RESUME, now)
                } else {
                    when (engine.mode) {
                        GameEngine.Mode.INTRO -> Unit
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
                draggingMusicVolume = false
                invalidate()
                return true
            }
        }
        return true
    }

    private fun handleSettingsTap(x: Float, y: Float, now: Long) {
        when {
            musicToggleHit.contains(x, y) -> setMusicEnabled(!musicEnabled)
            sfxToggleHit.contains(x, y) -> setSfxEnabled(!sfxEnabled)
            motionToggleHit.contains(x, y) -> {
                reduceMotion = !reduceMotion
                preferences.edit().putBoolean("reduce_motion", reduceMotion).apply()
                if (reduceMotion) particles.clear()
                audio.play(GameAudio.Cue.UI)
            }
            settingsTutorialHit.contains(x, y) -> {
                tutorialOpen = true
                audio.play(GameAudio.Cue.UI)
                invalidate()
            }
            settingsDoneHit.contains(x, y) -> closeSettings(now)
        }
    }

    private fun handleTutorialTap(x: Float, y: Float, now: Long) {
        if (tutorialBackHit.contains(x, y)) {
            tutorialOpen = false
            audio.play(GameAudio.Cue.UI)
            invalidate()
        }
    }

    private fun handleRestartConfirmationTap(x: Float, y: Float, now: Long) {
        when {
            restartConfirmCancelHit.contains(x, y) -> {
                restartConfirmOpen = false
                audio.play(GameAudio.Cue.UI)
            }
            restartConfirmHit.contains(x, y) -> perform(GameAction.START, now)
            else -> restartConfirmOpen = false
        }
    }

    private fun handlePauseTap(x: Float, y: Float, now: Long, tap: Boolean) {
        if (!tap) return
        when {
            resumeHit.contains(x, y) -> perform(GameAction.RESUME, now)
            pauseSettingsHit.contains(x, y) -> openSettings(now)
            restartHit.contains(x, y) -> {
                restartConfirmOpen = true
                audio.play(GameAudio.Cue.UI)
                invalidate()
            }
        }
    }

    private fun setSfxEnabled(enabled: Boolean) {
        sfxEnabled = enabled
        audio.setEnabled(enabled)
        preferences.edit().putBoolean("sfx_enabled", enabled).apply()
        audio.play(GameAudio.Cue.UI)
        invalidate()
    }

    private fun setMusicEnabled(enabled: Boolean) {
        musicEnabled = enabled
        music.setEnabled(enabled)
        preferences.edit().putBoolean("music_enabled", enabled).apply()
        audio.play(GameAudio.Cue.UI)
        invalidate()
    }

    private fun setVolumeFromX(x: Float, musicSlider: Boolean) {
        val track = if (musicSlider) musicVolumeTrack else volumeTrack
        if (track.width() <= 0f) return
        val next = ((x - track.left) / track.width()).coerceIn(0f, 1f)
        val current = if (musicSlider) musicVolume else sfxVolume
        if (abs(next - current) < 0.006f) return
        if (musicSlider) {
            musicVolume = next
            music.setVolume(next)
            preferences.edit().putFloat("music_volume", next).apply()
        } else {
            sfxVolume = next
            audio.setVolume(next)
            preferences.edit().putFloat("sfx_volume", next).apply()
        }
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
        tutorialOpen = false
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
                tutorialOpen = false
                restartConfirmOpen = false
                resumeAfterSettings = false
                particles.clear()
                toastText = ""
                toastStartedAt = 0L
                clearFlashAt = 0L
                scorePopAt = 0L
                applyPalette(LuminesVisualTheme.STARTING_PALETTE)
                observedLevel = 1
                background.onNewRun(nowMillis)
                engine.start(nowMillis)
            }
        }
    }

    fun pauseForLifecycle() {
        lifecyclePausedMusic = true
        music.setPlaying(false)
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
        lifecyclePausedMusic = false
        if (lifecyclePausedGame) {
            lifecyclePausedGame = false
            perform(GameAction.RESUME, SystemClock.uptimeMillis())
            invalidate()
        }
        val screenAllowsMusic = engine.mode == GameEngine.Mode.INTRO || engine.mode == GameEngine.Mode.PLAYING
        music.setPlaying(screenAllowsMusic)
    }

    override fun onDetachedFromWindow() {
        audio.release()
        music.release()
        super.onDetachedFromWindow()
    }
}
