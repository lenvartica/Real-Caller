package com.example.telephony

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import com.example.R

class CallNotificationManager(private val context: Context) {

    companion object {
        const val CHANNEL_INCOMING_CALLS = "real_caller_incoming_calls"
        const val CHANNEL_ONGOING_CALLS = "real_caller_ongoing_calls"
        const val CHANNEL_MISSED_CALLS = "real_caller_missed_calls"

        const val CALL_NOTIFICATION_ID = 4101
        const val MISSED_NOTIFICATION_BASE_ID = 4200

        const val ACTION_ANSWER = "com.example.telephony.ACTION_ANSWER"
        const val ACTION_DECLINE = "com.example.telephony.ACTION_DECLINE"
        const val ACTION_HANG_UP = "com.example.telephony.ACTION_HANG_UP"
        const val EXTRA_CALL_ID = "extra_call_id"
    }

    private val notificationManager: NotificationManager?
        get() = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    @Volatile
    private var activeIncomingChannelId: String = CHANNEL_INCOMING_CALLS

    fun ensureChannelsCreated(customRingtoneUri: String? = null) {
        val nm = notificationManager ?: return
        runCatching {
            val resolvedRingtoneUri = customRingtoneUri?.takeIf { it.isNotBlank() }?.let {
                runCatching { Uri.parse(it) }.getOrNull()
            } ?: runCatching { RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE) }.getOrNull()

            val incomingChannelId = if (!customRingtoneUri.isNullOrBlank()) {
                "${CHANNEL_INCOMING_CALLS}_${(customRingtoneUri.hashCode() and 0x7FFFFFFF).toString(16)}"
            } else {
                CHANNEL_INCOMING_CALLS
            }
            activeIncomingChannelId = incomingChannelId

            val ringtoneAudioAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val incomingChannel = NotificationChannel(
                incomingChannelId,
                context.getString(R.string.channel_incoming_calls),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "High-priority full-screen alerts for incoming cellular calls"
                setSound(resolvedRingtoneUri, ringtoneAudioAttrs)
                enableVibration(true)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }

            val ongoingChannel = NotificationChannel(
                CHANNEL_ONGOING_CALLS,
                context.getString(R.string.channel_ongoing_calls),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Persistent status bar notification during an active call"
                setShowBadge(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }

            val missedChannel = NotificationChannel(
                CHANNEL_MISSED_CALLS,
                context.getString(R.string.channel_missed_calls),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifications for missed incoming calls"
            }

            nm.createNotificationChannels(
                listOf(incomingChannel, ongoingChannel, missedChannel)
            )
        }
    }

    fun showIncomingCallNotification(call: ActiveCallInfo) {
        val nm = notificationManager ?: return
        ensureChannelsCreated()

        val fullScreenIntent = Intent(context, CallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_NO_USER_ACTION
            putExtra(EXTRA_CALL_ID, call.callId)
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            context,
            100,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val answerIntent = Intent(context, DialerActionReceiver::class.java).apply {
            action = ACTION_ANSWER
            putExtra(EXTRA_CALL_ID, call.callId)
        }
        val answerPendingIntent = PendingIntent.getBroadcast(
            context,
            101,
            answerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val declineIntent = Intent(context, DialerActionReceiver::class.java).apply {
            action = ACTION_DECLINE
            putExtra(EXTRA_CALL_ID, call.callId)
        }
        val declinePendingIntent = PendingIntent.getBroadcast(
            context,
            102,
            declineIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val caller = Person.Builder()
            .setName(call.displayName)
            .setImportant(true)
            .build()

        val subtitle = buildString {
            append(call.simLabel ?: "Incoming call")
            if (call.isWifiCall) append(" · Wi-Fi")
        }

        val notification = NotificationCompat.Builder(context, activeIncomingChannelId)
            .setSmallIcon(android.R.drawable.sym_call_incoming)
            .setContentTitle(call.displayName)
            .setContentText(subtitle)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(fullScreenPendingIntent)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .addPerson(caller)
            .setStyle(
                NotificationCompat.CallStyle.forIncomingCall(
                    caller,
                    declinePendingIntent,
                    answerPendingIntent
                )
            )
            .build()

        if (RoleAndPermissionHelper.hasPostNotificationsPermission(context)) {
            runCatching { nm.notify(CALL_NOTIFICATION_ID, notification) }
        }
    }

    fun showOngoingCallNotification(call: ActiveCallInfo) {
        val nm = notificationManager ?: return
        ensureChannelsCreated()

        val contentIntent = Intent(context, CallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_CALL_ID, call.callId)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            200,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val hangupIntent = Intent(context, DialerActionReceiver::class.java).apply {
            action = ACTION_HANG_UP
            putExtra(EXTRA_CALL_ID, call.callId)
        }
        val hangupPendingIntent = PendingIntent.getBroadcast(
            context,
            201,
            hangupIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val caller = Person.Builder()
            .setName(call.displayName)
            .setImportant(true)
            .build()

        val stateText = buildString {
            append(call.state.displayLabel)
            if (call.isWifiCall) append(" · Wi-Fi")
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ONGOING_CALLS)
            .setSmallIcon(android.R.drawable.stat_sys_phone_call)
            .setContentTitle(call.displayName)
            .setContentText(stateText)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setContentIntent(contentPendingIntent)
            .addPerson(caller)
            .setStyle(
                NotificationCompat.CallStyle.forOngoingCall(
                    caller,
                    hangupPendingIntent
                )
            )

        if (call.connectTimeMillis > 0L && call.state == CallLifecycleState.ACTIVE) {
            builder.setUsesChronometer(true).setWhen(call.connectTimeMillis)
        }

        if (RoleAndPermissionHelper.hasPostNotificationsPermission(context)) {
            runCatching { nm.notify(CALL_NOTIFICATION_ID, builder.build()) }
        }
    }

    fun showMissedCallNotification(call: ActiveCallInfo) {
        val nm = notificationManager ?: return
        if (!RoleAndPermissionHelper.hasPostNotificationsPermission(context)) return
        ensureChannelsCreated()
        val openAppIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent()
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            300,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_MISSED_CALLS)
            .setSmallIcon(android.R.drawable.sym_call_missed)
            .setContentTitle("Missed call")
            .setContentText(call.displayName)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .build()

        val id = MISSED_NOTIFICATION_BASE_ID + (call.number.hashCode() and 0xFF)
        runCatching { nm.notify(id, notification) }
    }

    fun cancelCallNotification() {
        runCatching { notificationManager?.cancel(CALL_NOTIFICATION_ID) }
    }
}
