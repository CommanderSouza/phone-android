// SPDX-License-Identifier: GPL-3.0-or-later
package local.phone.recording

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.SystemClock
import local.phone.recording.shell.RecorderService
import org.fossify.phone.BuildConfig
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuProvider
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/** The connection to the installed Shizuku app, and to the recorder it runs for Phone. */
class ShizukuLink(private val context: Context, private val onDied: () -> Unit) {
    @Volatile
    private var link: Link? = null

    // The app's version, so that an update never talks to the recorder of the version before.
    private val service = Shizuku.UserServiceArgs(ComponentName(context, RecorderService::class.java))
        .daemon(false).tag("recorder").processNameSuffix("recorder").version(BuildConfig.VERSION_CODE)

    /** One run of the recorder. Its end is only news while it is the current one. */
    private inner class Link : ServiceConnection {
        val recorder = CompletableFuture<IRecorderService>()

        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            recorder.complete(IRecorderService.Stub.asInterface(binder))
        }

        override fun onServiceDisconnected(name: ComponentName) {
            if (link !== this) return
            link = null
            onDied()
        }
    }

    /** What is missing to record, or null. Shizuku reports a moment after Phone's own start, so this may wait for it. Not for the main thread. */
    fun awaitReady(): RecorderProblem? {
        val end = SystemClock.elapsedRealtime() + START_TIMEOUT_MS
        while (problem(context) == RecorderProblem.NotRunning && SystemClock.elapsedRealtime() < end) Thread.sleep(POLL_MS)
        return problem(context)
    }

    /** The running recorder, started when needed. Not for the main thread: Shizuku answers there. */
    fun connect(): IRecorderService {
        running()?.let { return it }
        val new = Link()
        link = new
        Shizuku.bindUserService(service, new)
        return new.recorder.get(ANSWER_TIMEOUT_S, TimeUnit.SECONDS)
    }

    fun running(): IRecorderService? = link?.recorder?.getNow(null)?.takeIf { it.asBinder().pingBinder() }

    /** Ends the recorder's process. */
    fun close() {
        val old = link ?: return
        link = null
        runCatching { Shizuku.unbindUserService(service, old, true) }.onFailure { RecorderLog.w("Shizuku did not end the recorder", it) }
    }

    companion object {
        private const val START_TIMEOUT_MS = 2_000L
        private const val POLL_MS = 100L
        private const val ANSWER_TIMEOUT_S = 15L

        fun problem(context: Context): RecorderProblem? = when {
            !Shizuku.pingBinder() -> if (manager(context) == null) RecorderProblem.NotInstalled else RecorderProblem.NotRunning
            !isAllowed() -> RecorderProblem.NotAllowed
            else -> null
        }

        /** The app that provides Shizuku: the original or a fork that takes its place. */
        fun manager(context: Context): String? = try {
            context.packageManager.getPermissionInfo(ShizukuProvider.PERMISSION, 0).packageName
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }

        /** Whether Shizuku can still ask the user. After a "never", only its own list of apps changes it. */
        fun canAsk() = runCatching { Shizuku.pingBinder() && !Shizuku.isPreV11() && !Shizuku.shouldShowRequestPermissionRationale() }.getOrDefault(false)

        private fun isAllowed() = runCatching { !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)
    }
}
