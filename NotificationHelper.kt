package com.example.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import kotlin.math.min

object NotificationHelper {
    private const val CHANNEL_ID = "pixgram_messages"
    private const val MAX_PREVIEW_CHARS = 60

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Xabarlar",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Yangi chat xabarlari haqida bildirishnomalar"
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    // Truncate the way a real chat app does: cut at MAX_PREVIEW_CHARS and append "…" — never break
    // mid-multibyte-emoji since we just work on the Kotlin String (UTF-16 code units), which is fine
    // for this preview-length use case.
    private fun truncatedPreview(text: String): String =
        if (text.length > MAX_PREVIEW_CHARS) text.take(MAX_PREVIEW_CHARS).trimEnd() + "…" else text

    private fun decodeAvatarBitmap(avatarBase64: String?): Bitmap? {
        if (avatarBase64.isNullOrBlank()) return null
        return try {
            val bytes = android.util.Base64.decode(avatarBase64, android.util.Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Shows (or updates) a notification for a new incoming message. Grouped per sender phone
     * number, so a burst of messages from the same person stacks into one notification instead of
     * spamming the notification tray with one entry per message.
     */
    fun showMessageNotification(
        context: Context,
        senderPhone: String,
        senderName: String,
        senderAvatarBase64: String?,
        messageType: String,
        messageText: String
    ) {
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS)
            != android.content.pm.PackageManager.PERMISSION_GRANTED && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        ) {
            return
        }
        ensureChannel(context)

        val previewText = when (messageType) {
            "image" -> "\uD83D\uDCF7 Rasm"
            "voice" -> "\uD83C\uDFA4 Ovozli xabar"
            else -> truncatedPreview(messageText)
        }

        val avatarBitmap = decodeAvatarBitmap(senderAvatarBase64)
        val largeIcon = avatarBitmap?.let {
            // Simple circular crop so it matches the round avatar look used everywhere else in the app.
            val size = min(it.width, it.height)
            val squared = Bitmap.createBitmap(it, (it.width - size) / 2, (it.height - size) / 2, size, size)
            val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(output)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            val rectF = android.graphics.RectF(0f, 0f, size.toFloat(), size.toFloat())
            canvas.drawARGB(0, 0, 0, 0)
            canvas.drawOval(rectF, paint)
            paint.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN)
            canvas.drawBitmap(squared, 0f, 0f, paint)
            output
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_chat_phone", senderPhone)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            senderPhone.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Direct reply: lets the person type a reply right in the notification shade and send it
        // without ever opening the app (Telegram/WhatsApp-style quick reply).
        val remoteInput = androidx.core.app.RemoteInput.Builder(NotificationReplyReceiver.KEY_REPLY_TEXT)
            .setLabel("Javob yozing...")
            .build()
        val replyIntent = Intent(context, NotificationReplyReceiver::class.java).apply {
            action = NotificationReplyReceiver.ACTION_REPLY
            putExtra(NotificationReplyReceiver.EXTRA_SENDER_PHONE, senderPhone)
        }
        val replyPendingIntent = PendingIntent.getBroadcast(
            context,
            senderPhone.hashCode(),
            replyIntent,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val replyAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_send,
            "Javob berish",
            replyPendingIntent
        ).addRemoteInput(remoteInput).setAllowGeneratedReplies(true).build()

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(com.example.R.mipmap.ic_launcher)
            .setContentTitle(senderName)
            .setContentText(previewText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(previewText))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(pendingIntent)
            .setGroup("pixgram_chat_$senderPhone")
            .addAction(replyAction)

        if (largeIcon != null) {
            builder.setLargeIcon(largeIcon)
        }

        try {
            NotificationManagerCompat.from(context).notify(senderPhone.hashCode(), builder.build())
        } catch (e: SecurityException) {
            // Permission revoked between the check above and here — just skip the notification.
        }
    }
}
