package com.example.getconnected

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class FCMMessageService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        // Save the token to Firestore. `set(merge)` — not update — because the
        // token can rotate before/without a users document existing yet (fresh
        // install), and update() on a missing doc fails with NOT_FOUND.
        val userId = FirebaseAuth.getInstance().currentUser?.uid
        if (userId != null && token.isNotBlank()) {
            ChatRepository.saveFcmToken(userId, token)
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)

        // Notification payload → show it (background/killed delivery is
        // automatic; this covers the foreground case too).
        remoteMessage.notification?.let {
            showNotification(
                remoteMessage.data["senderId"],
                it.body,
                remoteMessage.data["chatId"]
            )
        }
    }

    private fun showNotification(senderId: String?, body: String?, chatId: String?) {
        // Multi-device sync would otherwise buzz my own phone.
        if (!senderId.isNullOrBlank() && senderId == FirebaseAuth.getInstance().currentUser?.uid) {
            return
        }

        val channelId = "chat_notifications"
        val channelName = "Chat Notifications"
        val importance = NotificationManager.IMPORTANCE_HIGH

        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, channelName, importance)
            notificationManager.createNotificationChannel(channel)
        }

        // Tap → open MainActivity, which deep-links to this conversation
        // (app restart falls back to the inbox, where the chat is one tap away).
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("openChatPeerId", senderId)
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            (chatId ?: senderId ?: "").hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Resolve the sender's real name for the title; the FCM payload title is
        // generic, so a cached local lookup upgrades it when available. The
        // notification id is fixed per sender so a new message replaces that
        // sender's previous notification instead of stacking.
        // NOTE: fetchPeerName's callback runs on a Firestore thread, so the
        // notify call must hop to the main thread (binder-only method).
        val id = notificationId(senderId)

        fun buildNotification(title: String) = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setOnlyAlertOnce(true)
            .build()

        val show: (String) -> Unit = { title ->
            val notification = buildNotification(title)
            android.os.Handler(mainLooper).post { notificationManager.notify(id, notification) }
        }

        if (!senderId.isNullOrBlank()) {
            ChatRepository.fetchPeerName(senderId) { name -> show(name) }
        } else {
            show("Ujumbe mpya")
        }
    }

    private fun notificationId(senderId: String?): Int =
        (senderId ?: "unknown").hashCode()
}