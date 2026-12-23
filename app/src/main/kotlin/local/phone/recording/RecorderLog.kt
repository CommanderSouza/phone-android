// SPDX-License-Identifier: GPL-3.0-or-later
package local.phone.recording

import android.util.Log

/** The recorder's lines in the system log, from the app and from the helper that Shizuku starts. No numbers or names. */
object RecorderLog {
    private const val TAG = "CallRecorder"

    fun d(message: String) {
        Log.d(TAG, message)
    }

    fun i(message: String) {
        Log.i(TAG, message)
    }

    fun w(message: String, error: Throwable? = null) {
        Log.w(TAG, message, error)
    }

    fun e(message: String, error: Throwable? = null) {
        Log.e(TAG, message, error)
    }
}
