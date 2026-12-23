/*
 * ShizuCallRecorder: FOSS Call recording powered through ADB/Shizuku!
 *  Copyright (C) 2026-present kitsumed (Med)
 *  This software is licensed under the GNU General Public License v3 or later, with additional terms as permitted under Section 7.
 *  The full license text is available in the LICENSE file at the root of this project.
 *  This software is distributed WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 *
 *  Modified in 2026 for Phone (local.phone.android), which is not affiliated with the original: with the captures of each source beside it (from RecordingPlanResolver), without REMOTE_SUBMIX.
 */

package local.phone.recording.plan

import android.media.MediaRecorder.AudioSource
import androidx.annotation.StringRes
import org.fossify.phone.R

/**
 * What to record from.
 *
 * @param phone The captures of a normal call: the first one, and the second one mixed with it.
 * @param voip The same for a call that takes the audio path of internet calls, as Wi-Fi calls do on some phones.
 */
enum class RecordingSource(
    val key: String,
    @param:StringRes val title: Int,
    private val phone: Pair<CapturePlan, CapturePlan?>,
    private val voip: Pair<CapturePlan, CapturePlan?>,
) {
    VOICE_CALL(
        key = "voice-call",
        title = R.string.recording_source_voice_call,
        phone = CapturePlan.AudioRecord(AudioSource.VOICE_CALL) to null,
        voip = CapturePlan.AudioRecord(AudioSource.VOICE_COMMUNICATION) to CapturePlan.AudioPlayback,
    ),
    UPLINK_DOWNLINK(
        key = "uplink-downlink",
        title = R.string.recording_source_uplink_downlink,
        phone = CapturePlan.AudioRecord(AudioSource.VOICE_UPLINK) to CapturePlan.AudioRecord(AudioSource.VOICE_DOWNLINK),
        voip = CapturePlan.AudioRecord(AudioSource.VOICE_COMMUNICATION) to CapturePlan.AudioPlayback,
    ),
    MIC_VOICE_COMMUNICATION_DOWNLINK(
        key = "mic-voice-communication-downlink",
        title = R.string.recording_source_mic_communication_downlink,
        phone = CapturePlan.AudioRecord(AudioSource.VOICE_COMMUNICATION) to CapturePlan.AudioRecord(AudioSource.VOICE_DOWNLINK),
        voip = CapturePlan.AudioRecord(AudioSource.VOICE_COMMUNICATION) to CapturePlan.AudioPlayback,
    ),
    MIC_VOICE_RECOGNITION_DOWNLINK(
        key = "mic-voice-recognition-downlink",
        title = R.string.recording_source_mic_recognition_downlink,
        phone = CapturePlan.AudioRecord(AudioSource.VOICE_RECOGNITION) to CapturePlan.AudioRecord(AudioSource.VOICE_DOWNLINK),
        voip = CapturePlan.AudioRecord(AudioSource.VOICE_RECOGNITION) to CapturePlan.AudioPlayback,
    ),
    MIC_VOICE_COMMUNICATION(
        key = "mic-voice-communication",
        title = R.string.recording_source_mic_communication,
        phone = CapturePlan.AudioRecord(AudioSource.VOICE_COMMUNICATION) to null,
        voip = CapturePlan.AudioRecord(AudioSource.VOICE_COMMUNICATION) to null,
    ),
    MIC_VOICE_RECOGNITION(
        key = "mic-voice-recognition",
        title = R.string.recording_source_mic_recognition,
        phone = CapturePlan.AudioRecord(AudioSource.VOICE_RECOGNITION) to null,
        voip = CapturePlan.AudioRecord(AudioSource.VOICE_RECOGNITION) to null,
    ),
    UPLINK(
        key = "uplink",
        title = R.string.recording_source_uplink,
        phone = CapturePlan.AudioRecord(AudioSource.VOICE_UPLINK) to null,
        voip = CapturePlan.AudioRecord(AudioSource.VOICE_COMMUNICATION) to null,
    ),
    DOWNLINK(
        key = "downlink",
        title = R.string.recording_source_downlink,
        phone = CapturePlan.AudioRecord(AudioSource.VOICE_DOWNLINK) to null,
        voip = CapturePlan.AudioPlayback to null,
    );

    /** Two captures can go to the left and the right side of a stereo file. */
    val canSplit get() = phone.second != null

    /**
     * @param split One side of the call per channel, for a source that has both apart.
     * @param quality Bits per second for one channel.
     */
    fun plan(codec: RecordingCodec, quality: Int, split: Boolean, isVoip: Boolean): RecordingPlan {
        val (primary, secondary) = if (isVoip) voip else phone
        val stereo = split && canSplit
        return RecordingPlan(
            primary = primary,
            secondary = secondary,
            isAudioChannelSplitEnabled = stereo,
            codec = codec,
            bitrate = if (stereo) quality * 2 else quality,
        )
    }

    companion object {
        fun fromKey(key: String?): RecordingSource = entries.find { it.key == key } ?: VOICE_CALL
    }
}
