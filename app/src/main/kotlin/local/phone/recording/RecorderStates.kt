// SPDX-License-Identifier: GPL-3.0-or-later
package local.phone.recording

/** Why there is no recording, or no more of it. */
enum class RecorderProblem {
    NotInstalled, NotRunning, NotAllowed, NoAnswer, NoFolder, NoStart, NoSound, ReadFailed, ShizukuStopped, Damaged
}

/** What the recorder is doing. Times are from a clock that never jumps, in milliseconds. */
sealed interface RecorderState {
    data object Idle : RecorderState

    /** Shizuku and the file are being prepared. [cancelled]: it ends as soon as it has begun, and nothing is kept. */
    data class Starting(val cancelled: Boolean = false, val held: Boolean = false) : RecorderState

    /** [since] is when it last went on, or null while the call is on hold; [before] is what was recorded until then. */
    data class Recording(val before: Long, val since: Long?) : RecorderState {
        val paused get() = since == null

        fun elapsed(now: Long) = before + if (since == null) 0 else now - since
    }

    /** The file is being finished. */
    data object Stopping : RecorderState
}

sealed interface RecorderEvent {
    data object Start : RecorderEvent
    data object Stop : RecorderEvent
    data object CallActive : RecorderEvent
    data object CallHeld : RecorderEvent
    data object CallEnded : RecorderEvent

    /** Shizuku's side is recording. */
    data object Started : RecorderEvent
    data class StartFailed(val problem: RecorderProblem) : RecorderEvent

    /** Shizuku's side gave up in the middle. */
    data class Failed(val problem: RecorderProblem) : RecorderEvent

    /** The file is finished, or gone. */
    data object Stopped : RecorderEvent
}

sealed interface RecorderEffect {
    data object StartEngine : RecorderEffect

    /** Ends the recording and finishes its file, or removes the file when there is nothing in it. */
    data class StopEngine(val discard: Boolean) : RecorderEffect
    data object Pause : RecorderEffect
    data object Resume : RecorderEffect
    data class Report(val problem: RecorderProblem) : RecorderEffect
}

data class RecorderStep(val state: RecorderState, val effects: List<RecorderEffect> = emptyList())

/** The next state, and what to do for it. An event that means nothing in this state changes nothing. */
fun RecorderState.on(event: RecorderEvent, now: Long): RecorderStep = when (this) {
    RecorderState.Idle ->
        if (event == RecorderEvent.Start) RecorderStep(RecorderState.Starting(), listOf(RecorderEffect.StartEngine)) else RecorderStep(this)

    is RecorderState.Starting -> when (event) {
        RecorderEvent.Stop, RecorderEvent.CallEnded -> RecorderStep(copy(cancelled = true))
        RecorderEvent.CallHeld -> RecorderStep(copy(held = true))
        RecorderEvent.CallActive -> RecorderStep(copy(held = false))
        // It broke before its start was even heard of.
        is RecorderEvent.Failed ->
            RecorderStep(copy(cancelled = true), if (cancelled) emptyList() else listOf(RecorderEffect.Report(event.problem)))

        is RecorderEvent.StartFailed ->
            RecorderStep(RecorderState.Idle, if (cancelled) emptyList() else listOf(RecorderEffect.Report(event.problem)))

        RecorderEvent.Started -> when {
            cancelled -> RecorderStep(RecorderState.Stopping, listOf(RecorderEffect.StopEngine(discard = true)))
            held -> RecorderStep(RecorderState.Recording(0, null), listOf(RecorderEffect.Pause))
            else -> RecorderStep(RecorderState.Recording(0, now))
        }

        else -> RecorderStep(this)
    }

    is RecorderState.Recording -> when (event) {
        RecorderEvent.Stop, RecorderEvent.CallEnded ->
            RecorderStep(RecorderState.Stopping, listOf(RecorderEffect.StopEngine(discard = false)))

        // What was recorded until now is kept, unless it is known to be silence.
        is RecorderEvent.Failed -> RecorderStep(
            RecorderState.Stopping,
            listOf(RecorderEffect.StopEngine(discard = event.problem == RecorderProblem.NoSound), RecorderEffect.Report(event.problem))
        )

        RecorderEvent.CallHeld ->
            if (paused) RecorderStep(this) else RecorderStep(RecorderState.Recording(elapsed(now), null), listOf(RecorderEffect.Pause))

        RecorderEvent.CallActive ->
            if (paused) RecorderStep(copy(since = now), listOf(RecorderEffect.Resume)) else RecorderStep(this)

        else -> RecorderStep(this)
    }

    RecorderState.Stopping -> if (event == RecorderEvent.Stopped) RecorderStep(RecorderState.Idle) else RecorderStep(this)
}
