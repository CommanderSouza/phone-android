/*
 * ShizuCallRecorder: FOSS Call recording powered through ADB/Shizuku!
 *  Copyright (C) 2026-present kitsumed (Med)
 *  This software is licensed under the GNU General Public License v3 or later, with additional terms as permitted under Section 7.
 *  The full license text is available in the LICENSE file at the root of this project.
 *  This software is distributed WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 *
 *  Modified in 2026 for Phone (local.phone.android), which is not affiliated with the original: Opus and AAC only, moved to its package.
 */

package local.phone.recording.plan

import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer

/**
 * The audio codecs supported by the app.
 *
 * @property key                Value used in SharedPreferences to identify the codec.
 * @property bitRates           The bit rates to choose from, for one channel, in bps: standard, high and best.
 * @property outputFormat       [MediaMuxer.OutputFormat] constant for the output container.
 * @property mimeType           MIME type for SAF file creation. E.g. [MediaFormat.MIMETYPE_AUDIO_OPUS] or [MediaFormat.MIMETYPE_AUDIO_AAC].
 * @property containerExtension Output file extension including the dot (e.g. ".ogg").
 * @property profile            Optional codec profile [MediaCodecInfo.CodecProfileLevel]. Null for OPUS. Currently only used for AAC variants.
 * @property minStereoBitRate   Optional minimum bit rate for stereo audio. Stereo often requires higher bitrate to prevent encoding issues.
 */
enum class RecordingCodec(
    val key: String,
    val bitRates: List<Int>,
    val outputFormat: Int,
    val mimeType: String,
    val containerExtension: String,
    val profile: Int? = null,
    val minStereoBitRate: Int? = null,
) {
    OPUS(
        key = "opus",
        bitRates = listOf(16_000, 32_000, 64_000),
        outputFormat = MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG,
        mimeType = MediaFormat.MIMETYPE_AUDIO_OPUS,
        containerExtension = ".ogg",
        // Lower bitrate create "mono" files or weird bugs.
        // https://wiki.xiph.org/Opus_Recommended_Settings#:~:text=Bandwidth%20Transition%20Thresholds,-The
        minStereoBitRate = 32_000,
    ),
    AAC(
        key = "aac",
        bitRates = listOf(32_000, 64_000, 80_000),
        outputFormat = MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
        mimeType = MediaFormat.MIMETYPE_AUDIO_AAC,
        containerExtension = ".m4a",
        profile = MediaCodecInfo.CodecProfileLevel.AACObjectLC,
        // Can go 32_000, but there is a lot of sound quality issues.
        minStereoBitRate = 64_000,
    );

    /**
     * Applies codec-specific settings to the provided [MediaFormat].
     *
     * @param format The [MediaFormat] to which codec-specific settings will be applied.
     */
    fun applyCodecFormat(format: MediaFormat) {
        if (mimeType == MediaFormat.MIMETYPE_AUDIO_AAC) {
            // For AAC, set the profile if specified
            profile?.let { format.setInteger(MediaFormat.KEY_AAC_PROFILE, it) }
        }
    }

    companion object {
        /**
         * Returns the RecordingCodec corresponding to the given key.
         * @param key The key representing the desired codec.
         * @returns The codec, if none is found, it defaults to OPUS.
         */
        fun fromKey(key: String?): RecordingCodec {
            return entries.find { it.key == key } ?: OPUS // Default to OPUS if not found
        }
    }
}
