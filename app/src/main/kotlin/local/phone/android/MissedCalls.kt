package local.phone.android

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CallLog.Calls
import android.telecom.TelecomManager
import androidx.core.content.IntentCompat
import org.fossify.commons.extensions.formatPhoneNumber
import org.fossify.commons.extensions.notificationManager
import org.fossify.commons.helpers.SimpleContactsHelper
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.phone.R
import org.fossify.phone.activities.DialerActivity
import org.fossify.phone.activities.MainActivity
import org.fossify.phone.extensions.config
import org.fossify.phone.helpers.CallContactAvatarHelper
import org.fossify.phone.helpers.RecentsHelper
import org.fossify.phone.models.CallContact
import org.fossify.phone.models.RecentCall

/**
 * The notification of missed calls. Android leaves it to the default phone app if that has this receiver, and else shows
 * its own, in a fixed color and without the names of private contacts. It also tells here when the calls were seen.
 */
class MissedCalls : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelecomManager.ACTION_SHOW_MISSED_CALLS_NOTIFICATION) return
        val count = intent.getIntExtra(TelecomManager.EXTRA_NOTIFICATION_COUNT, 0)
        if (count == 0) {
            context.notificationManager.cancel(NOTIFICATION)
            return
        }

        val seen = IntentCompat.getParcelableExtra(intent, CLEAR, PendingIntent::class.java)
        val pending = goAsync()
        RecentsHelper(context).getRecentCalls { calls ->
            ensureBackgroundThread {
                try {
                    val missed = calls.filter { it.type == Calls.MISSED_TYPE }.take(count)
                    if (missed.isNotEmpty()) show(context, count, missed, seen)
                } finally {
                    pending.finish()
                }
            }
        }
    }

    private fun show(context: Context, count: Int, missed: List<RecentCall>, seen: PendingIntent?) {
        val manager = context.notificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.missed_calls), NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null) }
        )

        val callers = missed.groupBy { it.phoneNumber }.values
        val names = callers.map { calls -> context.name(calls.first()) + if (calls.size > 1) " (${calls.size})" else "" }
        val open = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val builder = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_call_missed_vector)
            .setColor(context.getColor(R.color.escale_primary))
            .setContentTitle(context.resources.getQuantityString(R.plurals.missed_calls, count, count))
            .setContentText(names.joinToString())
            .setCategory(Notification.CATEGORY_MISSED_CALL)
            .setWhen(missed.first().startTS)
            .setShowWhen(true)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(context, OPEN, open, FLAGS))
            .setDeleteIntent(seen)

        val call = missed.first()
        if (callers.size > 1) {
            builder.setStyle(Notification.InboxStyle().also { style -> names.take(LINES).forEach(style::addLine) })
        } else if (!call.isUnknownNumber) {
            val photo = CallContactAvatarHelper(context).getCallContactAvatar(CallContact(call.name, call.photoUri, call.phoneNumber, ""))
            builder.setLargeIcon(photo ?: SimpleContactsHelper(context).getContactLetterIcon(context.name(call)))
            val back = Intent(Intent.ACTION_CALL, Uri.fromParts("tel", call.phoneNumber, null), context, DialerActivity::class.java)
            val write = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", call.phoneNumber, null))
            for ((code, title, action) in listOf(Triple(CALL, R.string.call_back, back), Triple(WRITE, R.string.write_message, write))) {
                val button = PendingIntent.getActivity(context, code, action.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), FLAGS)
                builder.addAction(Notification.Action.Builder(null, context.getString(title), button).build())
            }
        }

        // Without the permission Android leaves it out by itself
        @SuppressLint("MissingPermission")
        manager.notify(NOTIFICATION, builder.build())
    }

    private companion object {
        // TelecomManager.EXTRA_CLEAR_MISSED_CALLS_INTENT, which the SDK leaves out
        const val CLEAR = "android.telecom.extra.CLEAR_MISSED_CALLS_INTENT"
        const val CHANNEL = "missed_calls"
        const val NOTIFICATION = 43
        const val OPEN = 10
        const val CALL = 11
        const val WRITE = 12
        const val LINES = 6
        const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    }
}

/** The name to show for the one who called, or their number. */
internal fun Context.name(call: RecentCall) = when {
    call.isUnknownNumber -> getString(R.string.unknown_caller)
    call.name == call.phoneNumber && config.formatPhoneNumbers -> call.phoneNumber.formatPhoneNumber()
    else -> call.name
}
