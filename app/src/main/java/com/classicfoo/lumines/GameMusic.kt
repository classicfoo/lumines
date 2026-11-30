package com.classicfoo.lumines

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer

/** Separate looping background-music voice; game SFX keep their own SoundPool and volume setting. */
internal class GameMusic(context: Context, enabled: Boolean, volume: Float) {
    private val appContext = context.applicationContext
    private var player: MediaPlayer? = null
    private var enabled = enabled
    private var volume = volume.coerceIn(0f, 1f)
    private var requestedPlayback = false
    private var prepared = false
    private var released = false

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
            appContext.resources.openRawResourceFd(R.raw.d_minor_focus).use { asset ->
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

    fun setPlaying(value: Boolean) {
        if (requestedPlayback == value) return
        requestedPlayback = value
        syncPlayback()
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
            if (!mediaPlayer.isPlaying) mediaPlayer.start()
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
