package com.classicfoo.lumines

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
) {
    val accent: Int get() = first.color
    val secondary: Int get() = second.color
    val accentHighlight: Int get() = first.highlight
    val secondaryHighlight: Int get() = second.highlight
}

/** Shared palette and scale rules for the procedural Lumines presentation. */
internal object LuminesVisualTheme {
    const val BACKGROUND = 0xFF050403.toInt()
    const val BACKGROUND_DEEP = 0xFF120B07.toInt()
    const val BOARD = 0xFF0B0907.toInt()
    const val GRID = 0xFF302319.toInt()
    const val PANEL = 0xFF15110D.toInt()
    const val PANEL_LIGHT = 0xFF211810.toInt()
    const val PANEL_BORDER = 0xFF493522.toInt()
    const val SWEEP_TRACK = 0xFF302016.toInt()
    const val SWEEP_TICK = 0x55775B3F
    const val TOGGLE_OFF = 0xFF493B2E.toInt()
    const val PRIMARY_BUTTON_TEXT = 0xFF291507.toInt()
    const val OVERLAY_SCRIM = 0xD8080604.toInt()

    const val ORANGE = 0xFFF47C20.toInt()
    const val ORANGE_TOP = 0xFFFFC46B.toInt()
    const val ORANGE_HIGHLIGHT = 0xFFFFE5BF.toInt()
    const val ORANGE_DARK = 0xFFC9520B.toInt()
    const val TILE_WHITE = 0xFFF0ECE4.toInt()
    const val TILE_WHITE_TOP = 0xFFFFFFFF.toInt()
    const val TILE_WHITE_HIGHLIGHT = 0xFFFFFCF6.toInt()
    const val TILE_WHITE_DARK = 0xFFC8BFB2.toInt()
    const val AMBER = 0xFFFFC45F.toInt()
    const val GOLD = 0xFFFFD36F.toInt()
    const val WHITE = 0xFFFFF8EF.toInt()
    const val MUTED = 0xFFB8A796.toInt()

    val STARTING_PALETTE = LuminesColorTheme(
        "Orange and white",
        LuminesTileStyle(ORANGE, ORANGE_TOP, ORANGE_HIGHLIGHT, ORANGE_DARK),
        LuminesTileStyle(TILE_WHITE, TILE_WHITE_TOP, TILE_WHITE_HIGHLIGHT, TILE_WHITE_DARK),
    )

    val LEVEL_PALETTES = listOf(
        STARTING_PALETTE,
        palette("Cyan and pink", 0xFF18D9E6.toInt(), 0xFFFF55A8.toInt()),
        palette("Lime and violet", 0xFFB8E84A.toInt(), 0xFF9F79FF.toInt()),
        palette("Blue and coral", 0xFF4EA9FF.toInt(), 0xFFFF8067.toInt()),
        palette("Mint and fuchsia", 0xFF37D9AE.toInt(), 0xFFE951B4.toInt()),
        palette("Gold and periwinkle", 0xFFFFD34F.toInt(), 0xFF7384FF.toInt()),
        palette("Rose and aqua", 0xFFFF6174.toInt(), 0xFF43D8D0.toInt()),
    )

    const val TILE_FILL_RATIO = 0.92f
    const val TILE_CORNER_RATIO = 0.07f
    const val TILE_BORDER_RATIO = 0.015f
    const val TILE_GLOW_RATIO = 0.12f
    const val TILE_GLOW_OPACITY = 0.25f
    const val TILE_BLEED_RATIO = 0.14f
    const val TILE_BITMAP_RESOLUTION_SCALE = 2.4f
    const val TILE_GRADIENT_MID_STOP = 0.35f
    const val TILE_TOP_HIGHLIGHT_STOP = 0.12f

    const val BOARD_CORNER_RATIO = 0.11f
    const val BOARD_GRID_ALPHA = 0.67f
    const val BOARD_GRID_WIDTH_RATIO = 0.010f
    const val BOARD_GLOW_ORANGE_ALPHA = 0.09f
    const val BOARD_GLOW_WHITE_ALPHA = 0.035f
    const val BOARD_GLOW_ORANGE_WIDTH_RATIO = 0.12f
    const val BOARD_GLOW_WHITE_WIDTH_RATIO = 0.055f
    const val BOARD_BORDER_WIDTH_RATIO = 0.025f

    const val CLEAR_PULSE_DECAY_MS = 420f
    const val MARK_PULSE_DECAY_MS = 380f
    const val BACKGROUND_FRAME_INTERVAL_MS = 33L
    const val COMBO_PULSE_DECAY_MS = 1_650f
    const val LEVEL_PULSE_DECAY_MS = 1_350f
    const val LEVEL_COLOR_TRANSITION_MS = 1_800f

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
