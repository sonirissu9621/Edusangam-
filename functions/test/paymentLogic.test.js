const { test } = require("node:test");
const assert = require("node:assert/strict");
const {
  buildUnlockedPurchaseRecord,
  chunkArray,
  isInvalidFcmTokenError,
} = require("../paymentLogic");

test("1. Unlocked purchase record uses single canonical paymentStatus='SUCCESS' (no dual status field)", () => {
  const ts = "SERVER_TS";
  const record = buildUnlockedPurchaseRecord({
    purchaseId: "PUR_TXN_1",
    studentUid: "student_uid_99",
    productId: "PROD_EDS_HISTORY_1",
    materialId: "mat_history_01",
    materialTitle: "BA Ancient History Unit 1",
    subjectName: "Ancient History",
    programmeName: "Bachelor of Arts (BA)",
    transactionId: "TXN_EDS_1",
    gatewayPaymentId: "cf_pay_12345",
    amountInr: 49,
    verifiedBy: "cashfree_webhook",
    serverTimestampValue: ts,
  });

  assert.equal(record.purchaseId, "PUR_TXN_1");
  assert.equal(record.studentUid, "student_uid_99");
  assert.equal(record.userId, "student_uid_99");
  assert.equal(record.productId, "PROD_EDS_HISTORY_1");
  assert.equal(record.pdfId, "mat_history_01");
  assert.equal(record.materialId, "mat_history_01");
  assert.equal(record.amount, 49);
  assert.equal(record.currency, "INR");
  assert.equal(record.paymentStatus, "SUCCESS");
  assert.equal("status" in record, false);
  assert.equal(record.gatewayPaymentId, "cf_pay_12345");
  assert.equal(record.verifiedBy, "cashfree_webhook");
  assert.equal(record.createdAt, ts);
  assert.equal(record.verifiedAt, ts);
});

test("2. FCM multicast batching and stale token cleanup classification", () => {
  const tokens = Array.from({ length: 1205 }, (_, i) => `tok_${i}`);
  const chunks = chunkArray(tokens, 500);
  assert.equal(chunks.length, 3);
  assert.equal(chunks[0].length, 500);
  assert.equal(chunks[1].length, 500);
  assert.equal(chunks[2].length, 205);

  assert.equal(isInvalidFcmTokenError("messaging/registration-token-not-registered"), true);
  assert.equal(isInvalidFcmTokenError("messaging/invalid-registration-token"), true);
  assert.equal(isInvalidFcmTokenError("messaging/mismatched-credential"), true);
  assert.equal(isInvalidFcmTokenError("messaging/internal-error"), false);
});
