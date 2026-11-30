package com.classicfoo.lumines

import android.annotation.TargetApi
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.view.View
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.roundToInt

internal enum class BackgroundQuality(val resolutionScale: Float, val ribbonCount: Int) {
    LOW(0.35f, 3),
    MEDIUM(0.50f, 5),
    HIGH(0.75f, 6),
}

internal data class ProceduralBackgroundTheme(
    val base: Int,
    val deep: Int,
    val orange: Int,
    val amber: Int,
    val cream: Int,
    val white: Int,
    val orangeHighlight: Int,
    val creamHighlight: Int,
    val ribbonCount: Int = 6,
    val motionSpeed: Float = 1f,
    val distortion: Float = 1f,
    val glow: Float = 1f,
    val beatResponse: Float = 0.12f,
    val gameplayResponse: Float = 1f,
)

internal class ProceduralBackgroundFrame {
    var timeSeconds = 0f
    var beatPhase = 0f
    var beatIntensity = 0f
    var markIntensity = 0f
    var clearIntensity = 0f
    var clearOriginX = 0.5f
    var clearOriginY = 0.5f
    var clearAgeSeconds = 0f
    var comboIntensity = 0f
    var levelTint = 0f
    var levelPulse = 0f
    var motionScale = 1f
}

/** A skin owns its procedural renderer, so future backgrounds can replace ribbons independently. */
internal interface ProceduralBackgroundSkin {
    fun onSurfaceChanged(width: Int, height: Int, quality: BackgroundQuality)
    fun draw(canvas: Canvas, frame: ProceduralBackgroundFrame, quality: BackgroundQuality)
    fun release()
}

