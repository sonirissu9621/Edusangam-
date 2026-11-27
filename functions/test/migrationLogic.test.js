const test = require("node:test");
const assert = require("node:assert/strict");
const { planLegacyPurchaseMigration } = require("../migrationLogic");

const DELETE_SENTINEL = { __op: "DELETE_FIELD" };
const FALLBACK_TS = { seconds: 1700000000, nanoseconds: 0 };

test("1. Migrates legacy status=VERIFIED purchase to canonical paymentStatus=SUCCESS and deletes legacy status", () => {
  const existingTs = { seconds: 1699999999, nanoseconds: 0 };
  const result = planLegacyPurchaseMigration(
    "student_123",
    "mat_ba_hist_1",
    {
      userId: "student_123",
      materialId: "mat_ba_hist_1",
      materialTitle: "BA Ancient History Unit 1",
      transactionId: "TXN_OLD_001",
      amountInr: 49,
      status: "VERIFIED",
      verifiedBy: "admin_uid_1",
      purchasedAt: existingTs,
    },
    DELETE_SENTINEL,
    FALLBACK_TS
  );

  assert.equal(result.action, "MIGRATE_VERIFIED_TO_SUCCESS");
  assert.equal(result.patch.paymentStatus, "SUCCESS");
  assert.deepEqual(result.patch.status, DELETE_SENTINEL);
  assert.equal(result.patch.purchaseId, "PUR_TXN_OLD_001");
  assert.equal(result.patch.studentUid, "student_123");
  assert.equal(result.patch.pdfId, "mat_ba_hist_1");
  assert.equal(result.patch.productId, "mat_ba_hist_1");
  assert.equal(result.patch.amount, 49);
  assert.equal(result.patch.currency, "INR");
  assert.deepEqual(result.patch.createdAt, existingTs);
  assert.deepEqual(result.patch.verifiedAt, existingTs);
});

test("2. Skips already-canonical purchase documents without writes", () => {
  const result = planLegacyPurchaseMigration(
    "student_123",
    "mat_ba_hist_2",
    {
      purchaseId: "PUR_TXN_NEW_002",
      userId: "student_123",
      studentUid: "student_123",
      materialId: "mat_ba_hist_2",
      pdfId: "mat_ba_hist_2",
      productId: "mat_ba_hist_2",
      materialTitle: "BA Hindi Notes",
      transactionId: "TXN_NEW_002",
      amountInr: 99,
      amount: 99,
      currency: "INR",
      paymentStatus: "SUCCESS",
      verifiedBy: "razorpay_qr_code.credited",
      purchasedAt: FALLBACK_TS,
    },
    DELETE_SENTINEL,
    FALLBACK_TS
  );

  assert.equal(result.action, "SKIP_ALREADY_CANONICAL");
  assert.equal(result.patch, null);
});

test("3. Cleans up leftover legacy status key when paymentStatus is already SUCCESS", () => {
  const result = planLegacyPurchaseMigration(
    "student_123",
    "mat_dual",
    {
      userId: "student_123",
      materialId: "mat_dual",
      paymentStatus: "SUCCESS",
      status: "VERIFIED",
    },
    DELETE_SENTINEL,
    FALLBACK_TS
  );

  assert.equal(result.action, "CLEANUP_LEGACY_STATUS_FIELD");
  assert.deepEqual(result.patch, { status: DELETE_SENTINEL });
});

test("4. Never unlocks revoked purchases (legacy status=REVOKED or paymentStatus=REVOKED)", () => {
  const legacyRevoked = planLegacyPurchaseMigration(
    "student_123",
    "mat_revoked_1",
    {
      userId: "student_123",
      materialId: "mat_revoked_1",
      status: "REVOKED",
    },
    DELETE_SENTINEL,
    FALLBACK_TS
  );
  assert.equal(legacyRevoked.action, "MIGRATE_REVOKED");
  assert.equal(legacyRevoked.patch.paymentStatus, "REVOKED");
  assert.deepEqual(legacyRevoked.patch.status, DELETE_SENTINEL);

  const canonicalRevoked = planLegacyPurchaseMigration(
    "student_123",
    "mat_revoked_2",
    {
      userId: "student_123",
      materialId: "mat_revoked_2",
      paymentStatus: "REVOKED",
    },
    DELETE_SENTINEL,
    FALLBACK_TS
  );
  assert.equal(canonicalRevoked.action, "SKIP_ALREADY_REVOKED");
  assert.equal(canonicalRevoked.patch, null);
});

test("5. Rejects unverified or pending legacy records so unauthorized access is never granted", () => {
  const pendingDoc = planLegacyPurchaseMigration(
    "student_123",
    "mat_pending",
    {
      userId: "student_123",
      materialId: "mat_pending",
      status: "PENDING",
    },
    DELETE_SENTINEL,
    FALLBACK_TS
  );
  assert.equal(pendingDoc.action, "SKIP_UNVERIFIED");
  assert.equal(pendingDoc.patch, null);
});
