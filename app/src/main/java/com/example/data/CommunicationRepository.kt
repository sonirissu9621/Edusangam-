package com.example.data

import android.util.Log
import com.example.model.AdminPresence
import com.example.model.BroadcastNotification
import com.example.model.ChatMessage
import com.example.model.EduSangamConstants
import com.example.model.SupportChatThread
import com.example.model.UserNotification
import com.example.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

data class BroadcastDeliveryResult(
    val notificationId: String,
    val recipientCount: Int,
    val pushDeliveredViaBackend: Boolean,
    val pushNote: String
)

data class CashfreeBackendOrderResult(
    val orderId: String,
    val transactionId: String,
    val cfOrderId: String,
    val paymentSessionId: String,
    val paymentReference: String,
    val cfEnvironment: String,
    val amountInr: Long,
    val currency: String,
    val checkoutUrl: String = ""
)

data class CashfreeVerificationResult(
    val verified: Boolean,
    val status: String,
    val cfPaymentId: String,
    val materialId: String,
    val message: String
)

/**
 * Dedicated repository for:
 * 1. Real-Time Student <-> Admin Live Chat Support (strict UID isolation)
 * 2. Admin Broadcast Notifications & Student Notification Center + FCM Backend Trigger
 * 3. Cloudflare Worker Cashfree PG Order Creation & Server-Side Payment Verification
 */
class CommunicationRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private fun requireUid(): String {
        val uid = auth.currentUser?.uid
        require(!uid.isNullOrBlank()) { "Authentication required." }
        return uid
    }

    private fun <T> Flow<T>.logAndRethrow(op: OperationType, path: String, @Suppress("UNUSED_PARAMETER") uid: String): Flow<T> =
        this.catch { e ->
            if (e is CancellationException) throw e
            handleFirestoreError(e, op, path)
            throw e
        }

    // -------------------------------------------------------------------------
    // ADMIN ONLINE / OFFLINE PRESENCE
    // -------------------------------------------------------------------------
    fun observeAdminPresence(): Flow<AdminPresence> = flow {
        val uid = requireUid()
        emitAll(
            db.collection("app_config").document(EduSangamConstants.ADMIN_PRESENCE_DOC_ID)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(AdminPresence::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?: AdminPresence()
                    } else {
                        AdminPresence()
                    }
                }
                .logAndRethrow(OperationType.GET, "app_config/${EduSangamConstants.ADMIN_PRESENCE_DOC_ID}", uid)
        )
    }

    suspend fun setAdminPresence(online: Boolean): Result<Unit> {
        return try {
            val uid = requireUid()
            db.collection("app_config").document(EduSangamConstants.ADMIN_PRESENCE_DOC_ID).set(
                mapOf(
                    "online" to online,
                    "statusText" to if (online) "Online • Typically replies instantly" else "Offline • Leave a message anytime",
                    "updatedBy" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "app_config/${EduSangamConstants.ADMIN_PRESENCE_DOC_ID}")
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // LIVE CHAT SUPPORT (STUDENT & ADMIN)
    // -------------------------------------------------------------------------
    fun observeOwnSupportThread(studentUid: String): Flow<SupportChatThread?> = flow {
        val uid = requireUid()
        emitAll(
            db.collection("support_chats").document(studentUid)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(SupportChatThread::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .logAndRethrow(OperationType.GET, "support_chats/$studentUid", uid)
        )
    }

    fun observeAllSupportThreadsForAdmin(): Flow<List<SupportChatThread>> = flow {
        val uid = requireUid()
        emitAll(
            db.collection("support_chats")
                .snapshots()
                .map { snap ->
                    snap.toObjects(SupportChatThread::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.lastMessageAt ?: it.updatedAt ?: Timestamp(0, 0) }
                }
                .logAndRethrow(OperationType.LIST, "support_chats", uid)
        )
    }

    fun observeChatMessages(studentUid: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUid()
        emitAll(
            db.collection("support_chats").document(studentUid)
                .collection("messages")
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .logAndRethrow(OperationType.LIST, "support_chats/$studentUid/messages", uid)
        )
    }

    suspend fun sendStudentMessage(
        studentProfile: UserProfile,
        text: String
    ): Result<Unit> {
        val cleanText = text.trim().take(2000)
        if (cleanText.isEmpty()) return Result.failure(IllegalArgumentException("Message cannot be empty."))
        return try {
            val uid = requireUid()
            val threadRef = db.collection("support_chats").document(uid)
            val existingThread = threadRef.get().await()
            val msgId = "msg_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            val msgRef = threadRef.collection("messages").document(msgId)

            val batch = db.batch()
            if (!existingThread.exists()) {
                batch.set(
                    threadRef,
                    mapOf(
                        "studentUid" to uid,
                        "studentName" to studentProfile.fullName.ifBlank { "Student" }.take(120),
                        "studentEmail" to studentProfile.email.ifBlank { "$uid@edusangam.user" }.take(200),
                        "lastMessage" to cleanText.take(1000),
                        "lastMessageSenderRole" to "student",
                        "lastMessageAt" to FieldValue.serverTimestamp(),
                        "unreadByAdmin" to 1L,
                        "unreadByStudent" to 0L,
                        "status" to "OPEN",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                val currentUnreadAdmin = (existingThread.getLong("unreadByAdmin") ?: 0L).coerceAtMost(9999L)
                batch.update(
                    threadRef,
                    mapOf(
                        "studentName" to studentProfile.fullName.ifBlank { "Student" }.take(120),
                        "studentEmail" to studentProfile.email.ifBlank { "$uid@edusangam.user" }.take(200),
                        "lastMessage" to cleanText.take(1000),
                        "lastMessageSenderRole" to "student",
                        "lastMessageAt" to FieldValue.serverTimestamp(),
                        "unreadByAdmin" to (currentUnreadAdmin + 1L),
                        "unreadByStudent" to 0L,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.set(
                msgRef,
                mapOf(
                    "conversationId" to uid,
                    "studentUid" to uid,
                    "senderUid" to uid,
                    "senderName" to studentProfile.fullName.ifBlank { "Student" }.take(120),
                    "senderRole" to "student",
                    "text" to cleanText,
                    "status" to "SENT",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "support_chats")
            Result.failure(e)
        }
    }

    suspend fun sendAdminReply(
        studentUid: String,
        studentName: String,
        studentEmail: String,
        adminName: String,
        text: String
    ): Result<Unit> {
        val cleanText = text.trim().take(2000)
        if (cleanText.isEmpty()) return Result.failure(IllegalArgumentException("Reply cannot be empty."))
        return try {
            val adminUid = requireUid()
            val threadRef = db.collection("support_chats").document(studentUid)
            val existingThread = threadRef.get().await()
            val msgId = "msg_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            val msgRef = threadRef.collection("messages").document(msgId)

            val batch = db.batch()
            if (!existingThread.exists()) {
                batch.set(
                    threadRef,
                    mapOf(
                        "studentUid" to studentUid,
                        "studentName" to studentName.ifBlank { "Student" }.take(120),
                        "studentEmail" to studentEmail.ifBlank { "$studentUid@edusangam.user" }.take(200),
                        "lastMessage" to cleanText.take(1000),
                        "lastMessageSenderRole" to "admin",
                        "lastMessageAt" to FieldValue.serverTimestamp(),
                        "unreadByAdmin" to 0L,
                        "unreadByStudent" to 1L,
                        "status" to "OPEN",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                val currentUnreadStudent = (existingThread.getLong("unreadByStudent") ?: 0L).coerceAtMost(9999L)
                batch.update(
                    threadRef,
                    mapOf(
                        "lastMessage" to cleanText.take(1000),
                        "lastMessageSenderRole" to "admin",
                        "lastMessageAt" to FieldValue.serverTimestamp(),
                        "unreadByAdmin" to 0L,
                        "unreadByStudent" to (currentUnreadStudent + 1L),
                        "status" to "OPEN",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.set(
                msgRef,
                mapOf(
                    "conversationId" to studentUid,
                    "studentUid" to studentUid,
                    "senderUid" to adminUid,
                    "senderName" to adminName.ifBlank { "EDUSANGAM Support" }.take(120),
                    "senderRole" to "admin",
                    "text" to cleanText,
                    "status" to "DELIVERED",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "support_chats/$studentUid")
            Result.failure(e)
        }
    }

    suspend fun markConversationRead(studentUid: String, viewerIsAdmin: Boolean): Result<Unit> {
        return try {
            requireUid()
            val threadRef = db.collection("support_chats").document(studentUid)
            val threadSnap = threadRef.get().await()
            if (!threadSnap.exists()) return Result.success(Unit)

            val targetSenderRole = if (viewerIsAdmin) "student" else "admin"
            val unreadSnap = threadRef.collection("messages")
                .whereEqualTo("senderRole", targetSenderRole)
                .get()
                .await()

            if (viewerIsAdmin && (threadSnap.getLong("unreadByAdmin") ?: 0L) > 0L) {
                threadRef.update(
                    mapOf("unreadByAdmin" to 0L, "updatedAt" to FieldValue.serverTimestamp())
                ).await()
            } else if (!viewerIsAdmin && (threadSnap.getLong("unreadByStudent") ?: 0L) > 0L) {
                threadRef.update(
                    mapOf("unreadByStudent" to 0L, "updatedAt" to FieldValue.serverTimestamp())
                ).await()
            }

            val unreadDocs = unreadSnap.documents.filter { it.getString("status") != "READ" }
            for (chunk in unreadDocs.chunked(400)) {
                val batch = db.batch()
                for (doc in chunk) {
                    batch.update(
                        doc.reference,
                        mapOf("status" to "READ", "readAt" to FieldValue.serverTimestamp())
                    )
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "support_chats/$studentUid")
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // ADMIN BROADCAST NOTIFICATIONS & STUDENT NOTIFICATION CENTER
    // -------------------------------------------------------------------------
    fun observeStudentNotifications(userId: String): Flow<List<UserNotification>> = flow {
        val uid = requireUid()
        emitAll(
            db.collection("users").document(userId).collection("notifications")
                .snapshots()
                .map { snap ->
                    snap.toObjects(UserNotification::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .logAndRethrow(OperationType.LIST, "users/$userId/notifications", uid)
        )
    }

    fun observeAdminBroadcastHistory(): Flow<List<BroadcastNotification>> = flow {
        val uid = requireUid()
        emitAll(
            db.collection("notifications")
                .snapshots()
                .map { snap ->
                    snap.toObjects(BroadcastNotification::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .logAndRethrow(OperationType.LIST, "notifications", uid)
        )
    }

    suspend fun markNotificationRead(userId: String, notificationId: String): Result<Unit> {
        return try {
            requireUid()
            db.collection("users").document(userId)
                .collection("notifications").document(notificationId)
                .update(
                    mapOf(
                        "read" to true,
                        "readAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$userId/notifications/$notificationId")
            Result.failure(e)
        }
    }

    suspend fun markAllNotificationsRead(userId: String, notifications: List<UserNotification>): Result<Unit> {
        val unread = notifications.filter { !it.read }
        if (unread.isEmpty()) return Result.success(Unit)
        return try {
            requireUid()
            for (chunk in unread.chunked(400)) {
                val batch = db.batch()
                for (n in chunk) {
                    val docId = n.id.ifBlank { n.notificationId }
                    batch.update(
                        db.collection("users").document(userId).collection("notifications").document(docId),
                        mapOf("read" to true, "readAt" to FieldValue.serverTimestamp())
                    )
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$userId/notifications")
            Result.failure(e)
        }
    }

    /**
     * Sends an Admin broadcast notification to ALL users, selected INDIVIDUALS, or a GROUP (e.g. BA / B.Sc.).
     * 1. Writes the master audit record in /notifications/{notificationId}
     * 2. Fans out deterministic in-app copies into /users/{uid}/notifications/{notificationId} in batches (works even if push permission denied)
     * 3. If Cloud Functions URL is configured, invokes `sendBroadcastNotification` to dispatch FCM push notifications to active device tokens!
     */
    suspend fun sendAdminBroadcastNotification(
        title: String,
        message: String,
        audienceType: String,
        targetUids: List<String>,
        targetGroup: String,
        destinationType: String,
        destinationId: String,
        destinationLabel: String,
        allRegisteredUsers: List<UserProfile>,
        cloudFunctionsBaseUrl: String
    ): Result<BroadcastDeliveryResult> {
        val cleanTitle = title.trim().take(160)
        val cleanMessage = message.trim().take(2000)
        if (cleanTitle.isEmpty() || cleanMessage.isEmpty()) {
            return Result.failure(IllegalArgumentException("Notification title and message are required."))
        }
        return try {
            val adminUid = requireUid()
            val adminEmail = auth.currentUser?.email.orEmpty()
            val notifId = "notif_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"

            val resolvedUids = when (audienceType) {
                "INDIVIDUAL" -> targetUids.filter { it.isNotBlank() }.distinct()
                "GROUP" -> allRegisteredUsers
                    .filter { user ->
                        user.programmePref.contains(targetGroup, ignoreCase = true)
                    }
                    .map { it.id.ifBlank { it.userId } }
                    .filter { it.isNotBlank() }
                    .distinct()
                else -> allRegisteredUsers
                    .map { it.id.ifBlank { it.userId } }
                    .filter { it.isNotBlank() }
                    .distinct()
            }

            // Write master broadcast record
            db.collection("notifications").document(notifId).set(
                mapOf(
                    "title" to cleanTitle,
                    "message" to cleanMessage,
                    "audienceType" to audienceType,
                    "targetUids" to if (audienceType == "INDIVIDUAL") resolvedUids.take(500) else emptyList<String>(),
                    "targetGroup" to targetGroup.trim().take(80),
                    "destinationType" to destinationType,
                    "destinationId" to destinationId.trim().take(160),
                    "destinationLabel" to destinationLabel.trim().take(160),
                    "sentBy" to adminUid,
                    "sentByEmail" to adminEmail.take(200),
                    "recipientCount" to resolvedUids.size.toLong(),
                    "pushSentCount" to 0L,
                    "pushFailedCount" to 0L,
                    "archived" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            // Fan out deterministic in-app copies in Firestore batches (prevents duplicates!)
            for (chunk in resolvedUids.chunked(400)) {
                val batch = db.batch()
                for (uid in chunk) {
                    val ref = db.collection("users").document(uid)
                        .collection("notifications").document(notifId)
                    batch.set(
                        ref,
                        mapOf(
                            "notificationId" to notifId,
                            "userId" to uid,
                            "title" to cleanTitle,
                            "message" to cleanMessage,
                            "audienceType" to audienceType,
                            "destinationType" to destinationType,
                            "destinationId" to destinationId.trim().take(160),
                            "destinationLabel" to destinationLabel.trim().take(160),
                            "read" to false,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            }

            // Trigger FCM status-bar push delivery via Cloudflare Worker (or custom push backend URL)
            var pushViaBackend = false
            var pushNote = "Delivered to ${resolvedUids.size} student in-app inbox(es)."
            val baseUrl = cloudFunctionsBaseUrl.trim().trimEnd('/')
                .ifBlank { EduSangamConstants.DEFAULT_PAYMENT_WORKER_BASE_URL }
            if (baseUrl.startsWith("https://")) {
                val pushCall = invokeCloudFunctionBroadcast(
                    baseUrl = baseUrl,
                    notificationId = notifId,
                    title = cleanTitle,
                    message = cleanMessage,
                    audienceType = audienceType,
                    targetUids = resolvedUids,
                    targetGroup = targetGroup,
                    destinationType = destinationType,
                    destinationId = destinationId,
                    destinationLabel = destinationLabel
                )
                pushCall.onSuccess { sentPushCount ->
                    pushViaBackend = true
                    pushNote = if (sentPushCount > 0) {
                        "Delivered in-app to ${resolvedUids.size} user(s) & sent to $sentPushCount device notification bar(s)."
                    } else {
                        "Delivered in-app to ${resolvedUids.size} user(s). No active push tokens registered yet."
                    }
                }.onFailure { err ->
                    Log.w("CommRepo", "FCM push backend deferred: ${err.localizedMessage}")
                    pushNote = "Delivered in-app to ${resolvedUids.size} user(s). Notification bar push pending backend deployment."
                }
            }

            Result.success(
                BroadcastDeliveryResult(
                    notificationId = notifId,
                    recipientCount = resolvedUids.size,
                    pushDeliveredViaBackend = pushViaBackend,
                    pushNote = pushNote
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "notifications")
            Result.failure(e)
        }
    }

    suspend fun archiveBroadcastNotification(notificationId: String, archived: Boolean): Result<Unit> {
        return try {
            requireUid()
            db.collection("notifications").document(notificationId).update(
                mapOf("archived" to archived, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "notifications/$notificationId")
            Result.failure(e)
        }
    }

    suspend fun deleteBroadcastNotification(notificationId: String): Result<Unit> {
        return try {
            requireUid()
            db.collection("notifications").document(notificationId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "notifications/$notificationId")
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // BACKEND HTTPS CALLS (FCM BROADCAST + CLOUDFLARE WORKER CASHFREE PG)
    // -------------------------------------------------------------------------
    private suspend fun invokeCloudFunctionBroadcast(
        baseUrl: String,
        notificationId: String,
        title: String,
        message: String,
        audienceType: String,
        targetUids: List<String>,
        targetGroup: String,
        destinationType: String,
        destinationId: String,
        destinationLabel: String
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val idToken = auth.currentUser?.getIdToken(true)?.await()?.token
                ?: return@withContext Result.failure(IllegalStateException("Missing auth token"))
            val bodyJson = JSONObject().apply {
                put("notificationId", notificationId)
                put("title", title)
                put("message", message)
                put("audienceType", audienceType)
                put("targetUids", JSONArray(targetUids))
                put("targetGroup", targetGroup)
                put("destinationType", destinationType)
                put("destinationId", destinationId)
                put("destinationLabel", destinationLabel)
                put("skipInboxWrite", true)
            }
            val endpointUrl = if (baseUrl.contains(".workers.dev", ignoreCase = true)) {
                "$baseUrl/api/notifications/broadcast"
            } else {
                "$baseUrl/sendBroadcastNotification"
            }
            val request = Request.Builder()
                .url(endpointUrl)
                .header("Authorization", "Bearer $idToken")
                .header("Accept", "application/json")
                .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { resp ->
                val respStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Push API HTTP ${resp.code}: $respStr"))
                }
                val parsed = runCatching { JSONObject(respStr) }.getOrNull()
                Result.success(parsed?.optInt("pushSentCount", 0) ?: 0)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Calls the Cloudflare Worker `POST /api/payments/create-order` endpoint.
     * Sends ONLY the Firebase ID token + materialId — never amount, title, userId, or status.
     * Never simulates or fakes a successful payment!
     */
    suspend fun createCashfreeOrder(
        paymentWorkerBaseUrl: String = EduSangamConstants.DEFAULT_PAYMENT_WORKER_BASE_URL,
        materialId: String
    ): Result<CashfreeBackendOrderResult> = withContext(Dispatchers.IO) {
        try {
            val baseUrl = paymentWorkerBaseUrl.trim().trimEnd('/')
                .ifBlank { EduSangamConstants.DEFAULT_PAYMENT_WORKER_BASE_URL }
            if (!baseUrl.startsWith("https://")) {
                return@withContext Result.failure(
                    IllegalStateException("Cloudflare Worker Payment URL must use HTTPS for Cashfree checkout.")
                )
            }
            val idToken = auth.currentUser?.getIdToken(true)?.await()?.token
                ?: return@withContext Result.failure(IllegalStateException("Please sign in again to create a payment order."))

            val payload = JSONObject().apply {
                put("materialId", materialId.trim())
            }
            val request = Request.Builder()
                .url("$baseUrl/api/payments/create-order")
                .header("Authorization", "Bearer $idToken")
                .header("Accept", "application/json")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { resp ->
                val respStr = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(respStr) }.getOrNull()
                if (!resp.isSuccessful) {
                    val errMsg = json?.optString("message").orEmpty()
                        .ifBlank { "Cashfree payment backend returned HTTP ${resp.code}." }
                    return@withContext Result.failure(IllegalStateException(errMsg))
                }
                val orderId = json?.optString("orderId").orEmpty()
                    .ifBlank { json?.optString("transactionId").orEmpty() }
                val sessionId = json?.optString("paymentSessionId").orEmpty()
                if (orderId.isBlank() || sessionId.isBlank()) {
                    return@withContext Result.failure(
                        IllegalStateException("Invalid Cashfree order session returned by payment backend.")
                    )
                }
                val cfEnvironment = json?.optString("cfEnvironment").orEmpty().trim().uppercase()
                if (cfEnvironment != "SANDBOX" && cfEnvironment != "PRODUCTION") {
                    return@withContext Result.failure(
                        IllegalStateException("Invalid Cashfree environment returned by payment backend.")
                    )
                }
                Result.success(
                    CashfreeBackendOrderResult(
                        orderId = orderId,
                        transactionId = json?.optString("transactionId").orEmpty().ifBlank { orderId },
                        cfOrderId = json?.optString("cfOrderId").orEmpty(),
                        paymentSessionId = sessionId,
                        paymentReference = json?.optString("paymentReference").orEmpty(),
                        cfEnvironment = cfEnvironment,
                        amountInr = json?.optLong("amountInr", 0L) ?: 0L,
                        currency = json?.optString("currency").orEmpty().ifBlank { "INR" },
                        checkoutUrl = json?.optString("checkoutUrl").orEmpty()
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Calls the Cloudflare Worker `POST /api/payments/verify-order` endpoint to verify
     * payment status strictly server-side with Cashfree's PG API before unlocking.
     */
    suspend fun verifyCashfreeOrder(
        paymentWorkerBaseUrl: String = EduSangamConstants.DEFAULT_PAYMENT_WORKER_BASE_URL,
        orderId: String
    ): Result<CashfreeVerificationResult> = withContext(Dispatchers.IO) {
        try {
            val baseUrl = paymentWorkerBaseUrl.trim().trimEnd('/')
                .ifBlank { EduSangamConstants.DEFAULT_PAYMENT_WORKER_BASE_URL }
            if (!baseUrl.startsWith("https://")) {
                return@withContext Result.failure(
                    IllegalStateException("Cloudflare Worker Payment URL must use HTTPS.")
                )
            }
            val idToken = auth.currentUser?.getIdToken(true)?.await()?.token
                ?: return@withContext Result.failure(IllegalStateException("Please sign in again to verify payment status."))

            val payload = JSONObject().apply {
                put("orderId", orderId.trim())
            }
            val request = Request.Builder()
                .url("$baseUrl/api/payments/verify-order")
                .header("Authorization", "Bearer $idToken")
                .header("Accept", "application/json")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { resp ->
                val respStr = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(respStr) }.getOrNull()
                if (!resp.isSuccessful) {
                    val errMsg = json?.optString("message").orEmpty()
                        .ifBlank { "Backend payment verification returned HTTP ${resp.code}." }
                    return@withContext Result.failure(IllegalStateException(errMsg))
                }
                Result.success(
                    CashfreeVerificationResult(
                        verified = json?.optBoolean("verified", false) ?: false,
                        status = json?.optString("status").orEmpty().ifBlank { "PENDING" },
                        cfPaymentId = json?.optString("cfPaymentId").orEmpty(),
                        materialId = json?.optString("materialId").orEmpty(),
                        message = json?.optString("message").orEmpty()
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
