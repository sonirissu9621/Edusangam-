package com.example

import com.example.model.EduSangamConstants
import com.example.model.PaymentGatewayConfig
import com.example.model.PaymentTransaction
import com.example.model.UserPurchase
import com.example.payment.PendingOrderResumePolicy
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class PendingOrderResumePolicyTest {

    @Test
    fun pendingCashfreeOrder_resumesWithItsOwnPersistedEnvironment_independentOfAdminSetting() {
        val now = 1_760_000_000_000L
        val futureExpiry = Timestamp(Date(now + 15 * 60 * 1000L))
        val sandboxTxn = PaymentTransaction(
            id = "TXN_EDS_RESUME_01",
            materialId = "mat_hist_01",
            cashfreeOrderId = "cf_ord_01",
            paymentSessionId = "session_sandbox_123",
            cfEnvironment = "SANDBOX",
            status = "PENDING",
            expiresAt = futureExpiry
        )

        val resumed = PendingOrderResumePolicy.resolveResumableOrder(
            transactions = listOf(sandboxTxn),
            materialId = "mat_hist_01",
            cashfreeEnabled = true,
            nowMillis = now
        )

        assertNotNull(resumed)
        assertTrue(resumed!!.isCashfreeOrder)
        assertEquals("TXN_EDS_RESUME_01", resumed.transaction.id)
        assertEquals("SANDBOX", resumed.resolvedEnvironment)
    }

    @Test
    fun pendingCashfreeOrder_inProduction_preservesProductionEnvironment() {
        val now = 1_760_000_000_000L
        val prodTxn = PaymentTransaction(
            id = "TXN_EDS_PROD_01",
            materialId = "mat_hist_02",
            paymentSessionId = "session_prod_987",
            cfEnvironment = "PRODUCTION",
            status = "PENDING",
            expiresAt = Timestamp(Date(now + 10 * 60 * 1000L))
        )

        val resumed = PendingOrderResumePolicy.resolveResumableOrder(
            transactions = listOf(prodTxn),
            materialId = "mat_hist_02",
            cashfreeEnabled = true,
            nowMillis = now
        )

        assertNotNull(resumed)
        assertEquals("PRODUCTION", resumed!!.resolvedEnvironment)
    }

    @Test
    fun pendingCashfreeOrder_withoutPersistedCfEnvironment_isNotResumedToPreventEnvMismatch() {
        val now = 1_760_000_000_000L
        val legacyTxn = PaymentTransaction(
            id = "TXN_EDS_LEGACY_01",
            materialId = "mat_hist_03",
            paymentSessionId = "session_unknown_env",
            cfEnvironment = "",
            status = "PENDING",
            expiresAt = Timestamp(Date(now + 10 * 60 * 1000L))
        )

        val resumed = PendingOrderResumePolicy.resolveResumableOrder(
            transactions = listOf(legacyTxn),
            materialId = "mat_hist_03",
            cashfreeEnabled = true,
            nowMillis = now
        )

        assertNull(resumed)
    }

    @Test
    fun expiredPendingOrder_isNeverResumed() {
        val now = 1_760_000_000_000L
        val expiredTxn = PaymentTransaction(
            id = "TXN_EDS_EXPIRED_01",
            materialId = "mat_hist_01",
            paymentSessionId = "session_old",
            cfEnvironment = "SANDBOX",
            status = "PENDING",
            expiresAt = Timestamp(Date(now - 60_000L))
        )

        val resumed = PendingOrderResumePolicy.resolveResumableOrder(
            transactions = listOf(expiredTxn),
            materialId = "mat_hist_01",
            cashfreeEnabled = true,
            nowMillis = now
        )

        assertNull(resumed)
    }

    @Test
    fun legacyManualUpiPendingOrder_withoutCashfreeSession_isNeverResumed() {
        val now = 1_760_000_000_000L
        val legacyManualTxn = PaymentTransaction(
            id = "TXN_EDS_MANUAL_01",
            materialId = "mat_hist_01",
            gatewayProvider = "UPI & QR Scanner",
            paymentSessionId = "",
            cfEnvironment = "",
            status = "PENDING",
            expiresAt = Timestamp(Date(now + 15 * 60 * 1000L))
        )

        assertNull(
            PendingOrderResumePolicy.resolveResumableOrder(
                transactions = listOf(legacyManualTxn),
                materialId = "mat_hist_01",
                cashfreeEnabled = true,
                nowMillis = now
            )
        )
        assertNull(
            PendingOrderResumePolicy.resolveResumableOrder(
                transactions = listOf(legacyManualTxn),
                materialId = "mat_hist_01",
                cashfreeEnabled = false,
                nowMillis = now
            )
        )
    }

    @Test
    fun environmentNormalization_rejectsUnknownOrBlankValues() {
        assertEquals("SANDBOX", PendingOrderResumePolicy.normalizeValidEnvironment("sandbox"))
        assertEquals("PRODUCTION", PendingOrderResumePolicy.normalizeValidEnvironment(" PRODUCTION "))
        assertNull(PendingOrderResumePolicy.normalizeValidEnvironment(""))
        assertNull(PendingOrderResumePolicy.normalizeValidEnvironment("STAGING"))
        assertNull(PendingOrderResumePolicy.normalizeValidEnvironment(null))
    }

    @Test
    fun transactionStatusHelpers_classifySuccessPendingFailedCancelledCorrectly() {
        assertTrue(PaymentTransaction(status = "SUCCESS").isSuccessful)
        assertFalse(PaymentTransaction(status = "PENDING").isSuccessful)
        assertTrue(PaymentTransaction(status = "PENDING").isPendingLike)
        assertTrue(PaymentTransaction(status = "FAILED").isFailedLike)
        assertTrue(PaymentTransaction(status = "CANCELLED").isFailedLike)
        assertTrue(PaymentTransaction(status = "EXPIRED").isFailedLike)
    }

    @Test
    fun paymentGatewayConfig_defaultsToDeployedProductionCloudflareWorker() {
        val cfg = PaymentGatewayConfig()
        assertTrue(cfg.cashfreeEnabled)
        assertEquals("PRODUCTION", cfg.effectiveCashfreeEnvironment)
        assertEquals(
            "https://edusangam-payment.rishabhsoni962.workers.dev",
            cfg.effectivePaymentWorkerUrl
        )
        assertEquals(
            EduSangamConstants.DEFAULT_PAYMENT_WORKER_BASE_URL,
            cfg.effectivePaymentWorkerUrl
        )
        assertEquals(
            EduSangamConstants.DEFAULT_PAYMENT_WORKER_BASE_URL,
            cfg.effectivePushBackendUrl
        )
    }

    @Test
    fun paymentGatewayConfig_rejectsBlankOrHttpUrlAndTrimsCustomHttpsUrl() {
        assertEquals(
            "https://edusangam-payment.rishabhsoni962.workers.dev",
            PaymentGatewayConfig(paymentWorkerBaseUrl = "").effectivePaymentWorkerUrl
        )
        assertEquals(
            "https://edusangam-payment.rishabhsoni962.workers.dev",
            PaymentGatewayConfig(paymentWorkerBaseUrl = "http://insecure.example.com").effectivePaymentWorkerUrl
        )
        assertEquals(
            "https://custom-worker.example.workers.dev",
            PaymentGatewayConfig(paymentWorkerBaseUrl = "  https://custom-worker.example.workers.dev/  ").effectivePaymentWorkerUrl
        )
    }

    @Test
    fun userPurchase_isVerifiedPurchase_onlyWhenPaymentStatusIsSuccess() {
        assertTrue(UserPurchase(paymentStatus = "SUCCESS").isVerifiedPurchase)
        assertFalse(UserPurchase(paymentStatus = "PENDING").isVerifiedPurchase)
        assertFalse(UserPurchase(paymentStatus = "FAILED").isVerifiedPurchase)
        assertFalse(UserPurchase(paymentStatus = "REVOKED").isVerifiedPurchase)
        assertFalse(UserPurchase(paymentStatus = "").isVerifiedPurchase)
    }

    @Test
    fun hostedWebCheckoutUrl_buildsSafeWorkerHttpsUrlAndRejectsUntrustedHosts() {
        val built = com.example.payment.CashfreePaymentManager.buildHostedCheckoutUrl(
            workerBaseUrl = "https://edusangam-payment.rishabhsoni9621.workers.dev/",
            orderId = "TXN_EDS_1795986857856_2E8881ED",
            paymentReference = "PAYREF_51357EE1ED80"
        )
        assertEquals(
            "https://edusangam-payment.rishabhsoni9621.workers.dev/api/payments/checkout?orderId=TXN_EDS_1795986857856_2E8881ED&ref=PAYREF_51357EE1ED80",
            built
        )

        // Rejects non-HTTPS worker URLs or malformed orderId/reference
        assertNull(
            com.example.payment.CashfreePaymentManager.buildHostedCheckoutUrl(
                workerBaseUrl = "http://edusangam-payment.rishabhsoni9621.workers.dev",
                orderId = "TXN_EDS_1234",
                paymentReference = "PAYREF_51357EE1ED80"
            )
        )
        assertNull(
            com.example.payment.CashfreePaymentManager.buildHostedCheckoutUrl(
                workerBaseUrl = "https://edusangam-payment.rishabhsoni9621.workers.dev",
                orderId = "TXN_EDS_1234",
                paymentReference = "INVALID_REF"
            )
        )

        // Rejects backendCheckoutUrl pointing to a different host (prevents open redirect / phishing)
        val safeResolved = com.example.payment.CashfreePaymentManager.resolveSafeCheckoutUrl(
            workerBaseUrl = "https://edusangam-payment.rishabhsoni9621.workers.dev",
            backendCheckoutUrl = "https://evil.example.com/api/payments/checkout?orderId=TXN_EDS_1234&ref=PAYREF_51357EE1ED80",
            orderId = "TXN_EDS_1234",
            paymentReference = "PAYREF_51357EE1ED80"
        )
        assertEquals(
            "https://edusangam-payment.rishabhsoni9621.workers.dev/api/payments/checkout?orderId=TXN_EDS_1234&ref=PAYREF_51357EE1ED80",
            safeResolved
        )

        // Deep link return order_id validator rejects XSS / invalid chars
        assertTrue(com.example.payment.CashfreePaymentManager.isValidReturnOrderId("TXN_EDS_1795986857856_2E8881ED"))
        assertFalse(com.example.payment.CashfreePaymentManager.isValidReturnOrderId("<script>alert(1)</script>"))
        assertFalse(com.example.payment.CashfreePaymentManager.isValidReturnOrderId(""))
    }
}

