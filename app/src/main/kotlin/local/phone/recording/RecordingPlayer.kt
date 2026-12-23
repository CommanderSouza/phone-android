// SPDX-License-Identifier: GPL-3.0-or-later
package local.phone.recording

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import androidx.core.net.toUri

/** Plays one recording at a time. Everything here runs on the main thread. */
class RecordingPlayer(private val context: Context, private val onChange: () -> Unit, private val onError: () -> Unit) {
    var recording: Recording? = null
        private set
    var length = 0
        private set
    val position get() = media?.takeIf { ready }?.currentPosition ?: 0
    val isPlaying get() = ready && media?.isPlaying == true

    private var media: MediaPlayer? = null
    private var ready = false

    /** Still wanted when it is ready to play. */
    private var wanted = false
    private val main = Handler(Looper.getMainLooper())
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val audio = context.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener({ if (it < 0) pause() }, main)
        .build()

    private val tick = object : Runnable {
        override fun run() {
            onChange()
            if (isPlaying) main.postDelayed(this, TICK_MS)
        }
    }

    /** Plays it from the start, or toggles it when it is the one at hand. */
    fun play(next: Recording) {
        if (next.uri == recording?.uri) {
            toggle()
            return
        }
        close()
        recording = next
        wanted = true
        val player = MediaPlayer()
        media = player
        player.apply {
            setAudioAttributes(attributes)
            setOnPreparedListener {
                ready = true
                this@RecordingPlayer.length = duration
                if (wanted) toggle() else onChange()
            }
            setOnCompletionListener {
                seekTo(0)
                audio.abandonAudioFocusRequest(focus)
                onChange()
            }
            setOnErrorListener { _, _, _ ->
                fail()
                true
            }
            try {
                setDataSource(context, next.uri.toUri())
                prepareAsync()
            } catch (e: Exception) { // IOException, or SecurityException when the folder was taken back.
                RecorderLog.w("Not playable", e)
                fail()
            }
        }
    }

    fun toggle() {
        val media = media?.takeIf { ready } ?: return
        if (media.isPlaying) {
            pause()
        } else if (audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            media.start()
            main.removeCallbacks(tick)
            tick.run()
        }
    }

    fun pause() {
        wanted = false
        if (!isPlaying) return
        media?.pause()
        audio.abandonAudioFocusRequest(focus)
        onChange()
    }

    fun seek(position: Int) {
        if (ready) media?.seekTo(position)
    }

    fun close() {
        main.removeCallbacks(tick)
        audio.abandonAudioFocusRequest(focus)
        media?.release()
        media = null
        ready = false
        recording = null
        onChange()
    }

    private fun fail() {
        close()
        onError()
    }

    private companion object {
        const val TICK_MS = 500L
    }
}
