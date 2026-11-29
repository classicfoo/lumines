package com.classicfoo.lumines

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import kotlin.random.Random

/** One-shot sound-effects layer; looping background music is handled separately by GameMusic. */
internal class GameAudio(context: Context, enabled: Boolean, volume: Float) {
    enum class Cue { UI, MOVE, TURN, SWAP, LAND, CLEAR, COMBO, GAME_OVER }

    private val appContext = context.applicationContext
    private val ids = mutableMapOf<Cue, Int>()
    private val loaded = mutableSetOf<Int>()
    private var enabled = enabled
    private var volume = volume.coerceIn(0f, 1f)
    private var lastMoveAt = 0L
    private var closed = false
    private val pool = SoundPool.Builder()
        .setMaxStreams(5)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()

    init {
        pool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) loaded.add(sampleId)
        }
        ids[Cue.UI] = pool.load(appContext, R.raw.sfx_ui, 1)
        ids[Cue.MOVE] = pool.load(appContext, R.raw.sfx_move, 1)
        ids[Cue.TURN] = pool.load(appContext, R.raw.sfx_turn, 1)
        ids[Cue.SWAP] = pool.load(appContext, R.raw.sfx_swap, 1)
        ids[Cue.LAND] = pool.load(appContext, R.raw.sfx_land, 1)
        ids[Cue.CLEAR] = pool.load(appContext, R.raw.sfx_clear, 1)
        ids[Cue.COMBO] = pool.load(appContext, R.raw.sfx_combo, 1)
        ids[Cue.GAME_OVER] = pool.load(appContext, R.raw.sfx_game_over, 1)
    }

    fun setEnabled(value: Boolean) {
        enabled = value
    }

    fun setVolume(value: Float) {
        volume = value.coerceIn(0f, 1f)
    }

    fun play(cue: Cue) {
        if (closed || !enabled || volume <= 0f) return
        val now = android.os.SystemClock.uptimeMillis()
        if (cue == Cue.MOVE) {
            if (now - lastMoveAt < 48L) return
            lastMoveAt = now
        }
        val id = ids[cue] ?: return
        if (id !in loaded) return
        val gain = volume * volume
        val variation = if (cue == Cue.MOVE || cue == Cue.TURN) Random.nextFloat() * 0.07f - 0.035f else 0f
        pool.play(id, gain, gain, 1, 0, (1f + variation).coerceIn(0.9f, 1.1f))
    }

    fun release() {
        if (closed) return
        closed = true
        loaded.clear()
        ids.clear()
        pool.release()
    }
}