internal class ProceduralBackgroundView(context: Context) : View(context) {
    private var quality = BackgroundQuality.MEDIUM
    private var skin: ProceduralBackgroundSkin = RibbonBackgroundSkin(LuminesVisualTheme.STARTING_PALETTE)
    private val frame = ProceduralBackgroundFrame()
    private var beatPhase = 0f
    private var bpm = GameEngine.START_BPM
    private var isPlaying = false
    private var isPaused = false
    private var reduceMotion = false
    private var renderingEnabled = true
    private var lastBackgroundInvalidationMillis = 0L
    private var clearAtMillis = 0L
    private var clearStrength = 0f
    private var markAtMillis = 0L
    private var markStrength = 0f
    private var clearOriginX = 0.5f
    private var clearOriginY = 0.5f
    private var comboAtMillis = 0L
    private var comboStrength = 0f
    private var levelAtMillis = 0L
    private var level = 1
    private var levelFromTint = 0f
    private var levelToTint = 0f

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
        isClickable = false
        isFocusable = false
        pivotX = 0f
        pivotY = 0f
    }

    /** Quality is adjustable by the host or a future settings screen without changing the skin. */
    fun setQuality(value: BackgroundQuality) {
        if (quality == value) return
        quality = value
        requestLayout()
    }

    fun setSkin(value: ProceduralBackgroundSkin) {
        if (skin === value) return
        skin.release()
        skin = value
        if (width > 0 && height > 0) skin.onSurfaceChanged(width, height, quality)
        invalidate()
    }

    fun setTheme(palette: LuminesColorTheme) {
        setSkin(RibbonBackgroundSkin(palette))
    }

    fun updateGameState(
        nowMillis: Long,
        currentBeatPhase: Float,
        currentBpm: Int,
        playing: Boolean,
        paused: Boolean,
        motionReduced: Boolean,
    ) {
        val stateChanged = isPlaying != playing || isPaused != paused || reduceMotion != motionReduced
        beatPhase = currentBeatPhase.coerceIn(0f, 0.9999f)
        bpm = currentBpm.coerceAtLeast(1)
        isPlaying = playing
        isPaused = paused
        reduceMotion = motionReduced

        val delta = if (isPlaying && !isPaused && !reduceMotion) beatPhase else 0f
        frame.timeSeconds = (nowMillis % 3_600_000L) * 0.001f
        frame.beatPhase = beatPhase
        frame.beatIntensity = if (isPlaying && !isPaused && !reduceMotion) exp(-delta * 6.4f) else 0f
        frame.markIntensity = pulse(markAtMillis, markStrength, nowMillis, LuminesVisualTheme.MARK_PULSE_DECAY_MS)
        frame.clearIntensity = pulse(clearAtMillis, clearStrength, nowMillis, LuminesVisualTheme.CLEAR_PULSE_DECAY_MS)
        frame.clearOriginX = clearOriginX
        frame.clearOriginY = clearOriginY
        frame.clearAgeSeconds = if (clearAtMillis <= 0L) 1f else (nowMillis - clearAtMillis).coerceAtLeast(0L) * 0.001f
        frame.comboIntensity = pulse(comboAtMillis, comboStrength, nowMillis, LuminesVisualTheme.COMBO_PULSE_DECAY_MS)
        frame.levelTint = levelTint(nowMillis)
        frame.levelPulse = pulse(levelAtMillis, 0.30f, nowMillis, LuminesVisualTheme.LEVEL_PULSE_DECAY_MS)
        frame.motionScale = when {
            reduceMotion -> 0f
            isPaused -> 0.24f
            else -> 1f
        }

        val backgroundFrameDue = nowMillis - lastBackgroundInvalidationMillis >=
            LuminesVisualTheme.BACKGROUND_FRAME_INTERVAL_MS
        if (renderingEnabled && (stateChanged || (!reduceMotion && backgroundFrameDue))) {
            lastBackgroundInvalidationMillis = nowMillis
            invalidate()
        }
    }

    fun onSquareCleared(squareCount: Int, nowMillis: Long, originX: Float, originY: Float) {
        clearAtMillis = nowMillis
        clearStrength = (0.24f + max(0, squareCount - 1) * 0.09f).coerceAtMost(0.55f)
        clearOriginX = originX.coerceIn(0f, 1f)
        clearOriginY = originY.coerceIn(0f, 1f)
        updateGameState(nowMillis, beatPhase, bpm, isPlaying, isPaused, reduceMotion)
    }

    fun onSquaresMarked(squareCount: Int, nowMillis: Long) {
        markAtMillis = nowMillis
        markStrength = (0.12f + max(0, squareCount - 1) * 0.035f).coerceAtMost(0.28f)
        updateGameState(nowMillis, beatPhase, bpm, isPlaying, isPaused, reduceMotion)
    }

    fun onNewRun(nowMillis: Long) {
        val currentTint = levelTint(nowMillis)
        clearAtMillis = 0L
        clearStrength = 0f
        markAtMillis = 0L
        markStrength = 0f
        clearOriginX = 0.5f
        clearOriginY = 0.5f
        comboAtMillis = 0L
        comboStrength = 0f
        level = 1
        levelFromTint = currentTint
        levelToTint = 0f
        levelAtMillis = nowMillis
        frame.levelTint = if (reduceMotion) 0f else currentTint
        frame.levelPulse = 0f
        updateGameState(nowMillis, beatPhase, bpm, isPlaying, isPaused, reduceMotion)
        if (renderingEnabled) invalidate()
    }

    fun onCombo(combo: Int, squares: Int, nowMillis: Long) {
        comboAtMillis = nowMillis
        comboStrength = (0.20f + min(combo, 6) * 0.075f + min(squares, 8) * 0.018f).coerceAtMost(0.72f)
        updateGameState(nowMillis, beatPhase, bpm, isPlaying, isPaused, reduceMotion)
    }

    fun onLevelChanged(newLevel: Int, nowMillis: Long) {
        if (newLevel == level) return
        levelFromTint = if (reduceMotion) levelToTint else levelTint(nowMillis)
        level = newLevel
        levelToTint = ((newLevel - 1) % 4) / 3f
        levelAtMillis = nowMillis
        if (reduceMotion) frame.levelTint = levelToTint
        updateGameState(nowMillis, beatPhase, bpm, isPlaying, isPaused, reduceMotion)
        if (renderingEnabled) invalidate()
    }

    fun setRenderingEnabled(enabled: Boolean) {
        if (renderingEnabled == enabled) return
        renderingEnabled = enabled
        if (enabled) {
            lastBackgroundInvalidationMillis = 0L
            invalidate()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val scale = quality.resolutionScale
        val targetWidth = MeasureSpec.getSize(widthMeasureSpec)
        val targetHeight = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(
            max(1, (targetWidth * scale).roundToInt()),
            max(1, (targetHeight * scale).roundToInt()),
        )
        scaleX = 1f / scale
        scaleY = 1f / scale
        pivotX = 0f
        pivotY = 0f
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        skin.onSurfaceChanged(w, h, quality)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (width > 0 && height > 0) skin.onSurfaceChanged(width, height, quality)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!renderingEnabled) return
        skin.draw(canvas, frame, quality)
    }

    override fun onDetachedFromWindow() {
        skin.release()
        super.onDetachedFromWindow()
    }

    fun release() {
        renderingEnabled = false
        skin.release()
    }

    private fun pulse(startMillis: Long, strength: Float, nowMillis: Long, decayMillis: Float): Float {
        if (startMillis <= 0L || strength <= 0f || reduceMotion) return 0f
        val age = (nowMillis - startMillis).coerceAtLeast(0L).toFloat()
        if (age > decayMillis * 4f) return 0f
        return strength * exp(-age / decayMillis)
    }

    private fun levelTint(nowMillis: Long): Float {
        if (reduceMotion) return levelToTint
        if (levelAtMillis <= 0L) return levelToTint
        val progress = ((nowMillis - levelAtMillis) / LuminesVisualTheme.LEVEL_COLOR_TRANSITION_MS).coerceIn(0f, 1f)
        val eased = 1f - (1f - progress) * (1f - progress) * (1f - progress)
        return levelFromTint + (levelToTint - levelFromTint) * eased
    }
}

