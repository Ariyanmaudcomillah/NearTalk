package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.NearTalkApplication

class CallNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? NearTalkApplication ?: return
        val callManager = app.container.callManager
        when (intent.action) {
            ACTION_DECLINE_CALL -> callManager.rejectIncomingCall()
            ACTION_END_CALL -> callManager.endCall()
        }
    }

    companion object {
        const val ACTION_DECLINE_CALL = "com.example.service.ACTION_DECLINE_CALL"
        const val ACTION_END_CALL = "com.example.service.ACTION_END_CALL_RECEIVER"
    }
}
