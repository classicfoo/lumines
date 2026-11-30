package com.classicfoo.lumines

import android.graphics.Color

internal data class LuminesTileStyle(
    val color: Int,
    val top: Int,
    val highlight: Int,
    val dark: Int,
)

internal data class LuminesColorTheme(
    val name: String,
    val first: LuminesTileStyle,
    val second: LuminesTileStyle,
    val backgroundResId: Int = R.drawable.lumines_game_background,
    val sweepAccent: Int = first.color,
    val hudAccent: Int = first.highlight,
    val buttonAccent: Int = first.color,
    val particleAccent: Int = first.color,
) {
    val accent: Int get() = first.color
    val secondary: Int get() = second.color
    val secondaryHighlight: Int get() = second.highlight
}

/** Shared palette and scale rules for the Lumines presentation. */
internal object LuminesVisualTheme {
    const val BACKGROUND = 0xFF070A16.toInt()
    const val BOARD = 0xE9080D1B.toInt()
    const val GRID = 0xFF1A2940.toInt()
    const val PANEL = 0xFF0C1221.toInt()
    const val PANEL_LIGHT = 0xFF142037.toInt()
    const val PANEL_BORDER = 0xFF293B54.toInt()
    const val SWEEP_TRACK = 0xFF15253A.toInt()
    const val SWEEP_TICK = 0x557FA3C1
    const val TOGGLE_OFF = 0xFF253249.toInt()
    const val PRIMARY_BUTTON_TEXT = 0xFF291507.toInt()
    const val OVERLAY_SCRIM = 0x99040814.toInt()

    const val ORANGE = 0xFFF47C20.toInt()
    const val ORANGE_TOP = 0xFFFFC46B.toInt()
    const val ORANGE_DARK = 0xFFC9520B.toInt()
    const val CYAN = 0xFF30DFF5.toInt()
    const val CYAN_TOP = 0xFF8CF5FF.toInt()
    const val CYAN_HIGHLIGHT = 0xFFD9FCFF.toInt()
    const val CYAN_DARK = 0xFF16B8D8.toInt()
    const val PINK = 0xFFF04EAA.toInt()
    const val PINK_TOP = 0xFFFF9ED9.toInt()
    const val PINK_HIGHLIGHT = 0xFFFFDDF1.toInt()
    const val PINK_DARK = 0xFFBF246E.toInt()
    const val GOLD = 0xFFFFD36F.toInt()
    const val WHITE = 0xFFF5FAFF.toInt()
    const val MUTED = 0xFFA8B7CB.toInt()

    val STARTING_PALETTE = LuminesColorTheme(
        "Cyan and pink",
        LuminesTileStyle(CYAN, CYAN_TOP, CYAN_HIGHLIGHT, CYAN_DARK),
        LuminesTileStyle(PINK, PINK_TOP, PINK_HIGHLIGHT, PINK_DARK),
    )

    private const val LEVEL_PALETTE_COUNT = 100
    val LEVEL_PALETTES = listOf(STARTING_PALETTE) + List(LEVEL_PALETTE_COUNT - 1) { index ->
        val hue = index * 360f / (LEVEL_PALETTE_COUNT - 1)
        val oppositeHue = (hue + 180f) % 360f
        val first = Color.HSVToColor(
            floatArrayOf(hue, 0.72f + (index % 4) * 0.06f, 0.93f + (index % 3) * 0.025f),
        )
        val second = Color.HSVToColor(
            floatArrayOf(oppositeHue, 0.72f + ((index + 2) % 4) * 0.06f, 0.92f + ((index + 1) % 3) * 0.025f),
        )
        palette("Palette ${index + 2}", first, second)
    }

    const val TILE_FILL_RATIO = 0.95f
    const val TILE_CORNER_RATIO = 0.07f

    const val BOARD_CORNER_RATIO = 0.045f
    const val BOARD_GRID_ALPHA = 0.48f
    const val BOARD_GRID_WIDTH_RATIO = 0.008f
    const val BOARD_GLOW_PRIMARY_ALPHA = 0.035f
    const val BOARD_GLOW_SECONDARY_ALPHA = 0.018f
    const val BOARD_GLOW_PRIMARY_WIDTH_RATIO = 0.065f
    const val BOARD_GLOW_SECONDARY_WIDTH_RATIO = 0.032f
    const val BOARD_BORDER_WIDTH_RATIO = 0.012f

    private fun palette(name: String, first: Int, second: Int) = LuminesColorTheme(
        name,
        coloredTile(first),
        coloredTile(second),
    )

    private fun coloredTile(color: Int) = LuminesTileStyle(
        color = color,
        top = blend(color, 0xFFFFFFFF.toInt(), 0.30f),
        highlight = blend(color, 0xFFFFFFFF.toInt(), 0.62f),
        dark = blend(color, 0xFF000000.toInt(), 0.24f),
    )

    private fun blend(color: Int, target: Int, amount: Float): Int {
        fun channel(shift: Int): Int {
            val start = color ushr shift and 0xFF
            val end = target ushr shift and 0xFF
            return (start + (end - start) * amount).toInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
}
