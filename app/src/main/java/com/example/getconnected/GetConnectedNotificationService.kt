package com.example.getconnected

import androidx.annotation.Keep
import com.google.android.gms.tasks.Tasks
import com.onesignal.notifications.INotificationReceivedEvent
import com.onesignal.notifications.INotificationServiceExtension
import java.util.concurrent.TimeUnit

/**
 * OneSignal notification extension (v5).
 *
 * Rewrites the notification title to the sender's real name before display —
 * the push payload itself carries a generic title. Runs on a background
 * thread, so a blocking Firestore read is fine (bounded to 2.5s).
 *
 * The @Keep annotation is REQUIRED: R8 must not rename this class, OneSignal
 * resolves it reflectively by the manifest meta-data name.
 */
@Keep
class GetConnectedNotificationService : INotificationServiceExtension {

    override fun onNotificationReceived(event: INotificationReceivedEvent) {
        try {
            val senderId = event.notification.additionalData?.optString("senderId", null)
            if (!senderId.isNullOrBlank()) {
                val name = fetchNameBlocking(senderId)
                if (!name.isNullOrBlank()) {
                    event.notification.setExtender { builder ->
                        builder.setContentTitle(name)
                    }
                }
            }
        } catch (e: Exception) {
            // Never block a notification over a title lookup failure.
        }
    }

    private fun fetchNameBlocking(userId: String): String? {
        return try {
            val task = com.google.firebase.firestore.FirebaseFirestore.getInstance()
                .collection("users").document(userId).get()
            val snap = Tasks.await(task, 2500, TimeUnit.MILLISECONDS)
            if (snap.exists()) snap.getString("fullName") ?: snap.getString("name") else null
        } catch (e: Exception) {
            null
        }
    }
}