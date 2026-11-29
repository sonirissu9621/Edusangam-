/**
 * Shared utility helpers for EDUSANGAM Firebase Cloud Functions
 * (FCM multicast batching, invalid token classification, and canonical purchase record schema).
 *
 * Payment order creation, server-side payment verification, and Cashfree webhook processing
 * are handled exclusively by the Cloudflare Worker in /cloudflare-worker.
 */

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
  verifiedBy = "cashfree_webhook",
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
  buildUnlockedPurchaseRecord,
  chunkArray,
  isInvalidFcmTokenError,
};
