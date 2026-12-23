/*
 * ShizuCallRecorder: FOSS Call recording powered through ADB/Shizuku!
 *  Copyright (C) 2026-present kitsumed (Med)
 *  This software is licensed under the GNU General Public License v3 or later, with additional terms as permitted under Section 7.
 *  The full license text is available in the LICENSE file at the root of this project.
 *  This software is distributed WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 *
 *  Modified in 2026 for Phone (local.phone.android), which is not affiliated with the original: records only, runs no commands.
 */

package local.phone.recording.shell

import android.content.Context
import android.os.Binder
import android.os.ParcelFileDescriptor
import androidx.annotation.Keep
import local.phone.recording.IRecorderCallback
import local.phone.recording.IRecorderService
import local.phone.recording.plan.RecordingPlan
import local.phone.recording.shell.ShellRecordingEngine
import local.phone.recording.shell.utils.ShellWorkarounds
import local.phone.recording.RecorderLog
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

/**
 * RecorderService runs inside the privileged shell process (UID 2000 or 0) managed by Shizuku.
 *
 * Shizuku requirements:
 *  - Must have a no-arg constructor AND a single-Context constructor (Shizuku v13+).
 *  - Must be annotated with [@Keep] so ProGuard/R8 does not remove/rename the class.
 *  - [destroy] must call [kotlin.system.exitProcess] to terminate the shell process when Shizuku asks.
 */
@Keep
class RecorderService : IRecorderService.Stub {

    private val isInitialized = AtomicBoolean(false)
    private val recordingEngine by lazy { ShellRecordingEngine() }

    // ---- Shizuku-required constructors

    /**
     * No-arg constructor required by older versions of Shizuku.
     */
    @Keep
    constructor() : this(null)

    /**
     * Context constructor required by Shizuku v13+ for user-service instantiation.
     *
     * @param context [android.content.Context] provided by Shizuku, or null on older versions.
     */
    @Keep
    constructor(context: Context?)
    
    /**
     * Ensure the shell service thread is initialized. Should generally be called in every method.
     */
    private fun ensureInitialized() {
        if (isInitialized.compareAndSet(false, true)) {
            RecorderLog.d("RecorderService is running its first initialization, running as UID ${android.os.Process.myUid()}")
            ShellWorkarounds.apply()
            RecorderLog.d("Applied workarounds to replicate a valid app (shell) ActivityThread context")
        } else {
            RecorderLog.d("RecorderService already initialized")
        }
    }

    // -------- IRecorderService AIDL implementation

    override fun startRecording(
        outputFile: ParcelFileDescriptor,
        plan: RecordingPlan,
        callback: IRecorderCallback
    ) = clearIdentity {
        ensureInitialized()
        recordingEngine.start(
            outputFile = outputFile,
            plan = plan,
            callback = callback
        )
    }

    override fun stopRecording() = clearIdentity {
        ensureInitialized()
        recordingEngine.stop()
    }

    override fun pauseRecording() = clearIdentity {
        ensureInitialized()
        recordingEngine.pause()
    }

    override fun resumeRecording() = clearIdentity {
        ensureInitialized()
        recordingEngine.resume()
    }

    /**
     * Called by Shizuku when it wants to shut down this user service.
     * @see IRecorderService.destroy
     */
    override fun destroy() {
        RecorderLog.i("RecorderService.destroy() – terminating shell process")
        stopRecording()
        exitProcess(0)
    }

    /**
     * Clears the calling identity and work source for the duration of the provided block, restoring them afterward.
     *
     * @param block The code block to execute with cleared identity and work source.
     * @return The result of the block execution.
     */
    private inline fun <T> clearIdentity(block: () -> T): T {
        /*
            NOTE: This is not always needed but here to be safe. Without it, AudioRecord createRecord() log warnings
            about mismatching UID ("createRecord uid 2000 tried to pass itself off as 10176") on AOSP, which may cause failure on other OEMs.
            In other cases, some permission checks fully fails, for example, for the AudioPlayback workaround via AudioPolicy, createAudioRecordSink
            checks the calling UID at a lower-level and fails.
         */
        val identityToken = Binder.clearCallingIdentity()
        val workSourceToken = Binder.clearCallingWorkSource()
        try {
            return block()
        } finally {
            Binder.restoreCallingWorkSource(workSourceToken)
            Binder.restoreCallingIdentity(identityToken)
        }
    }
}
