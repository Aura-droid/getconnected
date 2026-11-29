package com.example.getconnected

import android.app.Application
import android.content.Intent
import com.onesignal.OneSignal
import com.onesignal.debug.LogLevel
import com.onesignal.notifications.INotificationClickListener
import com.onesignal.notifications.INotificationClickEvent
import com.onesignal.user.subscriptions.IPushSubscriptionObserver
import com.onesignal.user.subscriptions.PushSubscriptionChangedState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * App entry point. OneSignal is initialised here (never in an Activity —
 * cold starts from a notification tap would miss it).
 */
class GetConnectedApplication : Application() {

    override fun onCreate() {
        super.onCreate()

        // OneSignal (free tier: unlimited push up to 1,000 MAU).
        OneSignal.Debug.logLevel = LogLevel.VERBOSE
        OneSignal.initWithContext(this, OneSignalConfig.APP_ID)

        // Keep the receiver's OneSignal subscription id on their Firestore doc
        // so senders can target it directly (see OneSignalPush).
        OneSignal.User.pushSubscription.addObserver(object : IPushSubscriptionObserver {
            override fun onPushSubscriptionChange(state: PushSubscriptionChangedState) {
                val id = state.current.id
                val userId = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
                if (!id.isNullOrBlank() && !userId.isNullOrBlank()) {
                    ChatRepository.saveOneSignalId(userId, id)
                }
            }
        })

        // Ask for notification permission once the first screen is up. The
        // system prompt only appears on Android 13+; older versions are opted
        // in by default. requestPermission is a suspend function.
        android.os.Handler(mainLooper).postDelayed({
            CoroutineScope(Dispatchers.IO).launch {
                OneSignal.Notifications.requestPermission(false)
            }
        }, 3000)

        // Notification tap → open the conversation it belongs to (mirrors the
        // old FCM intent-extra flow). OneSignal routes background/killed taps
        // through this same listener when the app process starts.
        OneSignal.Notifications.addClickListener(object : INotificationClickListener {
            override fun onClick(event: INotificationClickEvent) {
                val data = event.notification.additionalData
                val peerId = data?.optString("senderId", null)
                if (peerId.isNullOrBlank()) return
                OneSignalDeepLink.pendingPeerId = peerId
                val main = Intent(this@GetConnectedApplication, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                startActivity(main)
            }
        })
    }
}

/** Hand-off between the OneSignal click listener and the Compose chat router. */
object OneSignalDeepLink {
    @Volatile
    var pendingPeerId: String? = null
}

/** OneSignal app credentials (Dashboard > Settings > Keys & IDs). */
object OneSignalConfig {
    const val APP_ID = "5a9d86d4-c346-4c58-b919-39514b62a91f"
}