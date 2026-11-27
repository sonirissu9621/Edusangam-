const crypto = require("node:crypto");

/**
 * Verifies a Razorpay webhook HMAC-SHA256 signature against the exact raw request body
 * using constant-time comparison to prevent timing attacks.
 */
function verifyRazorpayWebhookSignature(rawBody, signatureHeader, webhookSecret) {
  if (!rawBody || !signatureHeader || !webhookSecret) {
    return false;
  }
  const rawBuffer = Buffer.isBuffer(rawBody) ? rawBody : Buffer.from(String(rawBody), "utf8");
  const expectedHex = crypto
    .createHmac("sha256", String(webhookSecret))
    .update(rawBuffer)
    .digest("hex");

  const actualBuf = Buffer.from(String(signatureHeader).trim(), "utf8");
  const expectedBuf = Buffer.from(expectedHex, "utf8");
  if (actualBuf.length !== expectedBuf.length) {
    return false;
  }
  return crypto.timingSafeEqual(actualBuf, expectedBuf);
}

/**
 * Strictly validates that a Razorpay webhook payment payload (qr_code.credited,
 * payment.captured, or order.paid) matches the server-side pending order's:
 * - non-empty Razorpay payment ID
 * - exact amount in paise
 * - exact currency (INR)
 * - QR code ID (required for qr_code.credited)
 * - Order ID (required for payment.captured / order.paid)
 * - explicit "captured" payment status (NEVER defaults missing status to captured)
 */
function validateWebhookPaymentPayload({
  eventType = "payment.captured",
  expectedAmountInr,
  expectedCurrency = "INR",
  expectedOrderId = "",
  expectedQrCodeId = "",
  payloadPaymentId = "",
  payloadAmountPaise,
  payloadCurrency,
  payloadOrderId = "",
  payloadQrCodeId = "",
  payloadStatus,
}) {
  const cleanPaymentId = String(payloadPaymentId || "").trim();
  if (!cleanPaymentId) {
    return { valid: false, reason: "MISSING_PAYMENT_ID" };
  }

  const expectedPaise = Math.round(Number(expectedAmountInr) * 100);
  if (!Number.isFinite(expectedPaise) || expectedPaise <= 0) {
    return { valid: false, reason: "INVALID_EXPECTED_AMOUNT" };
  }
  if (Number(payloadAmountPaise) !== expectedPaise) {
    return {
      valid: false,
      reason: `AMOUNT_MISMATCH: expected ${expectedPaise} paise, got ${payloadAmountPaise}`,
    };
  }
  if (String(payloadCurrency || "").toUpperCase() !== String(expectedCurrency).toUpperCase()) {
    return {
      valid: false,
      reason: `CURRENCY_MISMATCH: expected ${expectedCurrency}, got ${payloadCurrency}`,
    };
  }

  const cleanEvent = String(eventType || "").trim();
  const cleanExpectedQr = String(expectedQrCodeId || "").trim();
  const cleanPayloadQr = String(payloadQrCodeId || "").trim();
  const cleanExpectedOrder = String(expectedOrderId || "").trim();
  const cleanPayloadOrder = String(payloadOrderId || "").trim();

  if (cleanEvent === "qr_code.credited") {
    if (!cleanPayloadQr) {
      return { valid: false, reason: "MISSING_QR_CODE_ID" };
    }
    if (cleanExpectedQr && cleanPayloadQr !== cleanExpectedQr) {
      return {
        valid: false,
        reason: `QR_CODE_ID_MISMATCH: expected ${cleanExpectedQr}, got ${cleanPayloadQr}`,
      };
    }
    // If Razorpay also attached an order_id to the UPI QR payment, verify it matches
    if (cleanExpectedOrder && cleanPayloadOrder && cleanPayloadOrder !== cleanExpectedOrder) {
      return {
        valid: false,
        reason: `ORDER_ID_MISMATCH: expected ${cleanExpectedOrder}, got ${cleanPayloadOrder}`,
      };
    }
  } else if (cleanEvent === "payment.captured" || cleanEvent === "order.paid") {
    if (cleanExpectedOrder && cleanPayloadOrder !== cleanExpectedOrder) {
      return {
        valid: false,
        reason: `ORDER_ID_MISMATCH: expected ${cleanExpectedOrder}, got ${cleanPayloadOrder || "<empty>"}`,
      };
    }
  }

  const normalizedStatus = String(payloadStatus || "").trim().toLowerCase();
  if (normalizedStatus !== "captured") {
    return {
      valid: false,
      reason: `PAYMENT_NOT_CAPTURED: status=${normalizedStatus || "<missing>"}`,
    };
  }

  return { valid: true, reason: null };
}

