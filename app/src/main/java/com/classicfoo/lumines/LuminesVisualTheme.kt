package com.classicfoo.lumines

/** Shared palette and scale rules for the procedural Lumines presentation. */
internal object LuminesVisualTheme {
    const val BACKGROUND = 0xFF030610.toInt()
    const val BACKGROUND_NAVY = 0xFF080F24.toInt()
    const val BOARD = 0xFF080F1E.toInt()
    const val GRID = 0xFF17283D.toInt()
    const val PANEL = 0xFF111A2B.toInt()
    const val PANEL_LIGHT = 0xFF19243A.toInt()

    const val CYAN = 0xFF30DFF5.toInt()
    const val CYAN_TOP = 0xFF8CF5FF.toInt()
    const val CYAN_HIGHLIGHT = 0xFFA5F7FF.toInt()
    const val CYAN_DARK = 0xFF16B8D8.toInt()
    const val BLUE = 0xFF168CFF.toInt()
    const val PINK = 0xFFFF4DB5.toInt()
    const val PINK_TOP = 0xFFFFD0EC.toInt()
    const val PINK_HIGHLIGHT = 0xFFFFB0DF.toInt()
    const val PINK_DARK = 0xFFD9278B.toInt()
    const val PURPLE = 0xFF793DDE.toInt()
    const val GOLD = 0xFFFFDC65.toInt()
    const val WHITE = 0xFFF4F8FF.toInt()
    const val MUTED = 0xFF9DB5CC.toInt()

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
    const val BOARD_GLOW_CYAN_ALPHA = 0.09f
    const val BOARD_GLOW_MAGENTA_ALPHA = 0.045f
    const val BOARD_GLOW_CYAN_WIDTH_RATIO = 0.12f
    const val BOARD_GLOW_MAGENTA_WIDTH_RATIO = 0.055f
    const val BOARD_BORDER_WIDTH_RATIO = 0.025f

    const val CLEAR_PULSE_DECAY_MS = 420f
    const val MARK_PULSE_DECAY_MS = 380f
    const val BACKGROUND_FRAME_INTERVAL_MS = 33L
    const val COMBO_PULSE_DECAY_MS = 1_650f
    const val LEVEL_PULSE_DECAY_MS = 1_350f
    const val LEVEL_COLOR_TRANSITION_MS = 1_800f
}
