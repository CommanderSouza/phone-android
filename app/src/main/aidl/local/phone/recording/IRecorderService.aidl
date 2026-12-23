/*
 * ShizuCallRecorder: FOSS Call recording powered through ADB/Shizuku!
 *  Copyright (C) 2026-present kitsumed (Med)
 *  This software is licensed under the GNU General Public License v3 or later, with additional terms as permitted under Section 7.
 *  The full license text is available in the LICENSE file at the root of this project.
 *  This software is distributed WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 *
 *  Modified in 2026 for Phone (local.phone.android), which is not affiliated with the original: recording only.
 */

package local.phone.recording;

import android.os.ParcelFileDescriptor;
import local.phone.recording.IRecorderCallback;
import local.phone.recording.plan.RecordingPlan;

interface IRecorderService {
    /**
     * Starts a recording session.
     *
     * The application provides the already-open output file descriptor,
     * the shell process owns the capture/processing/encoding/
     * output pipeline for the lifetime of the recording.
     *
     * @param outputFile The writable descriptor for the recording file.
     * @param plan The recording configuration.
     * @param callback The callback interface for recording events.
     */
    void startRecording(
        in ParcelFileDescriptor outputFile,
        in RecordingPlan plan,
        in IRecorderCallback callback
    ) = 1;

    /**
     * Stops the active recording session and finalizes the output.
     */
    void stopRecording() = 2;

    /**
     * Pauses the active recording session.
     */
    void pauseRecording() = 3;

    /**
     * Resumes the active recording session.
     */
    void resumeRecording() = 4;

    /**
     * Called by Shizuku when it wants to shut down this user service.
     * MUST call [kotlin.system.exitProcess] so the entire shell process is terminated.
     * This is the special transaction code used by Shizuku to "destroy" the process.
     */
    void destroy() = 16777114;
}
