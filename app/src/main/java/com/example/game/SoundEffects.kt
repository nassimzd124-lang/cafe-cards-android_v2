package com.example.game

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.example.R
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Ultra-low-latency, non-musical playing card foley using Android SoundPool
 * preloaded directly from 48 kHz native-rate res/raw/ filtered-noise WAV assets.
 * Runs in AudioFlinger's FastMixer thread with thread-safe readiness tracking,
 * silent first-load track pre-warming, zero per-tap allocation, and zero musical tones.
 */
class CafeSoundEffects(context: Context) {

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(8)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val loadedIds: MutableSet<Int> = ConcurrentHashMap.newKeySet()
    private val prewarmed = AtomicBoolean(false)
    private val released = AtomicBoolean(false)

    private val flipId: Int
    private val drawId: Int
    private val winId: Int
    private val tieId: Int

    init {
        soundPool.setOnLoadCompleteListener { pool, sampleId, status ->
            if (status == 0 && !released.get()) {
                loadedIds.add(sampleId)
                // Silent pre-warm once to open the FastMixer track before the user's first tap
                if (prewarmed.compareAndSet(false, true)) {
                    try {
                        pool.play(sampleId, 0f, 0f, 0, 0, 1.0f)
                    } catch (_: Exception) {
                        // Ignore pre-warm errors gracefully
                    }
                }
            }
        }
        flipId = soundPool.load(context, R.raw.sfx_card_flip, 1)
        drawId = soundPool.load(context, R.raw.sfx_card_draw, 1)
        winId = soundPool.load(context, R.raw.sfx_reveal_win, 2)
        tieId = soundPool.load(context, R.raw.sfx_reveal_tie, 2)
    }

    /** Instant dry paper flick / snap when flipping a card. */
    fun playFlip(volume: Float) {
        playLoaded(flipId, volume, priority = 1)
    }

    /** Soft textured cardstock slide when dealing or redrawing. */
    fun playDraw(volume: Float) {
        playLoaded(drawId, volume, priority = 1)
    }

    /** Double dry card-stack tap for showdown win (non-musical). */
    fun playRevealWin(volume: Float) {
        playLoaded(winId, volume, priority = 2)
    }

    /** Single soft wooden table thud for showdown tie (non-musical). */
    fun playRevealTie(volume: Float) {
        playLoaded(tieId, volume, priority = 2)
    }

    private fun playLoaded(id: Int, volume: Float, priority: Int) {
        if (released.get() || id == 0) return
        val v = volume.coerceIn(0f, 1f)
        if (v <= 0.01f) return
        if (!loadedIds.contains(id)) return
        try {
            soundPool.play(id, v, v, priority, 0, 1.0f)
        } catch (_: Exception) {
            // Ignore transient audio service failures gracefully
        }
    }

    fun release() {
        if (released.compareAndSet(false, true)) {
            loadedIds.clear()
            try {
                soundPool.release()
            } catch (_: Exception) {
                // Ignore release errors
            }
        }
    }
}
