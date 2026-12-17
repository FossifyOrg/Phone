package org.fossify.phone.helpers

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager.IMPORTANCE_DEFAULT
import android.app.NotificationManager.IMPORTANCE_HIGH
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.telecom.Call
import android.widget.RemoteViews
import org.fossify.commons.extensions.notificationManager
import org.fossify.commons.extensions.setText
import org.fossify.commons.extensions.setVisibleIf
import org.fossify.phone.R
import org.fossify.phone.activities.CallActivity
import org.fossify.phone.models.CallContact
import org.fossify.phone.receivers.CallActionReceiver
import java.util.concurrent.atomic.AtomicInteger

class CallNotificationManager(private val context: Context) {
    companion object {
        private const val CALL_NOTIFICATION_ID = 42
        private const val ACCEPT_CALL_CODE = 0
        private const val DECLINE_CALL_CODE = 1
        private const val DISMISS_CALL_CODE = 2
        private val notificationRequestId = AtomicInteger(0)
        private val notificationLock = Any()

        fun isCallActiveOrRinging(state: Int?): Boolean {
            return state != null
                && state != Call.STATE_DISCONNECTED
                && state != Call.STATE_DISCONNECTING
        }
    }

    private val notificationManager = context.notificationManager
    private val callContactAvatarHelper = CallContactAvatarHelper(context)

    @SuppressLint("NewApi")
    fun setupNotification(lowPriority: Boolean = false) {
        val requestId = notificationRequestId.incrementAndGet()
        val primaryCall = CallManager.getPrimaryCall()
        if (primaryCall == null || !isCallActiveOrRinging(CallManager.getState())) {
            cancelNotification()
            return
        }

        getCallContact(context.applicationContext, primaryCall) { callContact ->
            val callState = CallManager.getState()
            if (!shouldPostNotification(requestId, primaryCall, callState)) {
                return@getCallContact
            }

            val notification = buildCallNotification(callContact, callState!!, lowPriority)
            synchronized(notificationLock) {
                if (shouldPostNotification(requestId, primaryCall, callState)) {
                    notificationManager.notify(CALL_NOTIFICATION_ID, notification)
                }
            }
        }
    }

    private fun shouldPostNotification(requestId: Int, primaryCall: Call, expectedState: Int?): Boolean {
        val isLatestRequest = requestId == notificationRequestId.get()
        val isSamePrimaryCall = CallManager.getPrimaryCall() == primaryCall
        val currentState = CallManager.getState()
        val isStateValid = currentState == expectedState && isCallActiveOrRinging(currentState)
        return isLatestRequest && isSamePrimaryCall && isStateValid
    }

    private fun createBroadcastActionIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, CallActionReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun getContentTextResId(callState: Int): Int {
        return when (callState) {
            Call.STATE_RINGING -> R.string.is_calling
            Call.STATE_DIALING -> R.string.dialing
            Call.STATE_DISCONNECTED -> R.string.call_ended
            Call.STATE_DISCONNECTING -> R.string.call_ending
            else -> R.string.ongoing_call
        }
    }

    @SuppressLint("NewApi")
    private fun buildCallNotification(
        callContact: CallContact,
        callState: Int,
        lowPriority: Boolean,
    ): Notification {
        val callContactAvatar = callContactAvatarHelper.getCallContactAvatar(callContact)
        val isHighPriority = callState == Call.STATE_RINGING && !lowPriority
        val channelId =
            if (isHighPriority) "simple_dialer_call_high_priority" else "simple_dialer_call"
        createNotificationChannel(isHighPriority, channelId)

        val openAppPendingIntent = PendingIntent.getActivity(
            context,
            0,
            CallActivity.getStartIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val acceptPendingIntent = createBroadcastActionIntent(ACCEPT_CALL, ACCEPT_CALL_CODE)
        val declinePendingIntent = createBroadcastActionIntent(DECLINE_CALL, DECLINE_CALL_CODE)
        val dismissPendingIntent = createBroadcastActionIntent(NOTIFICATION_DISMISSED, DISMISS_CALL_CODE)

        var callerName = callContact.name.ifEmpty { context.getString(R.string.unknown_caller) }
        if (callContact.numberLabel.isNotEmpty()) {
            callerName += " - ${callContact.numberLabel}"
        }

        val collapsedView = RemoteViews(context.packageName, R.layout.call_notification).apply {
            setText(R.id.notification_caller_name, callerName)
            setText(R.id.notification_call_status, context.getString(getContentTextResId(callState)))
            setVisibleIf(R.id.notification_accept_call, callState == Call.STATE_RINGING)

            setOnClickPendingIntent(R.id.notification_decline_call, declinePendingIntent)
            setOnClickPendingIntent(R.id.notification_accept_call, acceptPendingIntent)

            if (callContactAvatar != null) {
                setImageViewBitmap(
                    R.id.notification_thumbnail,
                    callContactAvatarHelper.getCircularBitmap(callContactAvatar)
                )
            }
        }

        val builder = Notification.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_phone_vector)
            .setContentIntent(openAppPendingIntent)
            .setDeleteIntent(dismissPendingIntent)
            .setCategory(Notification.CATEGORY_CALL)
            .setCustomContentView(collapsedView)
            .setOngoing(true)
            .setUsesChronometer(callState == Call.STATE_ACTIVE)
            .setChannelId(channelId)
            .setStyle(Notification.DecoratedCustomViewStyle())

        if (isHighPriority) {
            builder.setFullScreenIntent(openAppPendingIntent, true)
        }

        return builder.build()
    }

    fun createNotificationChannel(isHighPriority: Boolean, channelId: String) {
        val name = if (isHighPriority) {
            context.getString(R.string.call_notification_channel_high_priority)
        } else {
            context.getString(R.string.call_notification_channel)
        }

        val importance = if (isHighPriority) IMPORTANCE_HIGH else IMPORTANCE_DEFAULT
        NotificationChannel(channelId, name, importance).apply {
            setSound(null, null)
            notificationManager.createNotificationChannel(this)
        }
    }

    fun cancelNotification() {
        synchronized(notificationLock) {
            notificationRequestId.incrementAndGet()
            notificationManager.cancel(CALL_NOTIFICATION_ID)
        }
    }
}
