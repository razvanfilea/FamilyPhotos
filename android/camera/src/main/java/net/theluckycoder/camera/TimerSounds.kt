package net.theluckycoder.camera

import android.content.Context
import android.media.AudioManager
import android.media.MediaActionSound
import android.media.ToneGenerator
import android.util.Log

private const val BEEP_VOLUME = 60
private const val BEEP_DURATION_MS = 180

internal class TimerSounds(context: Context) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val shutterSound = MediaActionSound().apply { load(MediaActionSound.SHUTTER_CLICK) }
    private val toneGenerator = try {
        ToneGenerator(AudioManager.STREAM_SYSTEM, BEEP_VOLUME)
    } catch (e: RuntimeException) {
        Log.w("TimerSounds", "Timer beeps are unavailable", e)
        null
    }

    private val isAudible: Boolean
        get() = audioManager.ringerMode == AudioManager.RINGER_MODE_NORMAL

    fun beep() {
        if (isAudible) toneGenerator?.startTone(ToneGenerator.TONE_PROP_PROMPT, BEEP_DURATION_MS)
    }

    fun shutter() {
        if (isAudible) shutterSound.play(MediaActionSound.SHUTTER_CLICK)
    }

    fun release() {
        toneGenerator?.release()
        shutterSound.release()
    }
}
