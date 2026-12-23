// SPDX-License-Identifier: GPL-3.0-or-later
package local.phone.recording

import local.phone.recording.RecorderEffect.Pause
import local.phone.recording.RecorderEffect.Report
import local.phone.recording.RecorderEffect.Resume
import local.phone.recording.RecorderEffect.StartEngine
import local.phone.recording.RecorderEffect.StopEngine
import local.phone.recording.RecorderState.Idle
import local.phone.recording.RecorderState.Recording
import local.phone.recording.RecorderState.Starting
import local.phone.recording.RecorderState.Stopping
import org.junit.Assert.assertEquals
import org.junit.Test

class RecorderStatesTest {
    private var state: RecorderState = Idle
    private val effects = mutableListOf<RecorderEffect>()

    private fun on(event: RecorderEvent, now: Long = 0) {
        val step = state.on(event, now)
        state = step.state
        effects += step.effects
    }

    private fun record(now: Long = 0) {
        on(RecorderEvent.Start, now)
        on(RecorderEvent.Started, now)
        effects.clear()
    }

    @Test
    fun `starts, counts and stops`() {
        on(RecorderEvent.Start)
        assertEquals(Starting(), state)
        on(RecorderEvent.Started, 1_000)
        assertEquals(4_000, (state as Recording).elapsed(5_000))
        on(RecorderEvent.Stop)
        assertEquals(Stopping, state)
        on(RecorderEvent.Stopped)
        assertEquals(Idle, state)
        assertEquals(listOf(StartEngine, StopEngine(discard = false)), effects)
    }

    @Test
    fun `the end of the call finishes the file once`() {
        record()
        on(RecorderEvent.CallEnded)
        on(RecorderEvent.CallEnded)
        on(RecorderEvent.Stop)
        assertEquals(Stopping, state)
        assertEquals(listOf<RecorderEffect>(StopEngine(discard = false)), effects)
    }

    @Test
    fun `hold stops the clock and the recording`() {
        record()
        on(RecorderEvent.CallHeld, 3_000)
        on(RecorderEvent.CallHeld, 4_000)
        assertEquals(3_000, (state as Recording).elapsed(9_000))
        on(RecorderEvent.CallActive, 10_000)
        on(RecorderEvent.CallActive, 11_000)
        assertEquals(5_000, (state as Recording).elapsed(12_000))
        assertEquals(listOf(Pause, Resume), effects)
    }

    @Test
    fun `a call put on hold while starting begins paused`() {
        on(RecorderEvent.Start)
        on(RecorderEvent.CallHeld)
        on(RecorderEvent.Started, 1_000)
        assertEquals(Recording(0, null), state)
        assertEquals(listOf(StartEngine, Pause), effects)
    }

    @Test
    fun `a call that ends while starting leaves no file`() {
        on(RecorderEvent.Start)
        on(RecorderEvent.CallEnded)
        on(RecorderEvent.Started)
        assertEquals(Stopping, state)
        assertEquals(listOf(StartEngine, StopEngine(discard = true)), effects)
    }

    @Test
    fun `a failed start is reported, unless nobody waits for it`() {
        on(RecorderEvent.Start)
        on(RecorderEvent.StartFailed(RecorderProblem.NotRunning))
        assertEquals(Idle, state)
        assertEquals(listOf(StartEngine, Report(RecorderProblem.NotRunning)), effects)

        effects.clear()
        on(RecorderEvent.Start)
        on(RecorderEvent.Stop)
        on(RecorderEvent.StartFailed(RecorderProblem.NotRunning))
        assertEquals(Idle, state)
        assertEquals(listOf<RecorderEffect>(StartEngine), effects)
    }

    @Test
    fun `a failure that overtakes the start ends it`() {
        on(RecorderEvent.Start)
        on(RecorderEvent.Failed(RecorderProblem.ReadFailed))
        on(RecorderEvent.Started)
        assertEquals(Stopping, state)
        assertEquals(listOf(StartEngine, Report(RecorderProblem.ReadFailed), StopEngine(discard = true)), effects)
    }

    @Test
    fun `when Shizuku stops, what was recorded is kept`() {
        record()
        on(RecorderEvent.Failed(RecorderProblem.ShizukuStopped))
        assertEquals(Stopping, state)
        assertEquals(listOf(StopEngine(discard = false), Report(RecorderProblem.ShizukuStopped)), effects)
    }

    @Test
    fun `silence is not kept`() {
        record()
        on(RecorderEvent.Failed(RecorderProblem.NoSound))
        assertEquals(listOf(StopEngine(discard = true), Report(RecorderProblem.NoSound)), effects)
    }

    @Test
    fun `nothing disturbs the finishing of a file`() {
        record()
        on(RecorderEvent.Stop)
        effects.clear()
        on(RecorderEvent.Failed(RecorderProblem.ShizukuStopped))
        on(RecorderEvent.Start)
        on(RecorderEvent.CallHeld)
        assertEquals(Stopping, state)
        assertEquals(emptyList<RecorderEffect>(), effects)
    }

    @Test
    fun `only a start leaves idle`() {
        on(RecorderEvent.Stop)
        on(RecorderEvent.CallEnded)
        on(RecorderEvent.Started)
        on(RecorderEvent.Failed(RecorderProblem.ReadFailed))
        assertEquals(Idle, state)
        assertEquals(emptyList<RecorderEffect>(), effects)
    }
}
