/*
 * ShizuCallRecorder: FOSS Call recording powered through ADB/Shizuku!
 *  Copyright (C) 2026-present kitsumed (Med)
 *  This software is licensed under the GNU General Public License v3 or later, with additional terms as permitted under Section 7.
 *  The full license text is available in the LICENSE file at the root of this project.
 *  This software is distributed WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 *
 *  Modified in 2026 for Phone (local.phone.android), which is not affiliated with the original: one way, so the recorder never waits for the app.
 */

package local.phone.recording;

import local.phone.recording.plan.RecordingFailure;

/**
 * Callback interface for receiving recording session events on the shell-side.
 */
interface IRecorderCallback {
    /**
     * Reports a failure of the active recording session. The session should be considered invalid/ended if received.
     *
     * This callback is associated with the recording session that supplied it
     * to startRecording().
     */
    oneway void onRecordingFailure(in RecordingFailure error);
}
