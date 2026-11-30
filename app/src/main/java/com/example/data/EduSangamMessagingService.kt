package com.example.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest

object NotificationChannelHelper {
    const val CHANNEL_ID = "edusangam_notifications"
    const val ALL_STUDENTS_TOPIC = "edusangam_all_students"
    private const val CHANNEL_NAME = "EDUSANGAM Updates & Support"
    private const val CHANNEL_DESC = "Payment confirmations, admin announcements, and live support replies."

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val existing = mgr.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = CHANNEL_DESC
                    enableVibration(true)
                }
                mgr.createNotificationChannel(channel)
            }
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun showLocalNotification(
        context: Context,
        title: String,
        body: String,
        destinationType: String = "NONE",
        destinationId: String = "",
        notificationKey: String = ""
    ) {
        ensureChannel(context)
        if (!hasNotificationPermission(context)) return

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("edusangam_dest_type", destinationType)
            putExtra("edusangam_dest_id", destinationId)
        }
        val reqCode = (notificationKey.ifBlank { "${title}_$body" }).hashCode()
        val pendingIntent = PendingIntent.getActivity(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title.ifBlank { "EDUSANGAM" })
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        runCatching {
            NotificationManagerCompat.from(context).notify(reqCode, builder.build())
        }.onFailure { e ->
            Log.w("EduSangamFCM", "Unable to show local notification", e)
        }
    }

    fun tokenDocumentId(token: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(token.toByteArray())
        return "fcm_" + digest.take(12).joinToString("") { "%02x".format(it) }
    }

    suspend fun syncCurrentFcmToken(context: Context, userId: String, device: DeviceIdentity) {
        if (userId.isBlank()) return
        runCatching {
            if (FirebaseApp.getApps(context).isEmpty()) return
            val token = FirebaseMessaging.getInstance().token.await()
            if (token.length < 20) return
            val db = FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
            val docId = tokenDocumentId(token)
            db.collection("users").document(userId)
                .collection("fcm_tokens").document(docId)
                .set(
                    mapOf(
                        "token" to token,
                        "deviceId" to device.deviceIdHash.take(128),
                        "deviceName" to device.deviceDisplayName.take(120),
                        "platform" to "android",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            runCatching {
                FirebaseMessaging.getInstance().subscribeToTopic(ALL_STUDENTS_TOPIC).await()
            }
        }.onFailure { e ->
            Log.w("EduSangamFCM", "FCM token sync deferred: ${e.localizedMessage}")
        }
    }
}

class EduSangamMessagingService : FirebaseMessagingService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        if (token.length < 20) return
        serviceScope.launch {
            runCatching {
                val user = Firebase.auth.currentUser ?: return@launch
                val device = DeviceSecurityManager.resolveDeviceIdentity(applicationContext)
                val db = FirebaseFirestore.getInstance(
                    applicationContext.getString(R.string.firestore_database_id)
                )
                val docId = NotificationChannelHelper.tokenDocumentId(token)
                db.collection("users").document(user.uid)
                    .collection("fcm_tokens").document(docId)
                    .set(
                        mapOf(
                            "token" to token,
                            "deviceId" to device.deviceIdHash.take(128),
                            "deviceName" to device.deviceDisplayName.take(120),
                            "platform" to "android",
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
            }.onFailure { e ->
                Log.w("EduSangamFCM", "Failed saving refreshed FCM token", e)
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val title = message.notification?.title ?: message.data["title"] ?: "EDUSANGAM"
        val body = message.notification?.body ?: message.data["body"] ?: message.data["message"].orEmpty()
        if (body.isBlank()) return
        val destType = message.data["destinationType"] ?: "NONE"
        val destId = message.data["destinationId"] ?: ""
        val notifKey = message.data["notificationId"] ?: message.messageId ?: ""
        NotificationChannelHelper.showLocalNotification(
            context = applicationContext,
            title = title,
            body = body,
            destinationType = destType,
            destinationId = destId,
            notificationKey = notifKey
        )
    }
}
