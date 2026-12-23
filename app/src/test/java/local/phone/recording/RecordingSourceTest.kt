// SPDX-License-Identifier: GPL-3.0-or-later
package local.phone.recording

import android.media.MediaRecorder.AudioSource
import local.phone.recording.plan.CapturePlan
import local.phone.recording.plan.RecordingCodec
import local.phone.recording.plan.RecordingSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingSourceTest {
    @Test
    fun `a normal call is one mono capture of both sides`() {
        val plan = RecordingSource.VOICE_CALL.plan(RecordingCodec.OPUS, 16_000, split = true, isVoip = false)
        assertEquals(CapturePlan.AudioRecord(AudioSource.VOICE_CALL), plan.primary)
        assertNull(plan.secondary)
        assertFalse(plan.isAudioChannelSplitEnabled)
        assertEquals(16_000, plan.bitrate)
    }

    @Test
    fun `each side gets its own channel and its own share of the bit rate`() {
        val plan = RecordingSource.UPLINK_DOWNLINK.plan(RecordingCodec.AAC, 32_000, split = true, isVoip = false)
        assertTrue(plan.isAudioChannelSplitEnabled)
        assertEquals(64_000, plan.bitrate)
    }

    @Test
    fun `an internet call is taken from the microphone and the playback`() {
        val plan = RecordingSource.VOICE_CALL.plan(RecordingCodec.OPUS, 16_000, split = false, isVoip = true)
        assertEquals(CapturePlan.AudioRecord(AudioSource.VOICE_COMMUNICATION), plan.primary)
        assertEquals(CapturePlan.AudioPlayback, plan.secondary)
    }

    @Test
    fun `every quality is enough for stereo`() {
        RecordingCodec.entries.forEach { codec -> codec.bitRates.forEach { assertTrue(it * 2 >= codec.minStereoBitRate!!) } }
    }

    @Test
    fun `an unknown key falls back`() {
        assertEquals(RecordingSource.VOICE_CALL, RecordingSource.fromKey("remote-submix"))
        assertEquals(RecordingCodec.OPUS, RecordingCodec.fromKey(null))
    }
}