private class RibbonBackgroundSkin(palette: LuminesColorTheme) : ProceduralBackgroundSkin {
    private val theme = ProceduralBackgroundTheme(
        base = LuminesVisualTheme.BACKGROUND,
        deep = LuminesVisualTheme.BACKGROUND_DEEP,
        orange = palette.first.color,
        amber = palette.first.highlight,
        cream = palette.second.color,
        white = palette.second.highlight,
        orangeHighlight = palette.first.highlight,
        creamHighlight = palette.second.highlight,
    )
    private var shaderRenderer: ShaderRenderer? = null
    private var width = 0
    private var height = 0

    override fun onSurfaceChanged(width: Int, height: Int, quality: BackgroundQuality) {
        this.width = width
        this.height = height
        shaderRenderer?.release()
        shaderRenderer = null
        if (width <= 0 || height <= 0) return
        if (Build.VERSION.SDK_INT >= 33) {
            shaderRenderer = try {
                AgslShaderRenderer(width, height, quality, theme)
            } catch (_: RuntimeException) {
                null
            }
        }
        buildFallbackShaders(width, height)
    }

    override fun draw(canvas: Canvas, frame: ProceduralBackgroundFrame, quality: BackgroundQuality) {
        val renderer = shaderRenderer
        if (renderer != null && canvas.isHardwareAccelerated) {
            renderer.draw(canvas, frame)
        } else {
            drawCanvasFallback(canvas, frame, quality)
        }
    }

    override fun release() {
        shaderRenderer?.release()
        shaderRenderer = null
    }

