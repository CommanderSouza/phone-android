// SPDX-License-Identifier: GPL-3.0-or-later
package local.phone.recording

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import org.fossify.commons.dialogs.ConfirmationDialog
import org.fossify.commons.extensions.launchViewIntent
import org.fossify.commons.extensions.notificationManager
import org.fossify.commons.extensions.toast
import org.fossify.phone.R
import rikka.shizuku.Shizuku

/** Says in plain words why a call is not recorded, and what to do about it. */
object RecorderNotice {
    private const val CHANNEL = "call_recording"
    private const val NOTIFICATION_ID = 43
    private const val SHIZUKU_SITE = "https://shizuku.rikka.app/"

    fun text(problem: RecorderProblem): Int = when (problem) {
        RecorderProblem.NotInstalled -> R.string.recorder_not_installed
        RecorderProblem.NotRunning -> R.string.recorder_not_running
        RecorderProblem.NotAllowed -> R.string.recorder_not_allowed
        RecorderProblem.NoAnswer -> R.string.recorder_no_answer
        RecorderProblem.NoFolder -> R.string.recorder_no_folder
        RecorderProblem.NoStart -> R.string.recorder_no_start
        RecorderProblem.NoSound -> R.string.recorder_no_sound
        RecorderProblem.ReadFailed -> R.string.recorder_read_failed
        RecorderProblem.ShizukuStopped -> R.string.recorder_shizuku_stopped
        RecorderProblem.Damaged -> R.string.recorder_damaged
    }

    /** During a call: a toast for whoever looks at the screen, and a notification for whoever does not. */
    fun show(context: Context, problem: RecorderProblem) {
        val text = context.getString(text(problem))
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        val manager = context.notificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.call_recording), NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null) }
        )
        val settings = PendingIntent.getActivity(
            context, 0, Intent(context, RecorderSettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE
        )
        manager.notify(
            NOTIFICATION_ID,
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.sym_error)
                .setColor(context.getColor(R.color.escale_primary))
                .setContentTitle(context.getString(R.string.recorder_problem_title))
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(settings)
                .setAutoCancel(true)
                .build()
        )
    }

    /** Explains what Shizuku lacks and offers the way there. [onAllowed]: once the user has let Phone in. */
    fun help(activity: Activity, problem: RecorderProblem, onAllowed: () -> Unit) {
        val asks = problem == RecorderProblem.NotAllowed && ShizukuLink.canAsk()
        val button = when {
            problem == RecorderProblem.NotInstalled -> R.string.recorder_get_shizuku
            asks -> R.string.recorder_allow
            else -> R.string.recorder_open_shizuku
        }
        ConfirmationDialog(
            activity, messageId = text(problem), positive = button, negative = R.string.cancel, dialogTitle = activity.getString(R.string.call_recording)
        ) {
            when {
                problem == RecorderProblem.NotInstalled -> activity.launchViewIntent(SHIZUKU_SITE)
                asks -> ask(onAllowed)
                else -> open(activity)
            }
        }
    }

    fun open(activity: Activity) {
        val intent = ShizukuLink.manager(activity)?.let(activity.packageManager::getLaunchIntentForPackage)
        if (intent == null) activity.toast(R.string.recorder_not_installed) else activity.startActivity(intent)
    }

    private fun ask(onAllowed: () -> Unit) {
        Shizuku.addRequestPermissionResultListener(object : Shizuku.OnRequestPermissionResultListener {
            override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                Shizuku.removeRequestPermissionResultListener(this)
                if (grantResult == PackageManager.PERMISSION_GRANTED) onAllowed()
            }
        })
        runCatching { Shizuku.requestPermission(0) }.onFailure { RecorderLog.w("Shizuku did not ask", it) }
    }
}
