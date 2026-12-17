package com.example.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.example.data.api.RetrofitClient
import com.example.data.api.SendMessageRequest
import com.example.data.local.MessageEntity
import com.example.data.local.PixGramDatabase
import com.example.data.local.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Lets someone reply to a message notification directly from the notification shade — Telegram/
 * WhatsApp-style quick reply — without opening the app at all.
 */
class NotificationReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val senderPhone = intent.getStringExtra(EXTRA_SENDER_PHONE) ?: return
        val replyText = RemoteInput.getResultsFromIntent(intent)
            ?.getCharSequence(KEY_REPLY_TEXT)
            ?.toString()
            ?.trim()
        if (replyText.isNullOrEmpty()) return

        // BroadcastReceivers get killed the instant onReceive() returns — goAsync() buys enough
        // time to actually finish the (network) send before the process is allowed to go away.
        val pendingResult = goAsync()
        val appContext = context.applicationContext

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val sessionManager = SessionManager(appContext)
                val myPhone = sessionManager.getPhone()
                if (myPhone.isNullOrEmpty()) return@launch

                val msgId = UUID.randomUUID().toString()
                val ts = System.currentTimeMillis()
                val db = PixGramDatabase.getDatabase(appContext)

                // Optimistic local save so the reply is already there if the person opens the chat
                // right after sending it from the notification.
                db.messageDao().insertMessage(
                    MessageEntity(
                        id = msgId,
                        ownerPhone = myPhone,
                        chatPartnerPhone = senderPhone,
                        fromPhone = myPhone,
                        toPhone = senderPhone,
                        text = replyText,
                        ts = ts,
                        delivered = false,
                        type = "text",
                        duration = 0.0
                    )
                )

                val response = RetrofitClient.getService(appContext).sendMessage(
                    SendMessageRequest(
                        from_phone = myPhone,
                        to_phone = senderPhone,
                        text = replyText,
                        msg_id = msgId,
                        timestamp = ts.toDouble(),
                        type = "text"
                    )
                )
                if (response.isSuccessful) {
                    db.messageDao().updateDeliveryStatus(msgId, true)
                }

                // Dismiss the notification we just replied to (matches tapping a normal reply
                // action in WhatsApp/Telegram).
                NotificationManagerCompat.from(appContext).cancel(senderPhone.hashCode())
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val KEY_REPLY_TEXT = "key_reply_text"
        const val EXTRA_SENDER_PHONE = "extra_sender_phone"
        const val ACTION_REPLY = "com.example.ACTION_NOTIFICATION_REPLY"
    }
}
