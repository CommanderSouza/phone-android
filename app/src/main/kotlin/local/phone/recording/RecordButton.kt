// SPDX-License-Identifier: GPL-3.0-or-later
package local.phone.recording

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isVisible
import org.fossify.commons.extensions.applyColorFilter
import org.fossify.commons.extensions.getFormattedDuration
import org.fossify.commons.helpers.LOWER_ALPHA
import org.fossify.phone.R

/**
 * The record button of the call screen, and the line that says what is being recorded.
 *
 * @param mayChange Whether the button may appear and go now: not under the dialpad, and not once the call is over.
 */
class RecordButton(private val activity: Activity, private val button: ImageView, private val label: TextView, private val mayChange: () -> Boolean) {
    private val main = Handler(Looper.getMainLooper())
    private val changed: () -> Unit = ::update
    private val tick = Runnable(::update)

    fun start() {
        button.setOnClickListener { tap() }
        CallRecorder.listeners += changed
        update()
    }

    fun stop() {
        CallRecorder.listeners -= changed
        main.removeCallbacks(tick)
    }

    private fun tap() {
        val problem = if (CallRecorder.state == RecorderState.Idle) ShizukuLink.problem(activity) else null
        if (problem == null) CallRecorder.toggle() else RecorderNotice.help(activity, problem, CallRecorder::toggle)
    }

    fun update() {
        main.removeCallbacks(tick)
        val state = CallRecorder.state
        label.text = text(state)
        label.isVisible = state != RecorderState.Idle
        if (state is RecorderState.Recording && !state.paused) main.postDelayed(tick, TICK_MS)
        if (!mayChange()) return

        val busy = state != RecorderState.Idle
        button.isVisible = CallRecorder.isAvailable
        button.isEnabled = state != RecorderState.Stopping
        button.alpha = if (button.isEnabled) 1f else LOWER_ALPHA
        button.setImageResource(if (busy) R.drawable.sym_stop_circle else R.drawable.sym_radio_button_checked)
        button.background.mutate().applyColorFilter(activity.getColor(if (busy) R.color.escale_error else R.color.escale_secondary_container))
        button.applyColorFilter(activity.getColor(if (busy) R.color.escale_on_error else R.color.escale_on_secondary_container))
        button.contentDescription = activity.getString(if (busy) R.string.stop_recording else R.string.record_call)
        // While it records, the time would have a screen reader speak every second.
        button.stateDescription = if (state is RecorderState.Recording && !state.paused) activity.getString(R.string.call_recording) else text(state)
    }

    private fun text(state: RecorderState): String = when (state) {
        RecorderState.Idle -> activity.getString(R.string.recording_state_off)
        is RecorderState.Starting -> activity.getString(R.string.recording_state_starting)
        is RecorderState.Recording -> activity.getString(
            if (state.paused) R.string.recording_state_paused else R.string.recording_state_on,
            (state.elapsed(SystemClock.elapsedRealtime()) / 1000).toInt().getFormattedDuration()
        )
        RecorderState.Stopping -> activity.getString(R.string.recording_state_saving)
    }

    private companion object {
        const val TICK_MS = 1_000L
    }
}
