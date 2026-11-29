package com.example.getconnected

import android.util.Log
import org.json.JSONObject
import com.google.firebase.firestore.FirebaseFirestore
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Chat push notifications via the OneSignal REST API (free tier, no card).
 *
 * Called by ChatRepository.sendMessage after the message write commits. The
 * push itself is sent from the app — no Cloud Functions / Blaze plan needed,
 * and no extra Firestore reads per message (the receiver's OneSignal id is
 * kept on their user doc by the SDK's subscription observer).
 */
object OneSignalPush {

    private const val TAG = "OneSignalPush"
    private const val APP_ID = "0c84486c-0078-4ff8-9ec2-b1db98f112c5"
    private const val API_KEY = "os_v2_app_bsceq3aapbh7rhwcwhnzr4isyxypdbmq4rseifemk2x5dzxlh5mlrqhuwtzlhlmpxcn3j5nuyd76rvn5wrguxye5pvayq4ouloilqma"
    private const val TIMEOUT_MS = 6000

    /**
     * Notifies [receiverId] that [senderName] sent them a message.
     * Fire-and-forget: failures only log — a push must never block or fail
     * the message send itself.
     */
    fun notifyNewMessage(
        receiverId: String,
        senderName: String,
        senderId: String,
        chatId: String,
        body: String
    ) {
        if (receiverId.isBlank() || API_KEY == "YOUR_ONESIGNAL_REST_API_KEY") return
        Thread {
            try {
                val db = FirebaseFirestore.getInstance()
                val receiver = db.collection("users").document(receiverId).get()
                val snap = com.google.android.gms.tasks.Tasks.await(receiver, TIMEOUT_MS.toLong(), java.util.concurrent.TimeUnit.MILLISECONDS)
                val oneSignalId = if (snap.exists()) snap.getString("oneSignalId") else null
                if (oneSignalId.isNullOrBlank()) {
                    Log.d(TAG, "receiver has no OneSignal id yet — skipping push")
                    return@Thread
                }

                val payload = JSONObject().apply {
                    put("app_id", APP_ID)
                    put("target_channel", "push")
                    put("include_aliases", JSONObject().put("onesignal_id", oneSignalId))
                    put("headings", JSONObject().put("en", senderName))
                    put("contents", JSONObject().put("en", body))
                    put("data", JSONObject().apply {
                        put("senderId", senderId)
                        put("chatId", chatId)
                    })
                }

                val conn = URL("https://api.onesignal.com/notifications").openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.connectTimeout = TIMEOUT_MS
                conn.readTimeout = TIMEOUT_MS
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.setRequestProperty("Authorization", "Key $API_KEY")
                OutputStreamWriter(conn.outputStream, "UTF-8").use { it.write(payload.toString()) }

                val code = conn.responseCode
                if (code in 200..299) {
                    Log.d(TAG, "push sent to $oneSignalId")
                } else {
                    val err = try {
                        BufferedReader(InputStreamReader(conn.errorStream, "UTF-8")).use { it.readText() }
                    } catch (e: Exception) { "" }
                    Log.w(TAG, "push failed HTTP $code: $err")
                }
                conn.disconnect()
            } catch (e: Exception) {
                Log.w(TAG, "push error", e)
            }
        }.start()
    }
}