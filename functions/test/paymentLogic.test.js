const { test } = require("node:test");
const assert = require("node:assert/strict");
const crypto = require("node:crypto");
const {
  verifyRazorpayWebhookSignature,
  validateWebhookPaymentPayload,
  classifyQrCodeClosedOutcome,
  buildUnlockedPurchaseRecord,
  chunkArray,
  isInvalidFcmTokenError,
} = require("../paymentLogic");

test("1. Razorpay raw-body HMAC-SHA256 webhook signature passes for authentic qr_code.credited payload", () => {
  const secret = "whsec_sandbox_test_secret_12345";
  const rawBody = Buffer.from(
    JSON.stringify({
      event: "qr_code.credited",
      payload: {
        qr_code: {
          entity: {
            id: "qr_sandbox_001",
            notes: { transactionId: "TXN_EDS_001" },
          },
        },
        payment: {
          entity: {
            id: "pay_sandbox_001",
            amount: 4900,
            currency: "INR",
            status: "captured",
          },
        },
      },
    }),
    "utf8"
  );
  const validSig = crypto.createHmac("sha256", secret).update(rawBody).digest("hex");
  assert.equal(verifyRazorpayWebhookSignature(rawBody, validSig, secret), true);
});

test("2. Razorpay webhook rejects tampered body, wrong secret, or forged signature", () => {
  const secret = "whsec_sandbox_test_secret_12345";
  const rawBody = Buffer.from('{"event":"qr_code.credited","amount":4900}', "utf8");
  const validSig = crypto.createHmac("sha256", secret).update(rawBody).digest("hex");

  assert.equal(
    verifyRazorpayWebhookSignature(Buffer.from('{"event":"qr_code.credited","amount":100}'), validSig, secret),
    false
  );
  assert.equal(verifyRazorpayWebhookSignature(rawBody, "forged_signature", secret), false);
  assert.equal(verifyRazorpayWebhookSignature(rawBody, validSig, "wrong_secret"), false);
  assert.equal(verifyRazorpayWebhookSignature(rawBody, "", secret), false);
});

test("3. qr_code.credited validates QR code ID, payment ID, exact amount (paise), currency, and explicit captured status", () => {
  const ok = validateWebhookPaymentPayload({
    eventType: "qr_code.credited",
    expectedAmountInr: 49,
    expectedCurrency: "INR",
    expectedOrderId: "order_123",
    expectedQrCodeId: "qr_abc123",
    payloadPaymentId: "pay_999",
    payloadAmountPaise: 4900,
    payloadCurrency: "INR",
    payloadOrderId: "", // UPI QR payments may not carry order_id
    payloadQrCodeId: "qr_abc123",
    payloadStatus: "captured",
  });
  assert.equal(ok.valid, true);

  // Missing QR code ID rejected
  const missingQr = validateWebhookPaymentPayload({
    eventType: "qr_code.credited",
    expectedAmountInr: 49,
    expectedCurrency: "INR",
    expectedQrCodeId: "qr_abc123",
    payloadPaymentId: "pay_999",
    payloadAmountPaise: 4900,
    payloadCurrency: "INR",
    payloadQrCodeId: "",
    payloadStatus: "captured",
  });
  assert.equal(missingQr.valid, false);
  assert.match(missingQr.reason, /MISSING_QR_CODE_ID/);

  // Wrong QR code ID rejected
  const wrongQr = validateWebhookPaymentPayload({
    eventType: "qr_code.credited",
    expectedAmountInr: 49,
    expectedCurrency: "INR",
    expectedQrCodeId: "qr_abc123",
    payloadPaymentId: "pay_999",
    payloadAmountPaise: 4900,
    payloadCurrency: "INR",
    payloadQrCodeId: "qr_OTHER",
    payloadStatus: "captured",
  });
  assert.equal(wrongQr.valid, false);
  assert.match(wrongQr.reason, /QR_CODE_ID_MISMATCH/);

  // Missing payment ID rejected
  const missingPayId = validateWebhookPaymentPayload({
    eventType: "qr_code.credited",
    expectedAmountInr: 49,
    expectedCurrency: "INR",
    expectedQrCodeId: "qr_abc123",
    payloadPaymentId: "",
    payloadAmountPaise: 4900,
    payloadCurrency: "INR",
    payloadQrCodeId: "qr_abc123",
    payloadStatus: "captured",
  });
  assert.equal(missingPayId.valid, false);
  assert.match(missingPayId.reason, /MISSING_PAYMENT_ID/);

  // Missing status MUST NOT default to captured
  const missingStatus = validateWebhookPaymentPayload({
    eventType: "qr_code.credited",
    expectedAmountInr: 49,
    expectedCurrency: "INR",
    expectedQrCodeId: "qr_abc123",
    payloadPaymentId: "pay_999",
    payloadAmountPaise: 4900,
    payloadCurrency: "INR",
    payloadQrCodeId: "qr_abc123",
    payloadStatus: "",
  });
  assert.equal(missingStatus.valid, false);
  assert.match(missingStatus.reason, /PAYMENT_NOT_CAPTURED/);
});

