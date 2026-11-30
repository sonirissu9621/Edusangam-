package com.example.payment

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import com.example.model.PaymentTransaction
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Client-side checkout return events emitted when the user returns from Cashfree Hosted Web Checkout.
 *
 * SECURITY RULE:
 * PaymentVerify NEVER unlocks a PDF or marks a transaction SUCCESS locally.
 * It ONLY notifies the app to call the Cloudflare Worker `/api/payments/verify-order` endpoint
 * and listen for backend-written Firestore entitlement updates.
 */
sealed interface CashfreeSdkEvent {
    data class PaymentVerify(val orderId: String) : CashfreeSdkEvent
    data class PaymentFailure(
        val orderId: String,
        val message: String,
        val code: String? = null
    ) : CashfreeSdkEvent
}

object CashfreePaymentBridge {
    private val _events = MutableSharedFlow<CashfreeSdkEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<CashfreeSdkEvent> = _events.asSharedFlow()

    fun emitPaymentVerify(orderId: String) {
        val clean = orderId.trim()
        if (CashfreePaymentManager.isValidReturnOrderId(clean)) {
            _events.tryEmit(CashfreeSdkEvent.PaymentVerify(orderId = clean))
        }
    }

    fun emitPaymentFailure(orderId: String, message: String, code: String? = null) {
        _events.tryEmit(
            CashfreeSdkEvent.PaymentFailure(
                orderId = orderId.trim(),
                message = message.ifBlank { "Payment was not completed." },
                code = code
            )
        )
    }
}

data class ResumedOrderCandidate(
    val transaction: PaymentTransaction,
    val isCashfreeOrder: Boolean,
    val resolvedEnvironment: String?
)

/**
 * Pure, deterministic policy for resuming a PENDING order after app closure/restart.
 *
 * SECURITY & CONSISTENCY GUARANTEE:
 * - A pending Cashfree order MUST resume using ONLY the `cfEnvironment` persisted on that
 *   exact transaction (`SANDBOX` or `PRODUCTION`) — NEVER an unrelated Admin Panel setting.
 * - Expired orders or legacy sessions missing an explicit `cfEnvironment` are not resumed.
 */
object PendingOrderResumePolicy {
    fun normalizeValidEnvironment(raw: String?): String? {
        val upper = raw?.trim()?.uppercase().orEmpty()
        return if (upper == "SANDBOX" || upper == "PRODUCTION") upper else null
    }

    fun resolveResumableOrder(
        transactions: List<PaymentTransaction>,
        materialId: String,
        cashfreeEnabled: Boolean = true,
        nowMillis: Long = System.currentTimeMillis()
    ): ResumedOrderCandidate? {
        if (!cashfreeEnabled) return null
        val pendingMatches = transactions.filter {
            it.materialId == materialId && it.status == "PENDING"
        }

        for (candidate in pendingMatches) {
            val expiresAtMs = candidate.expiresAt?.toDate()?.time
            if (expiresAtMs != null && expiresAtMs <= nowMillis) {
                continue
            }

            if (candidate.paymentSessionId.isNotBlank()) {
                val persistedEnv = normalizeValidEnvironment(candidate.cfEnvironment) ?: continue
                return ResumedOrderCandidate(
                    transaction = candidate,
                    isCashfreeOrder = true,
                    resolvedEnvironment = persistedEnv
                )
            }
        }
        return null
    }
}

object CashfreePaymentManager {
    private val ORDER_ID_PATTERN = Regex("^[a-zA-Z0-9_-]{2,128}$")
    private val PAYMENT_REF_PATTERN = Regex("^PAYREF_[A-F0-9]{12}$", RegexOption.IGNORE_CASE)

    fun isValidReturnOrderId(orderId: String?): Boolean {
        val clean = orderId?.trim().orEmpty()
        return ORDER_ID_PATTERN.matches(clean)
    }

    /**
     * Deterministically constructs the HTTPS Hosted Web Checkout URL hosted on EduSangam's
     * Cloudflare Worker (`/api/payments/checkout?orderId=...&ref=...`).
     * Works seamlessly on direct APK installs (GitHub Releases) without Play Store installer blocks.
     */
    fun buildHostedCheckoutUrl(
        workerBaseUrl: String,
        orderId: String,
        paymentReference: String
    ): String? {
        val cleanBase = workerBaseUrl.trim().trimEnd('/')
        val cleanOrderId = orderId.trim()
        val cleanRef = paymentReference.trim()
        if (!cleanBase.startsWith("https://")) return null
        if (!ORDER_ID_PATTERN.matches(cleanOrderId)) return null
        if (!PAYMENT_REF_PATTERN.matches(cleanRef)) return null
        val parsed = runCatching { URI(cleanBase) }.getOrNull() ?: return null
        if (!parsed.scheme.equals("https", ignoreCase = true) || parsed.host.isNullOrBlank()) {
            return null
        }
        val encodedOrder = URLEncoder.encode(cleanOrderId, StandardCharsets.UTF_8.name())
        val encodedRef = URLEncoder.encode(cleanRef, StandardCharsets.UTF_8.name())
        return "$cleanBase/api/payments/checkout?orderId=$encodedOrder&ref=$encodedRef"
    }

    /**
     * Resolves and validates the final Hosted Web Checkout HTTPS URL, ensuring it matches the
     * configured Cloudflare Worker host before launching the device browser.
     */
    fun resolveSafeCheckoutUrl(
        workerBaseUrl: String,
        backendCheckoutUrl: String?,
        orderId: String,
        paymentReference: String
    ): String? {
        val cleanBase = workerBaseUrl.trim().trimEnd('/')
        val baseHost = runCatching { URI(cleanBase).host?.lowercase() }.getOrNull()
        val candidate = backendCheckoutUrl?.trim().orEmpty()
        if (candidate.startsWith("https://") && !baseHost.isNullOrBlank()) {
            val candidateUri = runCatching { URI(candidate) }.getOrNull()
            if (candidateUri != null &&
                candidateUri.scheme.equals("https", ignoreCase = true) &&
                candidateUri.host?.lowercase() == baseHost &&
                candidateUri.path == "/api/payments/checkout"
            ) {
                return candidate
            }
        }
        return buildHostedCheckoutUrl(
            workerBaseUrl = cleanBase,
            orderId = orderId,
            paymentReference = paymentReference
        )
    }

    /**
     * Launches Cashfree Hosted Web Checkout in the user's secure HTTPS browser.
     * Supports UPI apps (PhonePe, GPay, Paytm, BHIM), Cards, NetBanking, and Wallets,
     * and returns to EduSangam via `edusangam://payment-return` for server-side verification.
     * Zero Cashfree credentials exist on Android.
     */
    fun launchHostedWebCheckout(
        activity: Activity,
        workerBaseUrl: String,
        backendCheckoutUrl: String?,
        orderId: String,
        paymentReference: String
    ): Result<Unit> {
        val safeUrl = resolveSafeCheckoutUrl(
            workerBaseUrl = workerBaseUrl,
            backendCheckoutUrl = backendCheckoutUrl,
            orderId = orderId,
            paymentReference = paymentReference
        ) ?: return Result.failure(
            IllegalArgumentException(
                "Unable to build a valid HTTPS Cashfree Hosted Checkout link. Please tap Create Fresh Payment Order."
            )
        )

        return try {
            val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
            }
            activity.startActivity(browserIntent)
            Result.success(Unit)
        } catch (e: ActivityNotFoundException) {
            Result.failure(
                IllegalStateException(
                    "No web browser was found on this device to open Cashfree Hosted Checkout.",
                    e
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
