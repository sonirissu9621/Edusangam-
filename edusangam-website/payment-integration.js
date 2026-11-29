/**
 * EduSangam — Future PhonePe Payment Gateway Frontend Contract (PREPARATION ONLY)
 *
 * STATUS: NOT INTEGRATED YET — Pending PhonePe Payment Gateway merchant approval.
 *
 * SECURITY ARCHITECTURE GUARANTEES:
 * 1. NEVER stores PhonePe Merchant Credentials, Client Secret, or Salt Key in frontend code.
 * 2. NEVER trusts a browser redirect or client-side callback to unlock a PDF.
 * 3. NEVER simulates or fabricates successful payment responses.
 * 4. All order creation, PhonePe checkout initialization, webhook signature verification,
 *    server-side status checks, Firestore purchase record creation
 *    (users/{uid}/purchases/{materialId} with canonical paymentStatus: "SUCCESS"),
 *    and individual PDF access grants MUST execute exclusively on trusted backend servers.
 */

(function (global) {
  "use strict";

  const EduSangamPaymentPrep = {
    isPaymentGatewayReady: function () {
      const cfg = (global.EDUSANGAM_CONFIG && global.EDUSANGAM_CONFIG.paymentGateway) || {};
      return Boolean(
        cfg.enabled === true &&
          typeof cfg.backendApiBaseUrl === "string" &&
          cfg.backendApiBaseUrl.trim().startsWith("https://")
      );
    },

    /**
     * Future Server-Side Order Creation Contract (POST /payments/phonepe/create-order)
     *
     * Expected Backend Behavior (after merchant approval):
     * - Verifies Firebase Auth ID Token (Bearer header)
     * - Reads authoritative PDF price from Firestore study_materials/{materialId}
     * - Creates a unique merchantOrderId & PENDING record in transactions/{transactionId}
     * - Calls official PhonePe Payment Gateway Create Payment API using server-only secrets
     * - Returns { merchantOrderId, transactionId, checkoutRedirectUrl, amountInr, currency: "INR" }
     */
    createIndividualPdfOrder: async function (params) {
      if (!this.isPaymentGatewayReady()) {
        return {
          ok: false,
          code: "PAYMENT_GATEWAY_NOT_ACTIVATED",
          message:
            "PhonePe Payment Gateway is not yet activated. Online web checkout will be enabled only after merchant approval and secure backend deployment.",
        };
      }

      const materialId = String((params && params.materialId) || "").trim();
      const firebaseIdToken = String((params && params.firebaseIdToken) || "").trim();
      if (!materialId || !firebaseIdToken) {
        return {
          ok: false,
          code: "MISSING_PARAMETERS",
          message: "Authenticated student session and valid PDF material ID are required.",
        };
      }

      const baseUrl = global.EDUSANGAM_CONFIG.paymentGateway.backendApiBaseUrl
        .trim()
        .replace(/\/+$/, "");

      const response = await fetch(baseUrl + "/payments/phonepe/create-order", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: "Bearer " + firebaseIdToken,
        },
        body: JSON.stringify({
          materialId: materialId,
        }),
      });

      const payload = await response.json().catch(function () {
        return {};
      });

      if (!response.ok) {
        return {
          ok: false,
          code: payload.error || "ORDER_CREATION_FAILED",
          message: payload.message || "Unable to create server-verified payment order.",
        };
      }

      return {
        ok: true,
        merchantOrderId: payload.merchantOrderId,
        transactionId: payload.transactionId,
        checkoutRedirectUrl: payload.checkoutRedirectUrl,
      };
    },

    /**
     * Future Server-Side Payment Status Polling Contract
     * (GET /payments/phonepe/status/:merchantOrderId)
     *
     * Note: Redirect return URLs must ONLY trigger a read-only status query to our
     * backend, which verifies status directly with PhonePe's Order Status API / Webhook
     * and checks Firestore entitlement (paymentStatus === "SUCCESS").
     */
    fetchVerifiedPaymentStatus: async function (merchantOrderId, firebaseIdToken) {
      if (!this.isPaymentGatewayReady()) {
        return {
          ok: false,
          code: "PAYMENT_GATEWAY_NOT_ACTIVATED",
          message: "PhonePe Payment Gateway verification backend is not yet activated.",
        };
      }

      const cleanOrderId = String(merchantOrderId || "").trim();
      if (!cleanOrderId || !firebaseIdToken) {
        return {
          ok: false,
          code: "INVALID_REQUEST",
          message: "Valid merchantOrderId and authentication token are required.",
        };
      }

      const baseUrl = global.EDUSANGAM_CONFIG.paymentGateway.backendApiBaseUrl
        .trim()
        .replace(/\/+$/, "");

      const response = await fetch(
        baseUrl + "/payments/phonepe/status/" + encodeURIComponent(cleanOrderId),
        {
          method: "GET",
          headers: {
            Authorization: "Bearer " + firebaseIdToken,
          },
        }
      );

      const payload = await response.json().catch(function () {
        return {};
      });

      return {
        ok: response.ok,
        status: payload.status || "UNKNOWN",
        unlockedMaterialId: payload.unlockedMaterialId || null,
        message: payload.message || "",
      };
    },
  };

  global.EduSangamPaymentPrep = EduSangamPaymentPrep;
})(window);
