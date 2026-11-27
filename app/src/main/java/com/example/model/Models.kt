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
    val deviceResetCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    @ServerTimestamp val lastLoginAt: Timestamp? = null
)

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
    val isPyq: Boolean get() = materialType.equals("PYQ", ignoreCase = true)
    val isFreeAccess: Boolean get() = isFree || priceInr <= 0L
}

@Keep
@IgnoreExtraProperties
data class UserPurchase(
    @DocumentId val id: String = "",
    val userId: String = "",
    val materialId: String = "",
    val materialTitle: String = "",
    val subjectName: String = "",
    val programmeName: String = "",
    val transactionId: String = "",
    val amountInr: Long = 0L,
    val status: String = "VERIFIED",
    val verifiedBy: String = "",
    @ServerTimestamp val purchasedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PaymentTransaction(
    @DocumentId val id: String = "",
    val userId: String = "",
    val userEmail: String = "",
    val materialId: String = "",
    val materialTitle: String = "",
    val subjectName: String = "",
    val programmeName: String = "",
    val amountInr: Long = 0L,
    val currency: String = "INR",
    val gatewayProvider: String = "UPI & QR Scanner",
    val gatewayReference: String = "",
    val status: String = "PENDING",
    val failureReason: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PaymentGatewayConfig(
    @DocumentId val id: String = "",
    val providerName: String = "UPI & QR Scanner",
    val merchantName: String = "EDUSANGAM",
    val publicKeyId: String = "",
    val orderCreationUrl: String = "",
    val verificationApiUrl: String = "",
    val upiMerchantHandle: String = "",
    val qrImageBase64: String = "",
    val paymentInstructions: String = "Pay via any UPI app (GPay, PhonePe, Paytm, BHIM) or scan the QR code, then submit your 12-digit UTR number below.",
    val currency: String = "INR",
    val enabled: Boolean = false,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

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
    val supportNote: String = "For payment verification queries, share your Transaction ID and 12-digit UTR number.",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

object EduSangamConstants {
    const val BOOTSTRAPPED_SUPER_ADMIN_EMAIL = "rishabhsoni962@gmail.com"
    const val UOA_UNIVERSITY_ID = "univ_allahabad"
    const val PROG_BA_ID = "prog_uoa_ba"
    const val PROG_BSC_ID = "prog_uoa_bsc"
    const val PAYMENT_CONFIG_DOC_ID = "payment_gateway"
    const val SUPPORT_CONFIG_DOC_ID = "support_contact"
    const val GENERAL_PYQ_SUBJECT_ID = "general_pyq"
    const val COMING_SOON_TEXT = "Coming Soon – We're working hard to bring this programme to EDUSANGAM."
    const val DEVICE_MISMATCH_TEXT = "This account is already registered on another device. Only one device is allowed per account."
}
