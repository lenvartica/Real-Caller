package com.example.telephony

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.RealCallerApp

class DialerActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? RealCallerApp ?: return
        val callManager = app.container.callManager
        val callId = intent.getStringExtra(CallNotificationManager.EXTRA_CALL_ID)

        when (intent.action) {
            CallNotificationManager.ACTION_ANSWER -> {
                callManager.answerCall(callId)
                val uiIntent = Intent(context, CallActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                runCatching { context.startActivity(uiIntent) }
            }
            CallNotificationManager.ACTION_DECLINE -> callManager.declineCall(callId)
            CallNotificationManager.ACTION_HANG_UP -> callManager.endCall(callId)
        }
    }
}
