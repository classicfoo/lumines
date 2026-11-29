package com.classicfoo.lumines

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams

/** Separate looping music voice; game SFX keep their own SoundPool and volume setting. */
internal class GameMusic(context: Context, enabled: Boolean, volume: Float) {
    companion object {
        const val BASE_BPM = 108
    }

    private val appContext = context.applicationContext
    private var player: MediaPlayer? = null
    private var enabled = enabled
    private var volume = volume.coerceIn(0f, 1f)
    private var bpm = BASE_BPM
    private var requestedPlayback = false
    private var prepared = false
    private var released = false
    private var appliedBpm = 0

    init {
        val mediaPlayer = MediaPlayer()
        player = mediaPlayer
        mediaPlayer.setOnPreparedListener {
            prepared = true
            applyVolume()
            syncPlayback()
        }
        mediaPlayer.setOnErrorListener { failedPlayer, _, _ ->
            prepared = false
            player = null
            failedPlayer.release()
            true
        }

        try {
            appContext.resources.openRawResourceFd(R.raw.lumines_music).use { asset ->
                mediaPlayer.setDataSource(asset.fileDescriptor, asset.startOffset, asset.length)
            }
            mediaPlayer.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            mediaPlayer.isLooping = true
            mediaPlayer.prepareAsync()
        } catch (_: Exception) {
            mediaPlayer.release()
            player = null
        }
    }

    fun setEnabled(value: Boolean) {
        enabled = value
        syncPlayback()
    }

    fun setVolume(value: Float) {
        volume = value.coerceIn(0f, 1f)
        applyVolume()
        syncPlayback()
    }

    fun setBpm(value: Int) {
        val next = value.coerceAtLeast(1)
        if (bpm == next) return
        bpm = next
        syncPlayback()
    }

    fun setPlaying(value: Boolean) {
        if (requestedPlayback == value) return
        requestedPlayback = value
        syncPlayback()
    }

    /** Returns the phase of the source loop's beat clock, suitable for restrained UI pulses. */
    fun beatPhase(): Float? {
        val mediaPlayer = player ?: return null
        if (!prepared || !enabled || !mediaPlayer.isPlaying) return null
        return try {
            val beat = mediaPlayer.currentPosition * BASE_BPM / 60_000f
            beat - kotlin.math.floor(beat)
        } catch (_: IllegalStateException) {
            null
        }
    }

    /** Eight-beat sweep phase for the title screen's slow ambient beam. */
    fun sweepPhase(): Float? {
        val mediaPlayer = player ?: return null
        if (!prepared || !enabled || !mediaPlayer.isPlaying) return null
        return try {
            val beat = mediaPlayer.currentPosition * BASE_BPM / 60_000f
            (beat / 8f) - kotlin.math.floor(beat / 8f)
        } catch (_: IllegalStateException) {
            null
        }
    }

    private fun syncPlayback() {
        val mediaPlayer = player ?: return
        if (!prepared || released) return
        val shouldPlay = requestedPlayback && enabled && volume > 0f
        try {
            if (!shouldPlay) {
                if (mediaPlayer.isPlaying) mediaPlayer.pause()
                return
            }

            applyVolume()
            if (appliedBpm != bpm) {
                mediaPlayer.playbackParams = PlaybackParams()
                    .setSpeed(bpm.toFloat() / BASE_BPM)
                    .setPitch(1f)
                    .setAudioFallbackMode(PlaybackParams.AUDIO_FALLBACK_MODE_DEFAULT)
                appliedBpm = bpm
            }
            if (!mediaPlayer.isPlaying) mediaPlayer.start()
        } catch (_: IllegalArgumentException) {
            // An OEM decoder may reject time-stretching. Keep the music available at normal speed.
            appliedBpm = bpm
            try {
                if (!mediaPlayer.isPlaying) mediaPlayer.start()
            } catch (_: IllegalStateException) {
                Unit
            }
        } catch (_: IllegalStateException) {
            Unit
        }
    }

    private fun applyVolume() {
        if (!prepared || released) return
        val gain = volume * volume
        try {
            player?.setVolume(gain, gain)
        } catch (_: IllegalStateException) {
            Unit
        }
    }

    fun release() {
        if (released) return
        released = true
        prepared = false
        requestedPlayback = false
        player?.release()
        player = null
    }
}
