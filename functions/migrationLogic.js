/**
 * Pure, deterministic classification and migration patch builder for legacy
 * Firestore purchase documents under users/{uid}/purchases/{materialId}.
 *
 * Ensures existing legitimate customers whose older purchase documents only had
 * `status: "VERIFIED"` seamlessly receive canonical `paymentStatus: "SUCCESS"`
 * without losing any fields, timestamps, or revocations, and without ever
 * unlocking unverified or revoked records.
 */

function planLegacyPurchaseMigration(userId, materialId, data, deleteFieldSentinel, fallbackTimestamp) {
  if (!data || typeof data !== "object") {
    return { action: "SKIP_INVALID", reason: "EMPTY_OR_NON_OBJECT", patch: null };
  }

  const paymentStatus = typeof data.paymentStatus === "string" ? data.paymentStatus.trim().toUpperCase() : "";
  const legacyStatus = typeof data.status === "string" ? data.status.trim().toUpperCase() : "";
  const hasLegacyStatusField = Object.prototype.hasOwnProperty.call(data, "status");

  // Never unlock revoked records under any circumstance
  if (paymentStatus === "REVOKED" || legacyStatus === "REVOKED") {
    if (paymentStatus === "REVOKED" && !hasLegacyStatusField) {
      return { action: "SKIP_ALREADY_REVOKED", reason: "CANONICAL_REVOKED", patch: null };
    }
    const patch = { paymentStatus: "REVOKED" };
    if (hasLegacyStatusField) {
      patch.status = deleteFieldSentinel;
    }
    return { action: "MIGRATE_REVOKED", reason: "NORMALIZE_REVOKED_RECORD", patch };
  }

  // Already canonical SUCCESS
  if (paymentStatus === "SUCCESS") {
    if (!hasLegacyStatusField) {
      return { action: "SKIP_ALREADY_CANONICAL", reason: "ALREADY_CANONICAL_SUCCESS", patch: null };
    }
    // Remove deprecated `status` key so future admin updates satisfy firestore.rules `hasOnly(...)`
    return {
      action: "CLEANUP_LEGACY_STATUS_FIELD",
      reason: "REMOVE_DEPRECATED_STATUS_KEY",
      patch: { status: deleteFieldSentinel },
    };
  }

  // Legacy legitimate purchase: status == VERIFIED or SUCCESS (without canonical paymentStatus)
  if (legacyStatus === "VERIFIED" || legacyStatus === "SUCCESS") {
    const resolvedUserId = String(data.userId || data.studentUid || userId || "").trim();
    const resolvedMaterialId = String(data.materialId || data.pdfId || materialId || "").trim();
    const resolvedTxnId = String(data.transactionId || `LEGACY_${resolvedMaterialId}`).trim();
    const resolvedAmountInr = Number(data.amountInr || data.amount || 0);
    const resolvedPurchasedAt = data.purchasedAt || data.createdAt || fallbackTimestamp;

    const patch = {
      paymentStatus: "SUCCESS",
      status: deleteFieldSentinel,
    };

    if (!data.purchaseId) patch.purchaseId = `PUR_${resolvedTxnId}`;
    if (!data.userId && resolvedUserId) patch.userId = resolvedUserId;
    if (!data.studentUid && resolvedUserId) patch.studentUid = resolvedUserId;
    if (!data.materialId && resolvedMaterialId) patch.materialId = resolvedMaterialId;
    if (!data.pdfId && resolvedMaterialId) patch.pdfId = resolvedMaterialId;
    if (!data.productId && resolvedMaterialId) patch.productId = resolvedMaterialId;
    if (!data.amount && resolvedAmountInr > 0) patch.amount = resolvedAmountInr;
    if (!data.currency) patch.currency = "INR";
    if (!data.verifiedBy) patch.verifiedBy = "legacy_verified_migration";
    if (!data.createdAt && resolvedPurchasedAt) patch.createdAt = resolvedPurchasedAt;
    if (!data.verifiedAt && resolvedPurchasedAt) patch.verifiedAt = resolvedPurchasedAt;
    if (!data.purchasedAt && resolvedPurchasedAt) patch.purchasedAt = resolvedPurchasedAt;

    return {
      action: "MIGRATE_VERIFIED_TO_SUCCESS",
      reason: `LEGACY_STATUS_${legacyStatus}`,
      patch,
    };
  }

  // Unknown / pending / unverified status — NEVER grant access
  return {
    action: "SKIP_UNVERIFIED",
    reason: `UNRECOGNIZED_STATUS(paymentStatus=${paymentStatus || "<empty>"},status=${legacyStatus || "<empty>"})`,
    patch: null,
  };
}

module.exports = {
  planLegacyPurchaseMigration,
};
