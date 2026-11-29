package com.example.payment

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import com.cashfree.pg.api.CFPaymentGatewayService
import com.cashfree.pg.core.api.CFSession
import com.cashfree.pg.core.api.exception.CFException
import com.cashfree.pg.core.api.webcheckout.CFWebCheckoutPayment
import com.example.model.PaymentTransaction
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Client-side SDK callback events emitted by Cashfree's CFCheckoutResponseCallback in MainActivity.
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
        _events.tryEmit(CashfreeSdkEvent.PaymentVerify(orderId = orderId.trim()))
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
 * - Expired orders or legacy Cashfree sessions missing an explicit `cfEnvironment` are not
 *   resumed into SDK checkout, preventing Sandbox/Production session mismatches.
 */
object PendingOrderResumePolicy {
    fun normalizeValidEnvironment(raw: String?): String? {
        val upper = raw?.trim()?.uppercase().orEmpty()
        return if (upper == "SANDBOX" || upper == "PRODUCTION") upper else null
    }

    fun resolveResumableOrder(
        transactions: List<PaymentTransaction>,
        materialId: String,
        cashfreeEnabled: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): ResumedOrderCandidate? {
        val pendingMatches = transactions.filter {
            it.materialId == materialId && it.status == "PENDING"
        }

        for (candidate in pendingMatches) {
            val expiresAtMs = candidate.expiresAt?.toDate()?.time
            if (expiresAtMs != null && expiresAtMs <= nowMillis) {
                continue
            }

            val hasCashfreeSession = candidate.paymentSessionId.isNotBlank()
            if (hasCashfreeSession) {
                // Strictly require the order's own persisted cfEnvironment (never guess from Admin config)
                val persistedEnv = normalizeValidEnvironment(candidate.cfEnvironment) ?: continue
                return ResumedOrderCandidate(
                    transaction = candidate,
                    isCashfreeOrder = true,
                    resolvedEnvironment = persistedEnv
                )
            } else if (!cashfreeEnabled) {
                return ResumedOrderCandidate(
                    transaction = candidate,
                    isCashfreeOrder = false,
                    resolvedEnvironment = null
                )
            }
        }
        return null
    }
}

object CashfreePaymentManager {
    /**
     * Launches the official Cashfree Android SDK Web Checkout flow using ONLY backend-issued
     * orderId + paymentSessionId + explicit environment ("SANDBOX" or "PRODUCTION").
     * Zero Cashfree credentials exist on Android.
     */
    fun launchWebCheckout(
        activity: Activity,
        orderId: String,
        paymentSessionId: String,
        environment: String
    ): Result<Unit> {
        if (orderId.isBlank() || paymentSessionId.isBlank()) {
            return Result.failure(
                IllegalArgumentException("Missing Cashfree order session from payment backend.")
            )
        }
        val normalizedEnv = PendingOrderResumePolicy.normalizeValidEnvironment(environment)
            ?: return Result.failure(
                IllegalArgumentException(
                    "Invalid Cashfree environment on payment order. Create a fresh order to continue."
                )
            )

        return try {
            val cfEnv = if (normalizedEnv == "PRODUCTION") {
                CFSession.Environment.PRODUCTION
            } else {
                CFSession.Environment.SANDBOX
            }

            val cfSession = CFSession.CFSessionBuilder()
                .setEnvironment(cfEnv)
                .setPaymentSessionID(paymentSessionId.trim())
                .setOrderId(orderId.trim())
                .build()

            val cfWebCheckoutPayment = CFWebCheckoutPayment.CFWebCheckoutPaymentBuilder()
                .setSession(cfSession)
                .build()

            CFPaymentGatewayService.getInstance().doPayment(activity, cfWebCheckoutPayment)
            Result.success(Unit)
        } catch (e: CFException) {
            Result.failure(IllegalStateException(e.message ?: "Unable to launch Cashfree checkout.", e))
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