test("4. payment.captured enforces exact orderId, amount (paise), currency, and captured status", () => {
  const ok = validateWebhookPaymentPayload({
    eventType: "payment.captured",
    expectedAmountInr: 49,
    expectedCurrency: "INR",
    expectedOrderId: "order_123",
    payloadPaymentId: "pay_123",
    payloadAmountPaise: 4900,
    payloadCurrency: "INR",
    payloadOrderId: "order_123",
    payloadStatus: "captured",
  });
  assert.equal(ok.valid, true);

  // Missing orderId on payment.captured rejected when expectedOrderId exists
  const missingOrder = validateWebhookPaymentPayload({
    eventType: "payment.captured",
    expectedAmountInr: 49,
    expectedCurrency: "INR",
    expectedOrderId: "order_123",
    payloadPaymentId: "pay_123",
    payloadAmountPaise: 4900,
    payloadCurrency: "INR",
    payloadOrderId: "",
    payloadStatus: "captured",
  });
  assert.equal(missingOrder.valid, false);
  assert.match(missingOrder.reason, /ORDER_ID_MISMATCH/);

  // Tampered amount (paid ₹1 instead of ₹49)
  const badAmount = validateWebhookPaymentPayload({
    eventType: "payment.captured",
    expectedAmountInr: 49,
    expectedCurrency: "INR",
    expectedOrderId: "order_123",
    payloadPaymentId: "pay_123",
    payloadAmountPaise: 100,
    payloadCurrency: "INR",
    payloadOrderId: "order_123",
    payloadStatus: "captured",
  });
  assert.equal(badAmount.valid, false);
  assert.match(badAmount.reason, /AMOUNT_MISMATCH/);

  // Wrong currency
  const badCurrency = validateWebhookPaymentPayload({
    eventType: "payment.captured",
    expectedAmountInr: 49,
    expectedCurrency: "INR",
    expectedOrderId: "order_123",
    payloadPaymentId: "pay_123",
    payloadAmountPaise: 4900,
    payloadCurrency: "USD",
    payloadOrderId: "order_123",
    payloadStatus: "captured",
  });
  assert.equal(badCurrency.valid, false);
  assert.match(badCurrency.reason, /CURRENCY_MISMATCH/);

  // Authorized / failed status rejected
  const authorizedStatus = validateWebhookPaymentPayload({
    eventType: "payment.captured",
    expectedAmountInr: 49,
    expectedCurrency: "INR",
    expectedOrderId: "order_123",
    payloadPaymentId: "pay_123",
    payloadAmountPaise: 4900,
    payloadCurrency: "INR",
    payloadOrderId: "order_123",
    payloadStatus: "authorized",
  });
  assert.equal(authorizedStatus.valid, false);
  assert.match(authorizedStatus.reason, /PAYMENT_NOT_CAPTURED/);
});

test("5. qr_code.closed handles expired QRs without racing against paid single-use QRs", () => {
  assert.equal(classifyQrCodeClosedOutcome({ close_reason: "on_demand" }, "PENDING"), "MARK_EXPIRED");
  assert.equal(classifyQrCodeClosedOutcome({ close_reason: "expired" }, "PENDING"), "MARK_EXPIRED");
  assert.equal(classifyQrCodeClosedOutcome({ close_reason: "paid" }, "PENDING"), "IGNORED_CLOSED_AS_PAID");
  assert.equal(classifyQrCodeClosedOutcome({ close_reason: "expired" }, "SUCCESS"), "ALREADY_UNLOCKED");
  assert.equal(classifyQrCodeClosedOutcome({ close_reason: "expired" }, "FAILED"), "IGNORED_NON_PENDING");
});

test("6. Unlocked purchase record uses single canonical paymentStatus='SUCCESS' (no dual status field)", () => {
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
    gatewayPaymentId: "pay_Rzp12345",
    amountInr: 49,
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
  assert.equal(record.gatewayPaymentId, "pay_Rzp12345");
  assert.equal(record.createdAt, ts);
  assert.equal(record.verifiedAt, ts);
});

test("7. FCM multicast batching and stale token cleanup classification", () => {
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
