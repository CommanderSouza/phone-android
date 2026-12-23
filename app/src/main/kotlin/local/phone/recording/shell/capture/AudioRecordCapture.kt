/*
 * ShizuCallRecorder: FOSS Call recording powered through ADB/Shizuku!
 *  Copyright (C) 2026-present kitsumed (Med)
 *  This software is licensed under the GNU General Public License v3 or later, with additional terms as permitted under Section 7.
 *  The full license text is available in the LICENSE file at the root of this project.
 *  This software is distributed WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 *
 *  Modified in 2026 for Phone (local.phone.android), which is not affiliated with the original: without the workaround for Android 11.
 */

/*
 * This script was inspired by scrcpy audio record implementation.
 * Last checked commit: https://github.com/Genymobile/scrcpy/blob/19c1261d2e2cbf2b5e6a71a8b64cc1dd3ede06ac/server/src/main/java/com/genymobile/scrcpy/audio/AudioDirectCapture.java
*/

package local.phone.recording.shell.capture

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import local.phone.recording.plan.CapturePlan
import local.phone.recording.shell.AudioConfig
import local.phone.recording.shell.utils.FakeContext
import local.phone.recording.shell.utils.ShellWorkarounds
import local.phone.recording.RecorderLog
import java.nio.ByteBuffer


/**
 * Implementation of [IAudioCapture] using [AudioRecord] API and the physical/fake hardware inputs.
 *
 * Note: Android has concurrent audio restrictions that silence a capture source when triggered. Normal apps would hit this when capturing VOICE_COM during call.
 * However (Android 11+), we run with the shell UID (2000) and have CAPTURE_AUDIO_OUTPUT permission, which allows us to bypass this restriction.
 * As of Android 11, CAPTURE_AUDIO_OUTPUT act as the bypass for this restriction, so we are not affected.
 * Android 17+ seems to be slowly migrating this to a new perm BYPASS_CONCURRENT_RECORD_AUDIO_RESTRICTION.
 * Source: https://cs.android.com/android/platform/superproject/+/android17-release:frameworks/av/services/audiopolicy/service/AudioPolicyInterfaceImpl.cpp;l=880-889
 *
 * @property plan The [CapturePlan.AudioRecord] configuration for this audio capture instance.
 */
class AudioRecordCapture(override val plan: CapturePlan.AudioRecord) : IAudioCapture<CapturePlan.AudioRecord> {
    private var recorder: AudioRecord? = null

    override fun start() = startRecording()

    override fun read(buffer: ByteBuffer, size: Int): Int {
        val currentRecorder = recorder ?: return -1
        return currentRecorder.read(buffer, size, AudioRecord.READ_BLOCKING)
    }


    override fun stop() {
        val rec = recorder
        recorder = null // Clear reference immediately to prevent double-stops

        try {
            rec?.let {
                // Ensure we only call stop() if the recorder is initialized and currently recording to avoid IllegalStateException.
                if (it.state == AudioRecord.STATE_INITIALIZED && it.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    it.stop()
                }
            }
        } catch (e: Exception) {
            RecorderLog.e("Error while stopping AudioRecord", e)
            throw e
        } finally {
            rec?.release()
        }
    }

    override fun isCaptureSilenced(): Boolean {
        return recorder?.activeRecordingConfiguration?.isClientSilenced == true
    }

    /**
     * Create an [AudioRecord] instance and start recording audio.
     * @throws IllegalStateException if the [AudioRecord] instance is null after initialization attempts,
     *         meaning we failed to create a valid audio capture instance.
     */
    private fun startRecording() {
        try {
            recorder = createAudioRecord(plan.audioSource)
        } catch (e: NullPointerException) {
            // Creating an AudioRecord using an AudioRecord.Builder does not work on Vivo phones / maybe other OEMs:
            // - https://github.com/Genymobile/scrcpy/issues/3805
            // - https://github.com/Genymobile/scrcpy/pull/3862
            RecorderLog.w("AudioRecord.Builder failed (NullPointerException). Attempting fallback, creating AudioRecord manually with reflection.", e)
            recorder = ShellWorkarounds.createAudioRecordViaReflection(plan.audioSource, AudioConfig.SAMPLE_RATE, AudioConfig.CAPTURE_CHANNEL_CONFIG, AudioConfig.CAPTURE_CHANNEL_COUNT, AudioConfig.CAPTURE_CHANNEL_CONFIG, AudioConfig.PCM_ENCODING)
        }

        recorder?.startRecording() ?: throw IllegalStateException("AudioRecord is null after initialization attempts")
    }

    /**
     * Creates an [AudioRecord] instance using the standard [AudioRecord.Builder] API.
     *
     * @param audioSource The audio source to capture from.
     * @return A configured [AudioRecord] instance.
     */
    @SuppressLint("MissingPermission")
    private fun createAudioRecord(audioSource: Int): AudioRecord {
        val builder = AudioRecord.Builder()

        builder.setContext(FakeContext.get())

        builder.setAudioSource(audioSource)

        // Privacy Sensitive flag prevent concurrent capture of normal apps for microphone, this may result in the third-party call app receiving silence from the microphone.
        // We are not affected by this as shell has the special permissions that bypass concurrent capture logic, but privacy may still default to true, so we set false.
        when (audioSource) {
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.CAMCORDER,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.UNPROCESSED,
            MediaRecorder.AudioSource.VOICE_PERFORMANCE -> {
                builder.setPrivacySensitive(false)
            }
        }

        builder.setAudioFormat(
            AudioFormat.Builder()
                .setEncoding(AudioConfig.PCM_ENCODING)
                .setSampleRate(AudioConfig.SAMPLE_RATE)
                .setChannelMask(AudioConfig.CAPTURE_CHANNEL_CONFIG)
                .build()
        )

        val minBufferSize = AudioRecord.getMinBufferSize(AudioConfig.SAMPLE_RATE, AudioConfig.CAPTURE_CHANNEL_CONFIG, AudioConfig.PCM_ENCODING)
        if (minBufferSize > 0) {
            builder.setBufferSizeInBytes(8 * minBufferSize)
        }

        return builder.build()
    }
}