    private val fallbackFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fallbackStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val ribbonPath = Path()
    private var backgroundGradient: Shader? = null
    private var orangeAmbient: Shader? = null
    private var whiteAmbient: Shader? = null
    private var vignette: Shader? = null
    private val baseY = floatArrayOf(0.025f, 0.075f, 0.955f, 0.91f, 0.50f, 0.32f)
    private val amplitude = floatArrayOf(0.016f, 0.028f, 0.018f, 0.030f, 0.072f, 0.055f)
    private val thickness = floatArrayOf(0.010f, 0.015f, 0.012f, 0.018f, 0.014f, 0.011f)
    private val frequency = floatArrayOf(5.2f, 7.4f, 6.1f, 4.8f, 3.6f, 8.2f)
    private val speed = floatArrayOf(0.35f, 0.28f, 0.33f, 0.26f, 0.22f, 0.31f)
    private val phase = floatArrayOf(0.35f, 2.1f, 4.3f, 1.4f, 5.2f, 3.0f)
    private val ribbonColors = intArrayOf(theme.orange, theme.amber, theme.white, theme.cream, theme.amber, theme.orange)

    private fun drawCanvasFallback(canvas: Canvas, frame: ProceduralBackgroundFrame, quality: BackgroundQuality) {
        if (width <= 0 || height <= 0) return
        fallbackFill.shader = backgroundGradient
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fallbackFill)
        fallbackFill.shader = orangeAmbient
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fallbackFill)
        fallbackFill.shader = whiteAmbient
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fallbackFill)
        fallbackFill.shader = vignette
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fallbackFill)
        fallbackFill.shader = null

        val motion = frame.motionScale
        val time = frame.timeSeconds * theme.motionSpeed * motion
        val count = min(quality.ribbonCount, theme.ribbonCount)
        val segments = when (quality) {
            BackgroundQuality.LOW -> 26
            BackgroundQuality.MEDIUM -> 36
            BackgroundQuality.HIGH -> 48
        }
        for (ribbon in 0 until count) {
            ribbonPath.reset()
            for (step in 0..segments) {
                val nx = step.toFloat() / segments
                val x = nx * width
                val slowWarp = sin(nx * 6.7f - time * 0.82f + phase[ribbon]) * 0.32f
                val wave = sin(nx * frequency[ribbon] + time * speed[ribbon] + phase[ribbon]) +
                    sin(nx * frequency[ribbon] * 2.18f - time * (0.75f + speed[ribbon] * 0.20f) + phase[ribbon] * 1.73f) * 0.34f +
                    sin(nx * 2.4f + time * 0.12f + phase[ribbon] * 0.61f) * 0.22f + slowWarp * 0.15f
                val y = (baseY[ribbon] + wave * amplitude[ribbon] * theme.distortion * (1f + frame.comboIntensity * 0.22f)) * height
                if (step == 0) ribbonPath.moveTo(x, y) else ribbonPath.lineTo(x, y)
            }

            val color = ribbonColors[ribbon]
            val active = 0.72f + frame.beatIntensity * theme.beatResponse + frame.markIntensity * 0.22f +
                frame.clearIntensity * 0.40f + frame.comboIntensity * 0.30f + frame.levelPulse * 0.10f
            val unit = min(width, height).toFloat()
            val coreWidth = max(1f, unit * thickness[ribbon])
            fallbackStroke.color = withAlpha(color, 0.045f * active * theme.glow)
            fallbackStroke.strokeWidth = coreWidth * 7.0f
            canvas.drawPath(ribbonPath, fallbackStroke)
            fallbackStroke.color = withAlpha(color, 0.13f * active * theme.glow)
            fallbackStroke.strokeWidth = coreWidth * 2.8f
            canvas.drawPath(ribbonPath, fallbackStroke)
            fallbackStroke.color = withAlpha(color, 0.35f * active)
            fallbackStroke.strokeWidth = coreWidth * 0.92f
            canvas.drawPath(ribbonPath, fallbackStroke)
            fallbackStroke.color = withAlpha(if (ribbon % 2 == 0) theme.orangeHighlight else theme.creamHighlight, 0.54f * active)
            fallbackStroke.strokeWidth = max(1f, coreWidth * 0.11f)
            canvas.drawPath(ribbonPath, fallbackStroke)
        }
        if (frame.clearIntensity > 0f) {
            val radius = frame.clearAgeSeconds * 0.38f * height
            fallbackStroke.color = withAlpha(theme.amber, frame.clearIntensity * 0.16f)
            fallbackStroke.strokeWidth = max(1f, min(width, height) * 0.004f)
            canvas.drawCircle(frame.clearOriginX * width, frame.clearOriginY * height, radius, fallbackStroke)
        }
    }

    private interface ShaderRenderer {
        fun draw(canvas: Canvas, frame: ProceduralBackgroundFrame)
        fun release()
    }

    @TargetApi(33)
    private class AgslShaderRenderer(
        private val width: Int,
        private val height: Int,
        private val quality: BackgroundQuality,
        private val theme: ProceduralBackgroundTheme,
    ) : ShaderRenderer {
        private val shader = RuntimeShader(RIBBON_SHADER)
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = this@AgslShaderRenderer.shader }

        init {
            shader.setColorUniform("u_base", theme.base)
            shader.setColorUniform("u_deep", theme.deep)
            shader.setColorUniform("u_orange", theme.orange)
            shader.setColorUniform("u_amber", theme.amber)
            shader.setColorUniform("u_cream", theme.cream)
            shader.setColorUniform("u_white", theme.white)
            shader.setFloatUniform("u_resolution", width.toFloat(), height.toFloat())
            shader.setFloatUniform("u_ribbonCount", min(quality.ribbonCount, theme.ribbonCount).toFloat())
            shader.setFloatUniform("u_motionSpeed", theme.motionSpeed)
            shader.setFloatUniform("u_distortion", theme.distortion)
            shader.setFloatUniform("u_glow", theme.glow)
            shader.setFloatUniform("u_beatResponse", theme.beatResponse)
            shader.setFloatUniform("u_gameplayResponse", theme.gameplayResponse)
        }

        override fun draw(canvas: Canvas, frame: ProceduralBackgroundFrame) {
            shader.setFloatUniform("u_time", frame.timeSeconds)
            shader.setFloatUniform("u_beatPhase", frame.beatPhase)
            shader.setFloatUniform("u_beatIntensity", frame.beatIntensity)
            shader.setFloatUniform("u_markIntensity", frame.markIntensity)
            shader.setFloatUniform("u_clearIntensity", frame.clearIntensity)
            shader.setFloatUniform("u_clearOrigin", frame.clearOriginX, frame.clearOriginY)
            shader.setFloatUniform("u_clearAge", frame.clearAgeSeconds)
            shader.setFloatUniform("u_comboIntensity", frame.comboIntensity)
            shader.setFloatUniform("u_levelTint", frame.levelTint)
            shader.setFloatUniform("u_levelPulse", frame.levelPulse)
            shader.setFloatUniform("u_motionScale", frame.motionScale)
            canvas.drawPaint(paint)
        }

        override fun release() {
            paint.shader = null
        }
    }

    private fun withAlpha(color: Int, alpha: Float): Int =
        (color and 0x00FFFFFF) or ((alpha.coerceIn(0f, 1f) * 255f).roundToInt() shl 24)

    companion object {
        private const val RIBBON_SHADER = """
            layout(color) uniform half4 u_base;
            layout(color) uniform half4 u_deep;
            layout(color) uniform half4 u_orange;
            layout(color) uniform half4 u_amber;
            layout(color) uniform half4 u_cream;
            layout(color) uniform half4 u_white;
            uniform float2 u_resolution;
            uniform float u_time;
            uniform float u_beatPhase;
            uniform float u_beatIntensity;
            uniform float u_markIntensity;
            uniform float u_clearIntensity;
            uniform float2 u_clearOrigin;
            uniform float u_clearAge;
            uniform float u_comboIntensity;
            uniform float u_levelTint;
            uniform float u_levelPulse;
            uniform float u_motionScale;
            uniform float u_ribbonCount;
            uniform float u_motionSpeed;
            uniform float u_distortion;
            uniform float u_glow;
            uniform float u_beatResponse;
            uniform float u_gameplayResponse;

            float roundBoxDistance(float2 p, float2 halfSize, float radius) {
                float2 q = abs(p) - halfSize + radius;
                return length(max(q, float2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - radius;
            }

            float3 ribbonLight(float2 uv, float baseY, float amplitude, float thickness,
                               float frequency, float speed, float phase, float brightness,
                               float colorOffset, float time) {
                float x = uv.x;
                float warp = sin(x * 2.3 + time * 0.11 + phase) * 0.62 +
                             sin(x * 6.7 - time * 0.82 + phase * 1.41) * 0.28;
                float wave = sin(x * frequency + time * speed + phase) +
                             sin(x * frequency * 2.13 - time * (0.75 + speed * 0.20) + phase * 1.77) * 0.34 +
                             sin(x * 2.55 + time * 0.12 + phase * 0.63) * 0.21;
                float line = baseY + wave * amplitude * u_distortion * (1.0 + u_comboIntensity * 0.24) +
                             warp * amplitude * 0.12 * u_distortion;
                float localWidth = thickness * (0.83 + 0.17 * sin(x * 3.4 + time * 0.045 + phase));
                float d = abs(uv.y - line) / max(localWidth, 0.001);
                float bloom = exp(-d * d * 0.055) * 0.050;
                float body = exp(-d * d * 2.6) * 0.16;
                float core = (1.0 - smoothstep(0.0, 0.18, d)) * 0.38;
                float hue = 0.5 + 0.5 * sin(x * 3.8 + time * 0.12 + phase + colorOffset);
                float3 orangeRange = mix(u_orange.rgb, u_amber.rgb, 0.24 + 0.48 * hue);
                float3 ivoryRange = mix(u_cream.rgb, u_white.rgb, 0.18 + 0.58 * hue);
                float3 ribbonColor = mix(orangeRange, ivoryRange, smoothstep(0.25, 0.86, hue + u_levelTint * 0.22));
                float energy = 1.0 + u_beatIntensity * u_beatResponse +
                               u_clearIntensity * 0.44 + u_comboIntensity * 0.36 + u_levelPulse * 0.10;
                return ribbonColor * (bloom + body + core) * brightness * energy * u_glow;
            }

            half4 main(float2 fragCoord) {
                float2 uv = fragCoord / u_resolution;
                float time = u_time * u_motionSpeed * u_motionScale * (1.0 + u_comboIntensity * 0.12);
                float beatDisplace = u_beatIntensity * 0.004 * sin(u_beatPhase * 6.2831853);
                float2 p = uv - float2(0.5, 0.515);
                p.x *= u_resolution.x / u_resolution.y;
                float2 boardHalf = float2(0.42 * u_resolution.x / u_resolution.y, 0.41);
                float boardD = roundBoxDistance(p, boardHalf, 0.025);
                float outsideBoard = smoothstep(-0.035, 0.075, boardD);
                float edgeDistance = min(min(uv.x, 1.0 - uv.x), min(uv.y, 1.0 - uv.y));
                float edgeGlow = exp(-edgeDistance * 5.2);
                float3 color = mix(u_base.rgb, u_deep.rgb, 0.18 + 0.18 * uv.y);
                color += u_amber.rgb * edgeGlow * (0.075 + u_markIntensity * 0.032);
                float leftAura = exp(-length((uv - float2(0.08, 0.18)) * float2(u_resolution.x / u_resolution.y, 1.0)) * 5.2);
                float rightAura = exp(-length((uv - float2(0.94, 0.82)) * float2(u_resolution.x / u_resolution.y, 1.0)) * 5.0);
                color += u_orange.rgb * leftAura * 0.11;
                color += u_white.rgb * rightAura * 0.075;
                color += u_amber.rgb * (leftAura + rightAura) * 0.035;

                float2 ribbonUV = uv;
                ribbonUV.y += beatDisplace;
                float3 ribbons = ribbonLight(ribbonUV, 0.030, 0.020, 0.012, 5.2, 0.12, 0.35, 0.58, 0.1, time);
                ribbons += ribbonLight(ribbonUV, 0.083, 0.030, 0.017, 7.4, 0.085, 2.1, 0.52, 1.7, time);
                ribbons += ribbonLight(ribbonUV, 0.955, 0.021, 0.013, 6.1, 0.10, 4.3, 0.60, 2.9, time);
                if (u_ribbonCount > 3.5) {
                    ribbons += ribbonLight(ribbonUV, 0.910, 0.032, 0.019, 4.8, 0.075, 1.4, 0.54, 4.2, time);
                    ribbons += ribbonLight(ribbonUV, 0.490, 0.075, 0.014, 3.6, 0.06, 5.2, 0.35, 5.3, time);
                }
                if (u_ribbonCount > 5.5) {
                    ribbons += ribbonLight(ribbonUV, 0.300, 0.060, 0.012, 8.2, 0.095, 3.0, 0.32, 6.2, time);
                }

                float centralShade = mix(0.18, 1.0, outsideBoard);
                color += ribbons * centralShade * u_gameplayResponse;
                float pulse = u_clearIntensity * 0.030 + u_comboIntensity * 0.020 + u_levelPulse * 0.012;
                color += mix(u_orange.rgb, u_white.rgb, u_levelTint) * pulse * (0.35 + edgeGlow);
                float rippleRadius = u_clearAge * 0.38;
                float rippleDistance = length((uv - u_clearOrigin) * float2(u_resolution.x / u_resolution.y, 1.0));
                float rippleDelta = rippleDistance - rippleRadius;
                float ripple = exp(-rippleDelta * rippleDelta * 1400.0) * u_clearIntensity;
                color += mix(u_amber.rgb, u_white.rgb, smoothstep(0.0, 0.20, rippleRadius)) * ripple * 0.055 * centralShade;
                float vignette = 1.0 - smoothstep(0.28, 0.78, length((uv - 0.5) * float2(u_resolution.x / u_resolution.y, 1.0))) * 0.42;
                color *= vignette;
                color = min(color, float3(0.72, 0.72, 0.72));
                return half4(color, 1.0);
            }
        """
    }

    private fun buildFallbackShaders(width: Int, height: Int) {
        backgroundGradient = LinearGradient(
            0f, 0f, 0f, height.toFloat(),
            intArrayOf(theme.base, theme.deep, theme.base),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP,
        )
        val radius = max(width, height).toFloat() * 0.62f
        orangeAmbient = RadialGradient(
            width * 0.08f, height * 0.20f, radius,
            intArrayOf(withAlpha(theme.orange, 0.13f), withAlpha(theme.amber, 0.065f), Color.TRANSPARENT),
            floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP,
        )
        whiteAmbient = RadialGradient(
            width * 0.93f, height * 0.80f, radius * 0.86f,
            intArrayOf(withAlpha(theme.white, 0.085f), withAlpha(theme.cream, 0.045f), Color.TRANSPARENT),
            floatArrayOf(0f, 0.46f, 1f), Shader.TileMode.CLAMP,
        )
        vignette = RadialGradient(
            width * 0.5f, height * 0.5f, radius * 1.38f,
            intArrayOf(Color.TRANSPARENT, withAlpha(LuminesVisualTheme.BACKGROUND, 0.42f)),
            floatArrayOf(0.54f, 1f), Shader.TileMode.CLAMP,
        )
    }
}
