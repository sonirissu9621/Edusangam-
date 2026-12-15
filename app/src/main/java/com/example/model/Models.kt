package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class AccessLevel {
    GUEST,
    REGISTERED_USER,
    SUPER_ADMIN
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val fullName: String = "",
    val phone: String = "",
    val programmePref: String = "",
    val role: String = "student",
    val accountStatus: String = "active",
    val registeredDeviceId: String = "",
    val registeredDeviceName: String = "",
    val activeSessionId: String = "",
    val activeDeviceId: String = "",
    val activeDeviceName: String = "",
    @ServerTimestamp val sessionStartedAt: Timestamp? = null,
    val sessionMode: String = "",
    @ServerTimestamp val sessionRevokedAt: Timestamp? = null,
    val deviceResetCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    @ServerTimestamp val lastLoginAt: Timestamp? = null
) {
    val isSingleSessionMigrated: Boolean
        get() = sessionMode == EduSangamConstants.SESSION_MODE_SINGLE_ACTIVE

    val effectiveActiveDeviceName: String
        get() = activeDeviceName.ifBlank { registeredDeviceName }

    val hasActiveSession: Boolean
        get() = activeSessionId.isNotBlank()
}

@Keep
@IgnoreExtraProperties
data class AdminRecord(
    @DocumentId val id: String = "",
    val email: String = "",
    val displayName: String = "",
    val grantedBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class University(
    @DocumentId val id: String = "",
    val name: String = "",
    val location: String = "",
    val description: String = "",
    val active: Boolean = false,
    val comingSoon: Boolean = true,
    val visible: Boolean = true,
    val sortOrder: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Programme(
    @DocumentId val id: String = "",
    val universityId: String = "",
    val name: String = "",
    val shortCode: String = "",
    val description: String = "",
    val active: Boolean = false,
    val comingSoon: Boolean = true,
    val visible: Boolean = true,
    val sortOrder: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AcademicYear(
    @DocumentId val id: String = "",
    val universityId: String = "",
    val programmeId: String = "",
    val name: String = "",
    val yearNumber: Long = 1L,
    val visible: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Semester(
    @DocumentId val id: String = "",
    val universityId: String = "",
    val programmeId: String = "",
    val academicYearId: String = "",
    val name: String = "",
    val semesterNumber: Long = 1L,
    val visible: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Subject(
    @DocumentId val id: String = "",
    val universityId: String = "",
    val programmeId: String = "",
    val academicYearId: String = "",
    val semesterId: String = "",
    val name: String = "",
    val subjectCode: String = "",
    val description: String = "",
    val visible: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StudyMaterial(
    @DocumentId val id: String = "",
    val universityId: String = "",
    val programmeId: String = "",
    val academicYearId: String = "",
    val semesterId: String = "",
    val subjectId: String = "",
    val productId: String = "",
    val category: String = "NOTES",
    val storagePath: String = "",
    val title: String = "",
    val description: String = "",
    val priceInr: Long = 0L,
    val materialType: String = "NOTES",
    val isFree: Boolean = false,
    val examYear: String = "",
    val pageCount: Long = 1L,
    val fileSizeBytes: Long = 0L,
    val chunkCount: Long = 1L,
    val sha256Checksum: String = "",
    val published: Boolean = true,
    val uploadedBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val effectiveProductId: String get() = productId.ifBlank { id }
    val isPyq: Boolean get() = materialType.equals("PYQ", ignoreCase = true)
    val isSyllabus: Boolean
        get() = category.equals("SYLLABUS", ignoreCase = true) ||
            title.contains("syllabus", ignoreCase = true)
    val isRevisionSeries: Boolean
        get() = category.equals("REVISION_SERIES", ignoreCase = true) ||
            title.contains("revision", ignoreCase = true) ||
            title.contains("series", ignoreCase = true)
    val isOpenFreeLibrary: Boolean
        get() = category.equals(EduSangamConstants.OPEN_FREE_LIBRARY_CATEGORY, ignoreCase = true) ||
            subjectId.equals(EduSangamConstants.OPEN_FREE_LIBRARY_SUBJECT_ID, ignoreCase = true)
    val isFreeAccess: Boolean get() = isFree || priceInr <= 0L
}

@Keep
@IgnoreExtraProperties
data class UserPurchase(
    @DocumentId val id: String = "",
    val purchaseId: String = "",
    val userId: String = "",
    val studentUid: String = "",
    val productId: String = "",
    val materialId: String = "",
    val pdfId: String = "",
    val materialTitle: String = "",
    val subjectName: String = "",
    val programmeName: String = "",
    val transactionId: String = "",
    val gatewayPaymentId: String = "",
    val amountInr: Long = 0L,
    val amount: Long = 0L,
    val currency: String = "INR",
    val paymentStatus: String = "SUCCESS",
    val verifiedBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val verifiedAt: Timestamp? = null,
    @ServerTimestamp val purchasedAt: Timestamp? = null
) {
    val effectivePdfId: String get() = materialId.ifBlank { pdfId.ifBlank { id } }
    val effectiveAmount: Long get() = if (amountInr > 0L) amountInr else amount
    val isVerifiedPurchase: Boolean get() = paymentStatus == "SUCCESS"
}

@Keep
@IgnoreExtraProperties
data class PaymentTransaction(
    @DocumentId val id: String = "",
    val userId: String = "",
    val userEmail: String = "",
    val productId: String = "",
    val materialId: String = "",
    val materialTitle: String = "",
    val subjectName: String = "",
    val programmeName: String = "",
    val amountInr: Long = 0L,
    val currency: String = "INR",
    val gatewayProvider: String = "Cashfree PG",
    val gatewayReference: String = "",
    val paymentReference: String = "",
    val cashfreeOrderId: String = "",
    val cfPaymentId: String = "",
    val paymentSessionId: String = "",
    val cfEnvironment: String = "",
    val qrCodeUrl: String = "",
    val upiIntentUrl: String = "",
    val status: String = "PENDING",
    val failureReason: String = "",
    val expiresAt: Timestamp? = null,
    @ServerTimestamp val verifiedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val isSuccessful: Boolean get() = status == "VERIFIED" || status == "SUCCESS"
    val isPendingLike: Boolean get() = status == "PENDING" || status == "VERIFICATION_SUBMITTED"
    val isFailedLike: Boolean get() = status == "FAILED" || status == "EXPIRED" || status == "CANCELLED"
}

@Keep
@IgnoreExtraProperties
data class PaymentGatewayConfig(
    @DocumentId val id: String = "",
    val providerName: String = "Cashfree PG",
    val merchantName: String = "EDUSANGAM",
    val publicKeyId: String = "",
    val orderCreationUrl: String = "",
    val verificationApiUrl: String = "",
    val upiMerchantHandle: String = "",
    val qrImageBase64: String = "",
    val paymentInstructions: String = "Complete your payment securely via Cashfree Payment Gateway (UPI, QR, or supported methods). Your PDF unlocks automatically after backend verification.",
    val cashfreeEnabled: Boolean = true,
    val cashfreeEnvironment: String = EduSangamConstants.DEFAULT_CASHFREE_ENVIRONMENT,
    val paymentWorkerBaseUrl: String = EduSangamConstants.DEFAULT_PAYMENT_WORKER_BASE_URL,
    val cloudFunctionsBaseUrl: String = "",
    val currency: String = "INR",
    val enabled: Boolean = false,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val effectivePaymentWorkerUrl: String
        get() {
            val trimmed = paymentWorkerBaseUrl.trim().trimEnd('/')
            return if (trimmed.startsWith("https://")) {
                trimmed
            } else {
                EduSangamConstants.DEFAULT_PAYMENT_WORKER_BASE_URL
            }
        }

    val effectivePushBackendUrl: String
        get() {
            val customPushUrl = cloudFunctionsBaseUrl.trim().trimEnd('/')
            return if (customPushUrl.startsWith("https://")) {
                customPushUrl
            } else {
                effectivePaymentWorkerUrl
            }
        }

    val effectiveCashfreeEnvironment: String
        get() = if (cashfreeEnvironment.equals("SANDBOX", ignoreCase = true)) {
            "SANDBOX"
        } else {
            "PRODUCTION"
        }
}

@Keep
@IgnoreExtraProperties
data class DeviceResetRequest(
    @DocumentId val id: String = "",
    val userId: String = "",
    val userEmail: String = "",
    val currentDeviceId: String = "",
    val requestedDeviceId: String = "",
    val requestedDeviceName: String = "",
    val reason: String = "",
    val status: String = "PENDING",
    val reviewedBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SecurityLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val userEmail: String = "",
    val eventType: String = "",
    val deviceId: String = "",
    val deviceName: String = "",
    val details: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SupportContactConfig(
    @DocumentId val id: String = "",
    val supportEmail: String = "",
    val whatsappNumber: String = "",
    val phoneNumber: String = "",
    val telegramLink: String = "",
    val supportHours: String = "Mon–Sat, 10:00 AM – 7:00 PM IST",
    val supportNote: String = "For payment verification queries, share your Cashfree Order / Transaction ID.",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AdminPresence(
    @DocumentId val id: String = "",
    val online: Boolean = false,
    val statusText: String = "Offline • Replies soon",
    val updatedBy: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SupportChatThread(
    @DocumentId val id: String = "",
    val studentUid: String = "",
    val studentName: String = "",
    val studentEmail: String = "",
    val lastMessage: String = "",
    val lastMessageSenderRole: String = "student",
    @ServerTimestamp val lastMessageAt: Timestamp? = null,
    val unreadByAdmin: Long = 0L,
    val unreadByStudent: Long = 0L,
    val status: String = "OPEN",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val conversationId: String = "",
    val studentUid: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val senderRole: String = "student",
    val text: String = "",
    val status: String = "SENT",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val readAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BroadcastNotification(
    @DocumentId val id: String = "",
    val title: String = "",
    val message: String = "",
    val audienceType: String = "ALL",
    val targetUids: List<String> = emptyList(),
    val targetGroup: String = "",
    val destinationType: String = "NONE",
    val destinationId: String = "",
    val destinationLabel: String = "",
    val sentBy: String = "",
    val sentByEmail: String = "",
    val recipientCount: Long = 0L,
    val pushSentCount: Long = 0L,
    val pushFailedCount: Long = 0L,
    val archived: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserNotification(
    @DocumentId val id: String = "",
    val notificationId: String = "",
    val userId: String = "",
    val title: String = "",
    val message: String = "",
    val audienceType: String = "ALL",
    val destinationType: String = "NONE",
    val destinationId: String = "",
    val destinationLabel: String = "",
    val read: Boolean = false,
    @ServerTimestamp val readAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
)

object EduSangamConstants {
    const val BOOTSTRAPPED_SUPER_ADMIN_EMAIL = "rishabhsoni962@gmail.com"
    const val UOA_UNIVERSITY_ID = "univ_allahabad"
    const val PROG_BA_ID = "prog_uoa_ba"
    const val PROG_BSC_ID = "prog_uoa_bsc"
    const val PAYMENT_CONFIG_DOC_ID = "payment_gateway"
    const val SUPPORT_CONFIG_DOC_ID = "support_contact"
    const val ADMIN_PRESENCE_DOC_ID = "admin_presence"
    const val GENERAL_PYQ_SUBJECT_ID = "general_pyq"
    const val OPEN_FREE_LIBRARY_SUBJECT_ID = "open_free_library"
    const val OPEN_FREE_LIBRARY_CATEGORY = "OPEN_FREE_LIBRARY"
    const val DEFAULT_PAYMENT_WORKER_BASE_URL = "https://edusangam-payment.rishabhsoni962.workers.dev"
    const val DEFAULT_CASHFREE_ENVIRONMENT = "PRODUCTION"
    const val COMING_SOON_TEXT = "Coming Soon – We're working hard to bring this programme to EDUSANGAM."
    const val SESSION_MODE_SINGLE_ACTIVE = "single_active_session"
    const val SINGLE_SESSION_POLICY_TEXT =
        "Single Active Session Security: You can stay signed in on one device at a time. Signing in on a new device automatically signs out your previous device while keeping all purchased PDFs intact."
    const val DEVICE_MISMATCH_TEXT = "This account is already registered on another device. Only one device is allowed per account."
}

/**
 * Validates and normalizes 10-digit Indian mobile numbers for new student registrations.
 * Accepts optional +91 / 91 / leading 0 / spaces / hyphens and validates strictly against `^[6-9][0-9]{9}$`.
 */
object IndianMobileValidator {
    private val INDIAN_MOBILE_REGEX = Regex("^[6-9][0-9]{9}$")

    fun normalizeTenDigit(raw: String): String {
        val digitsOnly = raw.filter { it.isDigit() }
        return when {
            digitsOnly.length == 12 && digitsOnly.startsWith("91") -> digitsOnly.substring(2)
            digitsOnly.length == 11 && digitsOnly.startsWith("0") -> digitsOnly.substring(1)
            else -> digitsOnly
        }
    }

    fun isValid(raw: String): Boolean {
        val normalized = normalizeTenDigit(raw)
        return INDIAN_MOBILE_REGEX.matches(normalized)
    }

    fun validationErrorOrNull(raw: String): String? {
        if (raw.isBlank()) return "Mobile number is required to complete registration."
        val normalized = normalizeTenDigit(raw)
        if (normalized.length != 10) {
            return "Please enter a valid 10-digit Indian mobile number."
        }
        if (!INDIAN_MOBILE_REGEX.matches(normalized)) {
            return "Indian mobile numbers must start with 6, 7, 8, or 9."
        }
        return null
    }
}