/**
 * Classifies how a qr_code.closed webhook should be handled without racing against
 * qr_code.credited for single-use UPI QR codes (where Razorpay sends close_reason="paid").
 */
function classifyQrCodeClosedOutcome(qrEntity, currentTxnStatus) {
  if (currentTxnStatus === "SUCCESS" || currentTxnStatus === "VERIFIED") {
    return "ALREADY_UNLOCKED";
  }
  const closeReason = String((qrEntity && qrEntity.close_reason) || "").trim().toLowerCase();
  if (closeReason === "paid") {
    return "IGNORED_CLOSED_AS_PAID";
  }
  if (currentTxnStatus !== "PENDING") {
    return "IGNORED_NON_PENDING";
  }
  return "MARK_EXPIRED";
}

/**
 * Builds the canonical Firestore purchase entitlement payload unlocking ONLY the single purchased PDF.
 * Uses ONE canonical entitlement field: paymentStatus = "SUCCESS".
 */
function buildUnlockedPurchaseRecord({
  purchaseId,
  studentUid,
  productId,
  materialId,
  materialTitle,
  subjectName,
  programmeName,
  transactionId,
  gatewayPaymentId,
  amountInr,
  currency = "INR",
  verifiedBy = "razorpay_webhook",
  serverTimestampValue,
}) {
  return {
    purchaseId,
    userId: studentUid,
    studentUid,
    productId: productId || materialId,
    materialId,
    pdfId: materialId,
    materialTitle: String(materialTitle || "").slice(0, 200),
    subjectName: String(subjectName || "").slice(0, 160),
    programmeName: String(programmeName || "").slice(0, 160),
    transactionId,
    gatewayPaymentId: String(gatewayPaymentId || "").slice(0, 160),
    amountInr: Number(amountInr),
    amount: Number(amountInr),
    currency: String(currency || "INR").toUpperCase(),
    paymentStatus: "SUCCESS",
    verifiedBy,
    createdAt: serverTimestampValue,
    verifiedAt: serverTimestampValue,
    purchasedAt: serverTimestampValue,
  };
}

/**
 * Splits arrays into fixed-size batches (e.g., 500 for FCM multicast or 450 for Firestore WriteBatch).
 */
function chunkArray(items, chunkSize) {
  const result = [];
  if (!Array.isArray(items) || chunkSize <= 0) return result;
  for (let i = 0; i < items.length; i += chunkSize) {
    result.push(items.slice(i, i + chunkSize));
  }
  return result;
}

/**
 * Identifies permanently invalid FCM token error codes that should be purged from Firestore.
 */
function isInvalidFcmTokenError(errorCode) {
  return [
    "messaging/invalid-registration-token",
    "messaging/registration-token-not-registered",
    "messaging/mismatched-credential",
  ].includes(String(errorCode || ""));
}

module.exports = {
  verifyRazorpayWebhookSignature,
  validateWebhookPaymentPayload,
  classifyQrCodeClosedOutcome,
  buildUnlockedPurchaseRecord,
  chunkArray,
  isInvalidFcmTokenError,
};
