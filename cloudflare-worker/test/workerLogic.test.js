import test from "node:test";
import assert from "node:assert/strict";
import {
  assertCashfreeCredentialsMatchEnv,
  buildUnlockedPurchaseRecord,
  computeCashfreeWebhookSignature,
  createCashfreeOrder,
  getCashfreeBaseUrl,
  parseCashfreeEnv,
  validateCashfreeVerifiedPayment,
  validateCustomerPhone,
  validateWorkerRuntimeConfig,
  verifyCashfreeWebhookSignature,
} from "../src/cashfree.js";
import {
  assertValidDocumentPath,
  assertValidFieldPaths,
  firestoreTimestamp,
  fromFirestoreDocument,
  toFirestoreFields,
  validateFirestoreConfig,
} from "../src/firestoreRest.js";
import { verifyFirebaseIdToken } from "../src/firebaseAuth.js";
import { createWorkerHandler } from "../src/index.js";

// ---------------------------------------------------------------------------
// Helpers: Real Web Crypto RS256 Firebase JWT signer + Transactional Mock Firestore
// ---------------------------------------------------------------------------

function toBase64Url(bytes) {
  let bin = "";
  for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
  return btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

async function createRsaTestKeys() {
  const keyPair = await crypto.subtle.generateKey(
    {
      name: "RSASSA-PKCS1-v1_5",
      modulusLength: 2048,
      publicExponent: new Uint8Array([1, 0, 1]),
      hash: "SHA-256",
    },
    true,
    ["sign", "verify"]
  );
  return keyPair;
}

async function signTestJwt(privateKey, header, payload) {
  const enc = new TextEncoder();
  const h = toBase64Url(enc.encode(JSON.stringify(header)));
  const p = toBase64Url(enc.encode(JSON.stringify(payload)));
  const sigBuf = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    privateKey,
    enc.encode(`${h}.${p}`)
  );
  return `${h}.${p}.${toBase64Url(new Uint8Array(sigBuf))}`;
}

function createInMemoryFirestore(initialDocs = {}) {
  const docs = new Map();
  let failNextCommit = false;

  for (const [path, data] of Object.entries(initialDocs)) {
    docs.set(path, structuredClone(data));
  }

  function unwrapValue(val) {
    if (val && typeof val === "object" && val.__firestoreTimestampIso) {
      return val.__firestoreTimestampIso;
    }
    if (Array.isArray(val)) return val.map(unwrapValue);
    if (val && typeof val === "object") {
      const out = {};
      for (const [k, v] of Object.entries(val)) out[k] = unwrapValue(v);
      return out;
    }
    return val;
  }

  const client = {
    docs,
    setFailNextCommit(flag) {
      failNextCommit = flag;
    },
    async getDocument(path) {
      if (!docs.has(path)) return { exists: false, data: null, updateTime: null };
      return { exists: true, data: structuredClone(docs.get(path)), updateTime: "2026-01-01T00:00:00Z" };
    },
    async listDocuments(collectionPath) {
      const prefix = `${String(collectionPath || "").replace(/^\/+|\/+$/g, "")}/`;
      const documents = [];
      for (const [docPath, data] of docs.entries()) {
        if (!docPath.startsWith(prefix)) continue;
        const remainder = docPath.slice(prefix.length);
        if (!remainder || remainder.includes("/")) continue;
        documents.push({ id: remainder, name: docPath, data: structuredClone(data) });
      }
      return { documents, nextPageToken: null };
    },
    async createDocumentIfAbsent(path, data) {
      if (docs.has(path)) return { created: false, alreadyExists: true };
      docs.set(path, unwrapValue(structuredClone(data)));
      return { created: true, alreadyExists: false };
    },
    async setDocument(path, data) {
      docs.set(path, unwrapValue(structuredClone(data)));
      return {};
    },
    async updateDocument(path, patchData) {
      if (!docs.has(path)) {
        const err = new Error("Document not found");
        err.statusCode = 404;
        throw err;
      }
      const next = { ...docs.get(path), ...unwrapValue(structuredClone(patchData)) };
      docs.set(path, next);
      return {};
    },
    buildSetWrite(path, data, { requireAbsent = false } = {}) {
      return { kind: "set", path, data: unwrapValue(structuredClone(data)), requireAbsent };
    },
    buildUpdateWrite(path, patchData) {
      return { kind: "update", path, patchData: unwrapValue(structuredClone(patchData)) };
    },
    async commitWrites(writes) {
      if (failNextCommit) {
        failNextCommit = false;
        const err = new Error("Simulated transient Firestore commit failure");
        err.statusCode = 503;
        err.code = "FIRESTORE_COMMIT_FAILED";
        throw err;
      }
      // Atomic check phase (enforces exists=false / exists=true before mutating!)
      for (const w of writes) {
        if (w.kind === "set" && w.requireAbsent && docs.has(w.path)) {
          const err = new Error(`Precondition failed: ${w.path} already exists`);
          err.statusCode = 409;
          err.code = "FIRESTORE_PRECONDITION_FAILED";
          err.isPreconditionFailure = true;
          throw err;
        }
        if (w.kind === "update" && !docs.has(w.path)) {
          const err = new Error(`Precondition failed: ${w.path} missing`);
          err.statusCode = 409;
          err.code = "FIRESTORE_PRECONDITION_FAILED";
          err.isPreconditionFailure = true;
          throw err;
        }
      }
      // Atomic apply phase
      for (const w of writes) {
        if (w.kind === "set") {
          docs.set(w.path, structuredClone(w.data));
        } else if (w.kind === "update") {
          docs.set(w.path, { ...docs.get(w.path), ...structuredClone(w.patchData) });
        }
      }
      return { writeResults: writes.map(() => ({})) };
    },
  };

  return client;
}

const BASE_SANDBOX_ENV = {
  CASHFREE_ENV: "SANDBOX",
  CASHFREE_API_VERSION: "2023-08-01",
  CASHFREE_APP_ID: "TEST10000001",
  CASHFREE_SECRET_KEY: "cfsk_ma_test_mock_secret_123456",
  FIREBASE_PROJECT_ID: "gen-lang-client-0346979795",
  FIREBASE_DATABASE_ID: "ai-studio-android-edusanga-5cc4b3a1-abb3-463a-b66b-24f276e4d982",
  FIREBASE_CLIENT_EMAIL: "firebase-adminsdk-test@gen-lang-client-0346979795.iam.gserviceaccount.com",
  FIREBASE_PRIVATE_KEY: "-----BEGIN PRIVATE KEY-----\nMOCK\n-----END PRIVATE KEY-----\n",
  ALLOWED_ORIGINS: "https://sonirissu9621.github.io",
  WEBHOOK_MAX_SKEW_SECONDS: "3600",
};

// ---------------------------------------------------------------------------
// 1. Webhook Signature & Replay Window Tests
// ---------------------------------------------------------------------------

test("1. Cashfree raw-body Base64 HMAC-SHA256 webhook signature verifies authentic payload & rejects tamper/replay/future", async () => {
  const secret = "cfsk_ma_test_secret_key_123456";
  const nowMs = 1730000000000;
  const timestampHeader = String(nowMs);
  const rawBody = JSON.stringify({
    type: "PAYMENT_SUCCESS_WEBHOOK",
    event_time: "2025-10-27T10:00:00+05:30",
    data: {
      order: { order_id: "TXN_EDS_1001", order_amount: 49, order_currency: "INR" },
      payment: {
        cf_payment_id: "987654321",
        payment_status: "SUCCESS",
        payment_amount: 49,
        payment_currency: "INR",
      },
    },
  });

  const validSig = await computeCashfreeWebhookSignature(rawBody, timestampHeader, secret);
  const ok = await verifyCashfreeWebhookSignature({
    rawBody,
    timestampHeader,
    signatureHeader: validSig,
    secretKey: secret,
    nowMs: nowMs + 2000,
  });
  assert.equal(ok.valid, true);

  // Legitimate delayed retry (30 minutes later, within 60-min window) succeeds
  const delayedRetry = await verifyCashfreeWebhookSignature({
    rawBody,
    timestampHeader,
    signatureHeader: validSig,
    secretKey: secret,
    nowMs: nowMs + 30 * 60 * 1000,
  });
  assert.equal(delayedRetry.valid, true);

  // Tampered body rejected
  const tampered = await verifyCashfreeWebhookSignature({
    rawBody: rawBody.replace("49", "1"),
    timestampHeader,
    signatureHeader: validSig,
    secretKey: secret,
    nowMs,
  });
  assert.equal(tampered.valid, false);
  assert.equal(tampered.reason, "SIGNATURE_MISMATCH");

  // Stale replay (> 60 minutes) rejected
  const staleTs = String(nowMs - 90 * 60 * 1000);
  const stale = await verifyCashfreeWebhookSignature({
    rawBody,
    timestampHeader: staleTs,
    signatureHeader: await computeCashfreeWebhookSignature(rawBody, staleTs, secret),
    secretKey: secret,
    nowMs,
  });
  assert.equal(stale.valid, false);
  assert.equal(stale.reason, "WEBHOOK_TIMESTAMP_OUT_OF_WINDOW");

  // Future timestamp (> 5 minutes ahead) rejected
  const futureTs = String(nowMs + 10 * 60 * 1000);
  const future = await verifyCashfreeWebhookSignature({
    rawBody,
    timestampHeader: futureTs,
    signatureHeader: await computeCashfreeWebhookSignature(rawBody, futureTs, secret),
    secretKey: secret,
    nowMs,
  });
  assert.equal(future.valid, false);
  assert.equal(future.reason, "WEBHOOK_TIMESTAMP_IN_FUTURE");
});

// ---------------------------------------------------------------------------
// 2. Strict Payment Validator & Canonical Purchase Builder
// ---------------------------------------------------------------------------

test("2. Strict payment validator requires PAID order_status, exact integer INR amount, INR currency, and canonical purchase fields", () => {
  const ok = validateCashfreeVerifiedPayment({
    expectedOrderId: "TXN_EDS_1001",
    expectedAmountInr: 49,
    expectedCurrency: "INR",
    orderStatus: "PAID",
    payloadOrderId: "TXN_EDS_1001",
    cfPaymentId: "cf_pay_991122",
    paymentStatus: "SUCCESS",
    paymentAmount: 49.0,
    paymentCurrency: "INR",
  });
  assert.equal(ok.valid, true);

  // Missing order_status MUST fail by default (requirePaidOrderStatus = true)
  const missingOrderStatus = validateCashfreeVerifiedPayment({
    expectedOrderId: "TXN_EDS_1001",
    expectedAmountInr: 49,
    expectedCurrency: "INR",
    orderStatus: "",
    payloadOrderId: "TXN_EDS_1001",
    cfPaymentId: "cf_pay_991122",
    paymentStatus: "SUCCESS",
    paymentAmount: 49,
    paymentCurrency: "INR",
  });
  assert.equal(missingOrderStatus.valid, false);
  assert.match(missingOrderStatus.reason, /ORDER_NOT_PAID/);

  // Non-integer expected amount rejected
  const fractional = validateCashfreeVerifiedPayment({
    expectedOrderId: "TXN_EDS_1001",
    expectedAmountInr: 49.5,
    expectedCurrency: "INR",
    orderStatus: "PAID",
    payloadOrderId: "TXN_EDS_1001",
    cfPaymentId: "cf_pay_991122",
    paymentStatus: "SUCCESS",
    paymentAmount: 49.5,
    paymentCurrency: "INR",
  });
  assert.equal(fractional.valid, false);
  assert.match(fractional.reason, /INVALID_EXPECTED_AMOUNT/);

  const ts = firestoreTimestamp("2026-01-01T10:00:00.000Z");
  const record = buildUnlockedPurchaseRecord({
    purchaseId: "PUR_TXN_EDS_1001",
    studentUid: "student_uid_42",
    productId: "PROD_HIST_01",
    materialId: "mat_hist_01",
    materialTitle: "BA Ancient History Notes",
    subjectName: "Ancient History",
    programmeName: "Bachelor of Arts (BA)",
    transactionId: "TXN_EDS_1001",
    gatewayPaymentId: "cf_pay_991122",
    amountInr: 49,
    verifiedBy: "cashfree_webhook",
    timestampValue: ts,
  });
  assert.equal(record.paymentStatus, "SUCCESS");
  assert.equal("status" in record, false);
  assert.equal(record.userId, "student_uid_42");
  assert.equal(record.materialId, "mat_hist_01");
  assert.equal(record.amountInr, 49);
});

// ---------------------------------------------------------------------------
// 3. Sandbox/Production Credential Isolation, Strict Firestore DB Config & Phone Validation
// ---------------------------------------------------------------------------

test("3. Environment/credential mismatch guard, missing FIREBASE_DATABASE_ID fail-fast, path validation & strict phone validation", () => {
  assert.equal(parseCashfreeEnv("SANDBOX"), "SANDBOX");
  assert.equal(parseCashfreeEnv("production"), "PRODUCTION");
  assert.throws(() => parseCashfreeEnv("STAGING"), /INVALID_CASHFREE_ENV|Must be strictly/);
  assert.equal(getCashfreeBaseUrl("SANDBOX"), "https://sandbox.cashfree.com/pg");
  assert.equal(getCashfreeBaseUrl("PRODUCTION"), "https://api.cashfree.com/pg");

  // Sandbox credentials rejected when CASHFREE_ENV=PRODUCTION
  assert.throws(
    () =>
      assertCashfreeCredentialsMatchEnv({
        CASHFREE_ENV: "PRODUCTION",
        CASHFREE_APP_ID: "TEST12345",
        CASHFREE_SECRET_KEY: "cfsk_ma_test_abc",
      }),
    /Sandbox Cashfree credentials detected/
  );

  // Production credentials rejected when CASHFREE_ENV=SANDBOX
  assert.throws(
    () =>
      assertCashfreeCredentialsMatchEnv({
        CASHFREE_ENV: "SANDBOX",
        CASHFREE_APP_ID: "12345678",
        CASHFREE_SECRET_KEY: "cfsk_ma_prod_live_xyz",
      }),
    /Production Cashfree credentials detected/
  );

  // Missing FIREBASE_DATABASE_ID fails fast (no silent "(default)" fallback!)
  assert.throws(
    () => validateFirestoreConfig({ FIREBASE_PROJECT_ID: "gen-lang-client-0346979795" }),
    /FIREBASE_DATABASE_ID is missing/
  );

  // Path & field validation
  assert.equal(assertValidDocumentPath("users/uid_1/purchases/mat_1"), "users/uid_1/purchases/mat_1");
  assert.throws(() => assertValidDocumentPath("users/../admins/evil"));
  assert.throws(() => assertValidDocumentPath("users"));
  assert.throws(() => assertValidFieldPaths({ "bad.path": 1 }));
  assert.deepEqual(assertValidFieldPaths({ status: "SUCCESS" }), ["status"]);

  // Phone validation: valid Indian numbers accepted; empty/invalid/fake "9999999999" rejected!
  assert.equal(validateCustomerPhone("+91 98765-43210"), "9876543210");
  assert.equal(validateCustomerPhone("09876543210"), "9876543210");
  assert.equal(validateCustomerPhone(""), null);
  assert.equal(validateCustomerPhone("12345"), null);
  assert.equal(validateCustomerPhone("9999999999"), null);

  // Firestore encoding round-trip
  const encoded = toFirestoreFields({
    title: "BA History",
    priceInr: 99,
    published: true,
    createdAt: firestoreTimestamp("2026-01-01T10:00:00.000Z"),
  });
  const decoded = fromFirestoreDocument({ fields: encoded });
  assert.equal(decoded.title, "BA History");
  assert.equal(decoded.priceInr, 99);
  assert.equal(decoded.createdAt, "2026-01-01T10:00:00.000Z");

  const healthCfg = validateWorkerRuntimeConfig({
    ...BASE_SANDBOX_ENV,
    FIREBASE_DATABASE_ID: "",
  });
  assert.equal(healthCfg.valid, false);
  assert.ok(healthCfg.issues.includes("MISSING_FIREBASE_DATABASE_ID"));
});

// ---------------------------------------------------------------------------
// 4. Real RS256 Firebase ID Token Validation & Rejection Tests
// ---------------------------------------------------------------------------

test("4. Firebase RS256 ID token validation accepts valid tokens and rejects expired, nbf, wrong aud/iss, tampered, and malformed tokens", async () => {
  const { publicKey, privateKey } = await createRsaTestKeys();
  const projectId = BASE_SANDBOX_ENV.FIREBASE_PROJECT_ID;
  const nowSec = 1760000000;
  const getPublicKey = async (kid) => (kid === "kid-1" ? publicKey : null);

  const validToken = await signTestJwt(
    privateKey,
    { alg: "RS256", typ: "JWT", kid: "kid-1" },
    {
      aud: projectId,
      iss: `https://securetoken.google.com/${projectId}`,
      sub: "student_uid_01",
      user_id: "student_uid_01",
      email: "student@example.com",
      email_verified: true,
      iat: nowSec - 60,
      auth_time: nowSec - 60,
      nbf: nowSec - 60,
      exp: nowSec + 3600,
    }
  );

  const verified = await verifyFirebaseIdToken(validToken, projectId, nowSec, { getPublicKey });
  assert.equal(verified.uid, "student_uid_01");
  assert.equal(verified.email, "student@example.com");

  // Expired token rejected
  const expiredToken = await signTestJwt(
    privateKey,
    { alg: "RS256", typ: "JWT", kid: "kid-1" },
    {
      aud: projectId,
      iss: `https://securetoken.google.com/${projectId}`,
      sub: "student_uid_01",
      iat: nowSec - 7200,
      exp: nowSec - 10,
    }
  );
  await assert.rejects(
    () => verifyFirebaseIdToken(expiredToken, projectId, nowSec, { getPublicKey }),
    /expired/i
  );

  // Future nbf rejected
  const futureNbf = await signTestJwt(
    privateKey,
    { alg: "RS256", typ: "JWT", kid: "kid-1" },
    {
      aud: projectId,
      iss: `https://securetoken.google.com/${projectId}`,
      sub: "student_uid_01",
      iat: nowSec - 10,
      nbf: nowSec + 600,
      exp: nowSec + 3600,
    }
  );
  await assert.rejects(
    () => verifyFirebaseIdToken(futureNbf, projectId, nowSec, { getPublicKey }),
    /nbf/i
  );

  // Wrong audience rejected
  const wrongAud = await signTestJwt(
    privateKey,
    { alg: "RS256", typ: "JWT", kid: "kid-1" },
    {
      aud: "other-project",
      iss: `https://securetoken.google.com/${projectId}`,
      sub: "student_uid_01",
      iat: nowSec - 10,
      exp: nowSec + 3600,
    }
  );
  await assert.rejects(
    () => verifyFirebaseIdToken(wrongAud, projectId, nowSec, { getPublicKey }),
    /audience mismatch/i
  );

  // Tampered payload rejected
  const parts = validToken.split(".");
  const tamperedToken = `${parts[0]}.${toBase64Url(
    new TextEncoder().encode(
      JSON.stringify({
        aud: projectId,
        iss: `https://securetoken.google.com/${projectId}`,
        sub: "attacker_uid",
        iat: nowSec - 60,
        exp: nowSec + 3600,
      })
    )
  )}.${parts[2]}`;
  await assert.rejects(
    () => verifyFirebaseIdToken(tamperedToken, projectId, nowSec, { getPublicKey }),
    /Invalid Firebase Auth token signature/i
  );

  // Malformed token rejected
  await assert.rejects(
    () => verifyFirebaseIdToken("not-a-jwt", projectId, nowSec, { getPublicKey }),
    /Malformed/i
  );
});

// ---------------------------------------------------------------------------
// 5. Invalid Token, Suspended/Revoked User, Invalid Material, Invalid Amount, Invalid Phone
// ---------------------------------------------------------------------------

test("5. /create-order rejects invalid token, suspended/revoked user, unpublished/free/fractional-price material, and invalid phone", async () => {
  const { publicKey, privateKey } = await createRsaTestKeys();
  const nowSec = 1760000000;
  const nowMs = nowSec * 1000;

  const fs = createInMemoryFirestore({
    "users/uid_active": {
      fullName: "Aarav Sharma",
      email: "aarav@example.com",
      phone: "9876543210",
      accountStatus: "active",
    },
    "users/uid_suspended": {
      fullName: "Blocked User",
      email: "blocked@example.com",
      phone: "9876543210",
      accountStatus: "suspended",
    },
    "users/uid_revoked": {
      fullName: "Revoked User",
      email: "revoked@example.com",
      phone: "9876543210",
      accountStatus: "active",
      tokensValidAfterSeconds: nowSec + 100,
    },
    "users/uid_nophone": {
      fullName: "No Phone Student",
      email: "nophone@example.com",
      phone: "",
      accountStatus: "active",
    },
    "study_materials/mat_unpublished": {
      title: "Draft Notes",
      priceInr: 49,
      isFree: false,
      published: false,
    },
    "study_materials/mat_free": {
      title: "Free PYQ",
      priceInr: 0,
      isFree: true,
      published: true,
    },
    "study_materials/mat_fractional": {
      title: "Corrupted Price Notes",
      priceInr: 49.75,
      isFree: false,
      published: true,
    },
    "study_materials/mat_paid": {
      title: "BA History Unit 1",
      priceInr: 49,
      isFree: false,
      published: true,
    },
  });

  const makeToken = (uid) =>
    signTestJwt(
      privateKey,
      { alg: "RS256", typ: "JWT", kid: "k1" },
      {
        aud: BASE_SANDBOX_ENV.FIREBASE_PROJECT_ID,
        iss: `https://securetoken.google.com/${BASE_SANDBOX_ENV.FIREBASE_PROJECT_ID}`,
        sub: uid,
        iat: nowSec - 60,
        auth_time: nowSec - 60,
        exp: nowSec + 3600,
      }
    );

  const worker = createWorkerHandler({
    nowMsImpl: () => nowMs,
    verifyIdTokenImpl: (tok, proj) =>
      verifyFirebaseIdToken(tok, proj, nowSec, { getPublicKey: async () => publicKey }),
    createFirestoreClientImpl: () => fs,
    createCashfreeOrderImpl: async () => {
      throw new Error("Should not reach Cashfree on rejected inputs");
    },
  });

  const callCreate = (token, body) =>
    worker.fetch(
      new Request("https://edusangam-payment.example.workers.dev/api/payments/create-order", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          ...(token ? { Authorization: `Bearer ${token}` } : {}),
        },
        body: JSON.stringify(body),
      }),
      BASE_SANDBOX_ENV
    );

  // Invalid / missing token -> 401
  assert.equal((await callCreate("", { materialId: "mat_paid" })).status, 401);
  assert.equal((await callCreate("forged.token.value", { materialId: "mat_paid" })).status, 401);

  // Suspended user -> 403
  assert.equal((await callCreate(await makeToken("uid_suspended"), { materialId: "mat_paid" })).status, 403);

  // Revoked token -> 401
  assert.equal((await callCreate(await makeToken("uid_revoked"), { materialId: "mat_paid" })).status, 401);

  // Unpublished material -> 404
  const activeToken = await makeToken("uid_active");
  assert.equal((await callCreate(activeToken, { materialId: "mat_unpublished" })).status, 404);

  // Free material -> 400
  assert.equal((await callCreate(activeToken, { materialId: "mat_free" })).status, 400);

  // Fractional / corrupted price rejected without rounding -> 400
  const fracResp = await callCreate(activeToken, { materialId: "mat_fractional" });
  assert.equal(fracResp.status, 400);
  assert.equal((await fracResp.json()).error, "INVALID_MATERIAL_PRICE");

  // Missing/invalid phone rejected without fake "9999999999" -> 400
  const noPhoneResp = await callCreate(await makeToken("uid_nophone"), { materialId: "mat_paid" });
  assert.equal(noPhoneResp.status, 400);
  assert.equal((await noPhoneResp.json()).error, "INVALID_CUSTOMER_PHONE");
});

// ---------------------------------------------------------------------------
// 6. Create Order Response Validation, Safe Failure Cleanup & Duplicate Prevention
// ---------------------------------------------------------------------------

test("6. Create order validates returned Cashfree order_id, cleans up on Cashfree failure, persists cfEnvironment, and prevents duplicate purchase orders", async () => {
  const { publicKey, privateKey } = await createRsaTestKeys();
  const nowSec = 1760000000;
  const nowMs = nowSec * 1000;

  // Test Cashfree createCashfreeOrder rejects mismatched order_id from upstream
  await assert.rejects(
    () =>
      createCashfreeOrder(
        BASE_SANDBOX_ENV,
        {
          orderId: "TXN_EDS_EXPECTED",
          amountInr: 49,
          customer: {
            customer_id: "uid_1",
            customer_name: "Aarav Sharma",
            customer_email: "aarav@example.com",
            customer_phone: "9876543210",
          },
        },
        {
          fetchImpl: async () =>
            new Response(
              JSON.stringify({
                cf_order_id: "cf_999",
                order_id: "TXN_EDS_WRONG",
                payment_session_id: "session_abc",
                order_amount: 49,
                order_currency: "INR",
              }),
              { status: 200 }
            ),
        }
      ),
    /mismatched order_id/i
  );

  const fs = createInMemoryFirestore({
    "users/uid_1": {
      fullName: "Aarav Sharma",
      email: "aarav@example.com",
      phone: "9876543210",
      accountStatus: "active",
    },
    "study_materials/mat_paid": {
      title: "BA History Notes",
      priceInr: 79,
      isFree: false,
      published: true,
    },
    "users/uid_1/purchases/mat_owned": {
      paymentStatus: "SUCCESS",
    },
    "study_materials/mat_owned": {
      title: "Already Owned PDF",
      priceInr: 79,
      isFree: false,
      published: true,
    },
  });

  const token = await signTestJwt(
    privateKey,
    { alg: "RS256", typ: "JWT", kid: "k1" },
    {
      aud: BASE_SANDBOX_ENV.FIREBASE_PROJECT_ID,
      iss: `https://securetoken.google.com/${BASE_SANDBOX_ENV.FIREBASE_PROJECT_ID}`,
      sub: "uid_1",
      iat: nowSec - 60,
      auth_time: nowSec - 60,
      exp: nowSec + 3600,
    }
  );

  let shouldFailCashfree = true;
  const worker = createWorkerHandler({
    nowMsImpl: () => nowMs,
    verifyIdTokenImpl: (tok, proj) =>
      verifyFirebaseIdToken(tok, proj, nowSec, { getPublicKey: async () => publicKey }),
    createFirestoreClientImpl: () => fs,
    createCashfreeOrderImpl: async (_env, params) => {
      if (shouldFailCashfree) {
        const err = new Error("Cashfree upstream timeout");
        err.statusCode = 502;
        err.code = "CASHFREE_ORDER_FAILED";
        throw err;
      }
      return {
        cfOrderId: "cf_ord_555",
        orderId: params.orderId,
        paymentSessionId: "session_sandbox_xyz",
        orderStatus: "ACTIVE",
        orderExpiryTime: "2026-01-01T12:00:00.000Z",
      };
    },
  });

  // Already owned material -> 409 (prevents duplicate order/purchase)
  const dupOwnedResp = await worker.fetch(
    new Request("https://edusangam-payment.example.workers.dev/api/payments/create-order", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${token}` },
      body: JSON.stringify({ materialId: "mat_owned" }),
    }),
    BASE_SANDBOX_ENV
  );
  assert.equal(dupOwnedResp.status, 409);

  // Cashfree failure marks pre-reserved transaction FAILED cleanly
  const failResp = await worker.fetch(
    new Request("https://edusangam-payment.example.workers.dev/api/payments/create-order", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${token}` },
      body: JSON.stringify({ materialId: "mat_paid" }),
    }),
    BASE_SANDBOX_ENV
  );
  assert.equal(failResp.status, 502);
  const failedTxns = [...fs.docs.entries()].filter(([k]) => k.startsWith("transactions/"));
  assert.equal(failedTxns.length, 1);
  assert.equal(failedTxns[0][1].status, "FAILED");

  // Successful create-order persists cfEnvironment="SANDBOX" & paymentSessionId
  shouldFailCashfree = false;
  const okResp = await worker.fetch(
    new Request("https://edusangam-payment.example.workers.dev/api/payments/create-order", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${token}` },
      body: JSON.stringify({ materialId: "mat_paid", amountInr: 1 }), // client-spoofed amount ignored!
    }),
    BASE_SANDBOX_ENV
  );
  assert.equal(okResp.status, 200);
  const okJson = await okResp.json();
  assert.equal(okJson.amountInr, 79);
  assert.equal(okJson.cfEnvironment, "SANDBOX");
  assert.equal(okJson.paymentSessionId, "session_sandbox_xyz");
  const savedTxn = fs.docs.get(`transactions/${okJson.orderId}`);
  assert.equal(savedTxn.cfEnvironment, "SANDBOX");
  assert.equal(savedTxn.amountInr, 79);
  assert.equal(savedTxn.status, "PENDING");
});

// ---------------------------------------------------------------------------
// 7 & 8 & 9. Payment Success Unlock, Duplicate Webhook Idempotency & Concurrent Verify + Webhook
// ---------------------------------------------------------------------------

test("7. Payment success unlock, duplicate webhook idempotency, and concurrent /verify-order + /webhook race safety", async () => {
  const { publicKey, privateKey } = await createRsaTestKeys();
  const nowSec = 1760000000;
  const nowMs = nowSec * 1000;
  const orderId = "TXN_EDS_RACE_001";

  const fs = createInMemoryFirestore({
    "users/uid_1": {
      fullName: "Aarav Sharma",
      email: "aarav@example.com",
      phone: "9876543210",
      accountStatus: "active",
    },
    [`transactions/${orderId}`]: {
      userId: "uid_1",
      userEmail: "aarav@example.com",
      productId: "PROD_MAT_1",
      materialId: "mat_1",
      materialTitle: "BA Ancient History Notes",
      subjectName: "History",
      programmeName: "BA",
      amountInr: 99,
      currency: "INR",
      gatewayProvider: "Cashfree PG",
      cfEnvironment: "SANDBOX",
      status: "PENDING",
    },
  });

  const token = await signTestJwt(
    privateKey,
    { alg: "RS256", typ: "JWT", kid: "k1" },
    {
      aud: BASE_SANDBOX_ENV.FIREBASE_PROJECT_ID,
      iss: `https://securetoken.google.com/${BASE_SANDBOX_ENV.FIREBASE_PROJECT_ID}`,
      sub: "uid_1",
      iat: nowSec - 60,
      auth_time: nowSec - 60,
      exp: nowSec + 3600,
    }
  );

  const worker = createWorkerHandler({
    nowMsImpl: () => nowMs,
    verifyIdTokenImpl: (tok, proj) =>
      verifyFirebaseIdToken(tok, proj, nowSec, { getPublicKey: async () => publicKey }),
    createFirestoreClientImpl: () => fs,
    fetchCashfreeOrderImpl: async () => ({
      order_id: orderId,
      order_status: "PAID",
      order_amount: 99,
      order_currency: "INR",
    }),
    fetchCashfreeOrderPaymentsImpl: async () => [
      {
        order_id: orderId,
        cf_payment_id: "cf_pay_777888",
        payment_status: "SUCCESS",
        payment_amount: 99,
        payment_currency: "INR",
        bank_reference: "UTR123456789012",
      },
    ],
  });

  const webhookBody = JSON.stringify({
    type: "PAYMENT_SUCCESS_WEBHOOK",
    event_time: "2026-01-01T10:00:00+05:30",
    data: {
      order: { order_id: orderId, order_amount: 99, order_currency: "INR" },
      payment: {
        cf_payment_id: "cf_pay_777888",
        payment_status: "SUCCESS",
        payment_amount: 99,
        payment_currency: "INR",
        bank_reference: "UTR123456789012",
      },
    },
  });
  const tsHeader = String(nowMs);
  const sigHeader = await computeCashfreeWebhookSignature(
    webhookBody,
    tsHeader,
    BASE_SANDBOX_ENV.CASHFREE_SECRET_KEY
  );

  // Fire BOTH /verify-order AND /webhook concurrently!
  const [verifyResp, webhookResp] = await Promise.all([
    worker.fetch(
      new Request("https://edusangam-payment.example.workers.dev/api/payments/verify-order", {
        method: "POST",
        headers: { "Content-Type": "application/json", Authorization: `Bearer ${token}` },
        body: JSON.stringify({ orderId }),
      }),
      BASE_SANDBOX_ENV
    ),
    worker.fetch(
      new Request("https://edusangam-payment.example.workers.dev/api/payments/webhook", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "x-webhook-timestamp": tsHeader,
          "x-webhook-signature": sigHeader,
        },
        body: webhookBody,
      }),
      BASE_SANDBOX_ENV
    ),
  ]);

  assert.equal(verifyResp.status, 200);
  assert.equal(webhookResp.status, 200);

  // Verify single canonical purchase doc, single deterministic notification, single deterministic security log
  const purchase = fs.docs.get("users/uid_1/purchases/mat_1");
  assert.equal(purchase.paymentStatus, "SUCCESS");
  assert.equal(purchase.userId, "uid_1");
  assert.equal(purchase.materialId, "mat_1");
  assert.equal(purchase.transactionId, orderId);
  assert.equal(purchase.amountInr, 99);
  assert.equal(fs.docs.get(`transactions/${orderId}`).status, "SUCCESS");

  const notifs = [...fs.docs.keys()].filter((k) => k.startsWith("users/uid_1/notifications/"));
  const logs = [...fs.docs.keys()].filter((k) => k.startsWith("security_logs/"));
  assert.equal(notifs.length, 1);
  assert.equal(notifs[0], `users/uid_1/notifications/pay_ok_${orderId}`);
  assert.equal(logs.length, 1);
  assert.equal(logs[0], `security_logs/log_cf_${orderId}`);

  // Duplicate webhook delivery -> ignored idempotently, zero extra records
  const dupWebhookResp = await worker.fetch(
    new Request("https://edusangam-payment.example.workers.dev/api/payments/webhook", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-webhook-timestamp": tsHeader,
        "x-webhook-signature": sigHeader,
      },
      body: webhookBody,
    }),
    BASE_SANDBOX_ENV
  );
  assert.equal(dupWebhookResp.status, 200);
  const dupJson = await dupWebhookResp.json();
  assert.ok(["duplicate_ignored", "already_unlocked"].includes(dupJson.status));
  assert.equal([...fs.docs.keys()].filter((k) => k.startsWith("users/uid_1/notifications/")).length, 1);
});

// ---------------------------------------------------------------------------
// 8. Failure, Cancellation, Transient Outage & Atomic Webhook Retry Recovery
// ---------------------------------------------------------------------------

test("8. Payment failure/cancellation, transient API error resilience, and atomic webhook failure retry recovery", async () => {
  const { publicKey, privateKey } = await createRsaTestKeys();
  const nowSec = 1760000000;
  const nowMs = nowSec * 1000;
  const orderId = "TXN_EDS_FAIL_001";

  const fs = createInMemoryFirestore({
    "users/uid_1": {
      fullName: "Aarav Sharma",
      email: "aarav@example.com",
      phone: "9876543210",
      accountStatus: "active",
    },
    [`transactions/${orderId}`]: {
      userId: "uid_1",
      userEmail: "aarav@example.com",
      materialId: "mat_1",
      materialTitle: "BA Ancient History Notes",
      amountInr: 99,
      currency: "INR",
      gatewayProvider: "Cashfree PG",
      cfEnvironment: "SANDBOX",
      status: "PENDING",
    },
  });

  const token = await signTestJwt(
    privateKey,
    { alg: "RS256", typ: "JWT", kid: "k1" },
    {
      aud: BASE_SANDBOX_ENV.FIREBASE_PROJECT_ID,
      iss: `https://securetoken.google.com/${BASE_SANDBOX_ENV.FIREBASE_PROJECT_ID}`,
      sub: "uid_1",
      iat: nowSec - 60,
      auth_time: nowSec - 60,
      exp: nowSec + 3600,
    }
  );

  let mockOrderStatus = "TERMINATED";
  let mockPayments = [{ payment_status: "CANCELLED", payment_message: "User cancelled" }];
  let simulateCashfreeOutage = true;

  const worker = createWorkerHandler({
    nowMsImpl: () => nowMs,
    verifyIdTokenImpl: (tok, proj) =>
      verifyFirebaseIdToken(tok, proj, nowSec, { getPublicKey: async () => publicKey }),
    createFirestoreClientImpl: () => fs,
    fetchCashfreeOrderImpl: async () => {
      if (simulateCashfreeOutage) {
        const err = new Error("Cashfree 503");
        err.statusCode = 503;
        err.isTransient = true;
        throw err;
      }
      return { order_id: orderId, order_status: mockOrderStatus, order_amount: 99, order_currency: "INR" };
    },
    fetchCashfreeOrderPaymentsImpl: async () => {
      if (simulateCashfreeOutage) {
        const err = new Error("Cashfree 503");
        err.statusCode = 503;
        err.isTransient = true;
        throw err;
      }
      return mockPayments;
    },
  });

  // Temporary Cashfree 503 during /verify-order must NOT mark transaction FAILED!
  const outageResp = await worker.fetch(
    new Request("https://edusangam-payment.example.workers.dev/api/payments/verify-order", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${token}` },
      body: JSON.stringify({ orderId }),
    }),
    BASE_SANDBOX_ENV
  );
  assert.equal(outageResp.status, 503);
  assert.equal(fs.docs.get(`transactions/${orderId}`).status, "PENDING");

  // Transient Firestore commit failure on PAYMENT_FAILED_WEBHOOK must NOT write webhook_events so retry succeeds!
  simulateCashfreeOutage = false;
  fs.setFailNextCommit(true);

  const failWebhookBody = JSON.stringify({
    type: "PAYMENT_FAILED_WEBHOOK",
    event_time: "2026-01-01T10:05:00+05:30",
    data: {
      order: { order_id: orderId, order_amount: 99, order_currency: "INR" },
      payment: {
        cf_payment_id: "cf_fail_1",
        payment_status: "FAILED",
        payment_message: "Insufficient balance",
      },
    },
  });
  const tsHeader = String(nowMs);
  const sigHeader = await computeCashfreeWebhookSignature(
    failWebhookBody,
    tsHeader,
    BASE_SANDBOX_ENV.CASHFREE_SECRET_KEY
  );

  const firstAttempt = await worker.fetch(
    new Request("https://edusangam-payment.example.workers.dev/api/payments/webhook", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-webhook-timestamp": tsHeader,
        "x-webhook-signature": sigHeader,
      },
      body: failWebhookBody,
    }),
    BASE_SANDBOX_ENV
  );
  assert.equal(firstAttempt.status, 503);
  assert.equal(fs.docs.get(`transactions/${orderId}`).status, "PENDING");
  // Confirm webhook_events was NOT written on failed commit
  assert.equal([...fs.docs.keys()].filter((k) => k.startsWith("webhook_events/")).length, 0);

  // Retry succeeds atomically and marks transaction FAILED without unlocking PDF!
  const retryAttempt = await worker.fetch(
    new Request("https://edusangam-payment.example.workers.dev/api/payments/webhook", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-webhook-timestamp": tsHeader,
        "x-webhook-signature": sigHeader,
      },
      body: failWebhookBody,
    }),
    BASE_SANDBOX_ENV
  );
  assert.equal(retryAttempt.status, 200);
  assert.equal(fs.docs.get(`transactions/${orderId}`).status, "FAILED");
  assert.equal(fs.docs.has("users/uid_1/purchases/mat_1"), false);
});

// ---------------------------------------------------------------------------
// 9. Request Size Limits, Strict CORS & /health Secret Safety
// ---------------------------------------------------------------------------

test("9. Request body limits (413), strict CORS allowlist, and /health zero-secret exposure", async () => {
  const worker = createWorkerHandler();

  // /health never exposes secrets & reports edusangam-payment
  const healthResp = await worker.fetch(
    new Request("https://edusangam-payment.example.workers.dev/health", {
      headers: { Origin: "https://sonirissu9621.github.io" },
    }),
    BASE_SANDBOX_ENV
  );
  assert.equal(healthResp.status, 200);
  assert.equal(healthResp.headers.get("Access-Control-Allow-Origin"), "https://sonirissu9621.github.io");
  const healthText = await healthResp.text();
  assert.equal(healthText.includes("cfsk_"), false);
  assert.equal(healthText.includes("TEST10000001"), false);
  const healthJson = JSON.parse(healthText);
  assert.equal(healthJson.service, "edusangam-payment");
  assert.equal(healthJson.configValid, true);

  // Disallowed origin gets NO Access-Control-Allow-Origin
  const evilCorsResp = await worker.fetch(
    new Request("https://edusangam-payment.example.workers.dev/health", {
      headers: { Origin: "https://evil.example.com" },
    }),
    BASE_SANDBOX_ENV
  );
  assert.equal(evilCorsResp.headers.get("Access-Control-Allow-Origin"), null);

  // Oversized webhook body (> 256 KB) rejected with 413
  const hugeBody = "x".repeat(260 * 1024);
  const hugeResp = await worker.fetch(
    new Request("https://edusangam-payment.example.workers.dev/api/payments/webhook", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: hugeBody,
    }),
    BASE_SANDBOX_ENV
  );
  assert.equal(hugeResp.status, 413);
});

// ---------------------------------------------------------------------------
// 10. Hosted Web Checkout (/api/payments/checkout) & Return (/api/payments/return)
// ---------------------------------------------------------------------------

test("10. Hosted Web Checkout renders Cashfree JS v3 for valid PENDING order, enforces ref/expiry checks, and sanitizes return deep links", async () => {
  const { publicKey, privateKey } = await createRsaTestKeys();
  const nowSec = 1760000000;
  const nowMs = nowSec * 1000;

  const fs = createInMemoryFirestore({
    "users/uid_web": {
      fullName: "Riya Verma",
      email: "riya@example.com",
      phone: "9876543210",
      accountStatus: "active",
    },
    "study_materials/mat_web": {
      title: "BA Education <Unit 1> Notes",
      priceInr: 49,
      isFree: false,
      published: true,
    },
    "transactions/TXN_EXPIRED_01": {
      userId: "uid_web",
      materialId: "mat_web",
      materialTitle: "Expired Order",
      amountInr: 49,
      paymentReference: "PAYREF_AABBCCDDEEFF",
      paymentSessionId: "session_old",
      cfEnvironment: "PRODUCTION",
      status: "PENDING",
      expiresAt: new Date(nowMs - 60_000).toISOString(),
    },
    "transactions/TXN_DONE_01": {
      userId: "uid_web",
      materialId: "mat_web",
      materialTitle: "Already Paid",
      amountInr: 49,
      paymentReference: "PAYREF_112233445566",
      paymentSessionId: "session_done",
      cfEnvironment: "PRODUCTION",
      status: "SUCCESS",
    },
  });

  let capturedReturnUrl = "";
  const worker = createWorkerHandler({
    nowMsImpl: () => nowMs,
    verifyIdTokenImpl: (tok, proj) =>
      verifyFirebaseIdToken(tok, proj, nowSec, { getPublicKey: async () => publicKey }),
    createFirestoreClientImpl: () => fs,
    createCashfreeOrderImpl: async (_env, params) => {
      capturedReturnUrl = params.returnUrl;
      return {
        cfOrderId: "cf_web_999",
        orderId: params.orderId,
        paymentSessionId: "session_live_hosted_12345",
        orderStatus: "ACTIVE",
        orderExpiryTime: new Date(nowMs + 15 * 60 * 1000).toISOString(),
      };
    },
  });

  const token = await signTestJwt(
    privateKey,
    { alg: "RS256", typ: "JWT", kid: "k1" },
    {
      aud: BASE_SANDBOX_ENV.FIREBASE_PROJECT_ID,
      iss: `https://securetoken.google.com/${BASE_SANDBOX_ENV.FIREBASE_PROJECT_ID}`,
      sub: "uid_web",
      iat: nowSec - 30,
      auth_time: nowSec - 30,
      exp: nowSec + 3600,
    }
  );

  // 1) create-order passes return_url and returns hosted checkoutUrl
  const createResp = await worker.fetch(
    new Request("https://edusangam-payment.rishabhsoni9621.workers.dev/api/payments/create-order", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: `Bearer ${token}`,
      },
      body: JSON.stringify({ materialId: "mat_web" }),
    }),
    BASE_SANDBOX_ENV
  );
  assert.equal(createResp.status, 200);
  const created = await createResp.json();
  assert.equal(
    capturedReturnUrl,
    "https://edusangam-payment.rishabhsoni9621.workers.dev/api/payments/return?order_id={order_id}"
  );
  assert.ok(
    created.checkoutUrl.startsWith(
      "https://edusangam-payment.rishabhsoni9621.workers.dev/api/payments/checkout?orderId="
    )
  );

  // 2) Valid hosted checkout URL renders Cashfree JS v3 HTML with escaped title & CSP
  const checkoutResp = await worker.fetch(new Request(created.checkoutUrl), BASE_SANDBOX_ENV);
  assert.equal(checkoutResp.status, 200);
  assert.ok(checkoutResp.headers.get("Content-Security-Policy").includes("https://sdk.cashfree.com"));
  assert.equal(checkoutResp.headers.get("Referrer-Policy"), "strict-origin-when-cross-origin");
  const checkoutHtml = await checkoutResp.text();
  assert.ok(checkoutHtml.includes("https://sdk.cashfree.com/js/v3/cashfree.js"));
  assert.ok(checkoutHtml.includes("session_live_hosted_12345"));
  assert.ok(checkoutHtml.includes("BA Education &lt;Unit 1&gt; Notes"));
  assert.equal(checkoutHtml.includes("<Unit 1>"), false);

  // 3) Mismatched paymentReference is rejected with 403
  const badRefUrl = `https://edusangam-payment.rishabhsoni9621.workers.dev/api/payments/checkout?orderId=${encodeURIComponent(created.orderId)}&ref=PAYREF_000000000000`;
  const badRefResp = await worker.fetch(new Request(badRefUrl), BASE_SANDBOX_ENV);
  assert.equal(badRefResp.status, 403);

  // 4) Expired order is rejected with 410
  const expiredResp = await worker.fetch(
    new Request(
      "https://edusangam-payment.rishabhsoni9621.workers.dev/api/payments/checkout?orderId=TXN_EXPIRED_01&ref=PAYREF_AABBCCDDEEFF"
    ),
    BASE_SANDBOX_ENV
  );
  assert.equal(expiredResp.status, 410);

  // 5) Already SUCCESS order returns directly to app without reopening Cashfree checkout
  const doneResp = await worker.fetch(
    new Request(
      "https://edusangam-payment.rishabhsoni9621.workers.dev/api/payments/checkout?orderId=TXN_DONE_01&ref=PAYREF_112233445566"
    ),
    BASE_SANDBOX_ENV
  );
  assert.equal(doneResp.status, 200);
  const doneHtml = await doneResp.text();
  assert.ok(doneHtml.includes("Payment Already Verified"));
  assert.ok(doneHtml.includes("edusangam://payment-return?order_id=TXN_DONE_01"));

  // 6) Return endpoint renders safe deep link and rejects XSS order_id payloads
  const validReturnResp = await worker.fetch(
    new Request(
      `https://edusangam-payment.rishabhsoni9621.workers.dev/api/payments/return?order_id=${encodeURIComponent(created.orderId)}`
    ),
    BASE_SANDBOX_ENV
  );
  assert.equal(validReturnResp.status, 200);
  const validReturnHtml = await validReturnResp.text();
  assert.ok(validReturnHtml.includes(`edusangam://payment-return?order_id=${created.orderId}`));
  assert.ok(validReturnHtml.includes("package=com.aistudio.edusangam.kqxvmr"));

  const xssReturnResp = await worker.fetch(
    new Request(
      "https://edusangam-payment.rishabhsoni9621.workers.dev/api/payments/return?order_id=%3Cscript%3Ealert(1)%3C/script%3E"
    ),
    BASE_SANDBOX_ENV
  );
  assert.equal(xssReturnResp.status, 200);
  const xssReturnHtml = await xssReturnResp.text();
  assert.equal(xssReturnHtml.includes("<script>alert(1)</script>"), false);
  assert.equal(xssReturnHtml.includes("alert(1)"), false);
});

// ---------------------------------------------------------------------------
// 11. Admin-Only FCM Status-Bar Push Notification Broadcast
// ---------------------------------------------------------------------------

test("11. Admin FCM push broadcast rejects non-admins (403) and delivers status-bar push to student tokens", async () => {
  const { publicKey, privateKey } = await createRsaTestKeys();
  const nowSec = 1760000000;
  const nowMs = nowSec * 1000;

  const fs = createInMemoryFirestore({
    "users/admin_uid": {
      fullName: "Rishabh Admin",
      email: "rishabhsoni962@gmail.com",
      role: "super_admin",
      accountStatus: "active",
    },
    "users/student_1": {
      fullName: "Aarav Student",
      email: "aarav@example.com",
      role: "student",
      accountStatus: "active",
    },
    "users/student_1/fcm_tokens/fcm_dev1": {
      token: "fcm_token_student_1_device_abcdef1234567890",
      platform: "android",
    },
    "users/student_2/fcm_tokens/fcm_dev2": {
      token: "fcm_token_student_2_device_zyxwvu9876543210",
      platform: "android",
    },
    "notifications/notif_test_1": {
      title: "New BA Notes Uploaded",
      message: "Semester 2 PDFs are now live!",
      pushSentCount: 0,
      pushFailedCount: 0,
    },
  });

  const adminToken = await signTestJwt(
    privateKey,
    { alg: "RS256", typ: "JWT", kid: "k1" },
    {
      aud: BASE_SANDBOX_ENV.FIREBASE_PROJECT_ID,
      iss: `https://securetoken.google.com/${BASE_SANDBOX_ENV.FIREBASE_PROJECT_ID}`,
      sub: "admin_uid",
      email: "rishabhsoni962@gmail.com",
      email_verified: true,
      iat: nowSec - 30,
      auth_time: nowSec - 30,
      exp: nowSec + 3600,
    }
  );

  const studentToken = await signTestJwt(
    privateKey,
    { alg: "RS256", typ: "JWT", kid: "k1" },
    {
      aud: BASE_SANDBOX_ENV.FIREBASE_PROJECT_ID,
      iss: `https://securetoken.google.com/${BASE_SANDBOX_ENV.FIREBASE_PROJECT_ID}`,
      sub: "student_1",
      email: "aarav@example.com",
      email_verified: true,
      iat: nowSec - 30,
      auth_time: nowSec - 30,
      exp: nowSec + 3600,
    }
  );

  const dispatched = [];
  const worker = createWorkerHandler({
    nowMsImpl: () => nowMs,
    verifyIdTokenImpl: (tok, proj) =>
      verifyFirebaseIdToken(tok, proj, nowSec, { getPublicKey: async () => publicKey }),
    createFirestoreClientImpl: () => fs,
    sendFcmMessageImpl: async (_env, msg) => {
      dispatched.push(msg);
      return { ok: true, unregistered: false, messageName: "projects/test/messages/1" };
    },
  });

  // 1) Student must be rejected with 403 ADMIN_REQUIRED
  const studentResp = await worker.fetch(
    new Request("https://edusangam-payment.rishabhsoni962.workers.dev/api/notifications/broadcast", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: `Bearer ${studentToken}`,
      },
      body: JSON.stringify({
        notificationId: "notif_test_1",
        title: "Unauthorized Attempt",
        message: "Should be blocked",
        audienceType: "ALL",
        targetUids: ["student_1"],
      }),
    }),
    BASE_SANDBOX_ENV
  );
  assert.equal(studentResp.status, 403);
  assert.equal(dispatched.length, 0);

  // 2) Super Admin delivers push to all targeted device tokens & updates Firestore counters
  const adminResp = await worker.fetch(
    new Request("https://edusangam-payment.rishabhsoni962.workers.dev/api/notifications/broadcast", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: `Bearer ${adminToken}`,
      },
      body: JSON.stringify({
        notificationId: "notif_test_1",
        title: "New BA Notes Uploaded",
        message: "Semester 2 PDFs are now live!",
        audienceType: "ALL",
        targetUids: ["student_1", "student_2"],
        destinationType: "COURSE",
        destinationId: "BA",
        destinationLabel: "Open BA Programme",
      }),
    }),
    BASE_SANDBOX_ENV
  );
  assert.equal(adminResp.status, 200);
  const resJson = await adminResp.json();
  assert.equal(resJson.ok, true);
  assert.equal(resJson.pushSentCount, 2);
  assert.equal(resJson.pushFailedCount, 0);
  assert.equal(dispatched.length, 2);
  assert.equal(dispatched[0].data.destinationType, "COURSE");
  assert.equal(dispatched[0].data.edusangam_dest_id, "BA");
  assert.equal(fs.docs.get("notifications/notif_test_1").pushSentCount, 2);
});

function createInMemoryR2Bucket() {
  const store = new Map();
  return {
    store,
    async put(key, value, options = {}) {
      const buf = value instanceof ArrayBuffer ? new Uint8Array(value) : new Uint8Array(value);
      store.set(key, {
        bytes: buf,
        size: buf.byteLength,
        httpMetadata: options.httpMetadata || {},
        customMetadata: options.customMetadata || {},
      });
    },
    async get(key) {
      const entry = store.get(key);
      if (!entry) return null;
      return {
        body: entry.bytes,
        size: entry.size,
        httpMetadata: entry.httpMetadata,
        customMetadata: entry.customMetadata,
      };
    },
    async delete(key) {
      store.delete(key);
    },
  };
}

// ---------------------------------------------------------------------------
// 12. Cloudflare R2 PDF Vault Upload, Zero-Trust Download & Delete
// ---------------------------------------------------------------------------

test("12. R2 PDF vault enforces admin upload/delete, validates %PDF header, and gates student downloads by purchase or free PYQ", async () => {
  const { publicKey, privateKey } = await createRsaTestKeys();
  const nowSec = 1760000000;
  const nowMs = nowSec * 1000;
  const r2Bucket = createInMemoryR2Bucket();
  const envWithR2 = { ...BASE_SANDBOX_ENV, PDF_BUCKET: r2Bucket };

  const fs = createInMemoryFirestore({
    "users/admin_uid": {
      fullName: "Rishabh Admin",
      email: "rishabhsoni962@gmail.com",
      role: "super_admin",
      accountStatus: "active",
    },
    "users/student_paid": {
      fullName: "Paid Student",
      email: "paid@example.com",
      role: "student",
      accountStatus: "active",
    },
    "users/student_unpaid": {
      fullName: "Unpaid Student",
      email: "unpaid@example.com",
      role: "student",
      accountStatus: "active",
    },
    "study_materials/mat_paid_r2": {
      title: "Medieval History Notes",
      priceInr: 49,
      isFree: false,
      published: true,
      storagePath: "r2://edusangam-pdfs/pdfs/mat_paid_r2.pdf",
    },
    "study_materials/mat_free_pyq_r2": {
      title: "Ancient History 2024 PYQ",
      priceInr: 0,
      isFree: true,
      published: true,
      storagePath: "r2://edusangam-pdfs/pdfs/mat_free_pyq_r2.pdf",
    },
    "users/student_paid/purchases/mat_paid_r2": {
      userId: "student_paid",
      materialId: "mat_paid_r2",
      paymentStatus: "SUCCESS",
    },
  });

  const makeToken = (uid, email) =>
    signTestJwt(
      privateKey,
      { alg: "RS256", typ: "JWT", kid: "k1" },
      {
        aud: BASE_SANDBOX_ENV.FIREBASE_PROJECT_ID,
        iss: `https://securetoken.google.com/${BASE_SANDBOX_ENV.FIREBASE_PROJECT_ID}`,
        sub: uid,
        email,
        email_verified: true,
        iat: nowSec - 30,
        auth_time: nowSec - 30,
        exp: nowSec + 3600,
      }
    );

  const adminToken = await makeToken("admin_uid", "rishabhsoni962@gmail.com");
  const paidStudentToken = await makeToken("student_paid", "paid@example.com");
  const unpaidStudentToken = await makeToken("student_unpaid", "unpaid@example.com");

  const worker = createWorkerHandler({
    nowMsImpl: () => nowMs,
    verifyIdTokenImpl: (tok, proj) =>
      verifyFirebaseIdToken(tok, proj, nowSec, { getPublicKey: async () => publicKey }),
    createFirestoreClientImpl: () => fs,
  });

  const validPdfBytes = new TextEncoder().encode("%PDF-1.7\n%EduSangamTestPDF\n%%EOF");
  const fakeBytes = new TextEncoder().encode("NOT_A_PDF_FILE_CONTENT");

  // 1) Health endpoint reports r2PdfStorage = true when bucket bound
  const healthResp = await worker.fetch(
    new Request("https://edusangam-payment.rishabhsoni962.workers.dev/health"),
    envWithR2
  );
  assert.equal(healthResp.status, 200);
  assert.equal((await healthResp.json()).r2PdfStorage, true);

  // 2) Student cannot upload PDF (403 ADMIN_REQUIRED)
  const studentUploadResp = await worker.fetch(
    new Request("https://edusangam-payment.rishabhsoni962.workers.dev/api/pdfs/upload?materialId=mat_paid_r2", {
      method: "POST",
      headers: { Authorization: `Bearer ${paidStudentToken}`, "Content-Type": "application/pdf" },
      body: validPdfBytes,
    }),
    envWithR2
  );
  assert.equal(studentUploadResp.status, 403);

  // 3) Admin upload rejects non-PDF payloads (400 INVALID_PDF)
  const badPdfResp = await worker.fetch(
    new Request("https://edusangam-payment.rishabhsoni962.workers.dev/api/pdfs/upload?materialId=mat_paid_r2", {
      method: "POST",
      headers: { Authorization: `Bearer ${adminToken}`, "Content-Type": "application/pdf" },
      body: fakeBytes,
    }),
    envWithR2
  );
  assert.equal(badPdfResp.status, 400);

  // 4) Super Admin uploads paid & free PDFs cleanly to R2
  const adminUploadPaid = await worker.fetch(
    new Request("https://edusangam-payment.rishabhsoni962.workers.dev/api/pdfs/upload?materialId=mat_paid_r2", {
      method: "POST",
      headers: { Authorization: `Bearer ${adminToken}`, "Content-Type": "application/pdf" },
      body: validPdfBytes,
    }),
    envWithR2
  );
  assert.equal(adminUploadPaid.status, 200);
  const uploadJson = await adminUploadPaid.json();
  assert.equal(uploadJson.ok, true);
  assert.equal(uploadJson.storagePath, "r2://edusangam-pdfs/pdfs/mat_paid_r2.pdf");
  assert.equal(r2Bucket.store.has("pdfs/mat_paid_r2.pdf"), true);

  const adminUploadFree = await worker.fetch(
    new Request("https://edusangam-payment.rishabhsoni962.workers.dev/api/pdfs/upload?materialId=mat_free_pyq_r2", {
      method: "POST",
      headers: { Authorization: `Bearer ${adminToken}`, "Content-Type": "application/pdf" },
      body: validPdfBytes,
    }),
    envWithR2
  );
  assert.equal(adminUploadFree.status, 200);

  // 5) Unpaid student is BLOCKED from downloading paid PDF (403 PURCHASE_REQUIRED)
  const unpaidPaidDl = await worker.fetch(
    new Request("https://edusangam-payment.rishabhsoni962.workers.dev/api/pdfs/download?materialId=mat_paid_r2", {
      method: "GET",
      headers: { Authorization: `Bearer ${unpaidStudentToken}` },
    }),
    envWithR2
  );
  assert.equal(unpaidPaidDl.status, 403);
  assert.equal((await unpaidPaidDl.json()).error, "PURCHASE_REQUIRED");

  // 6) Unpaid student CAN download published FREE PYQ (200 application/pdf)
  const unpaidFreeDl = await worker.fetch(
    new Request("https://edusangam-payment.rishabhsoni962.workers.dev/api/pdfs/download?materialId=mat_free_pyq_r2", {
      method: "GET",
      headers: { Authorization: `Bearer ${unpaidStudentToken}` },
    }),
    envWithR2
  );
  assert.equal(unpaidFreeDl.status, 200);
  assert.equal(unpaidFreeDl.headers.get("Content-Type"), "application/pdf");
  assert.equal(new TextDecoder().decode(await unpaidFreeDl.arrayBuffer()).startsWith("%PDF-1.7"), true);

  // 7) Paid student with SUCCESS purchase CAN download paid PDF (200 application/pdf)
  const paidDl = await worker.fetch(
    new Request("https://edusangam-payment.rishabhsoni962.workers.dev/api/pdfs/download?materialId=mat_paid_r2", {
      method: "GET",
      headers: { Authorization: `Bearer ${paidStudentToken}` },
    }),
    envWithR2
  );
  assert.equal(paidDl.status, 200);

  // 8) Student cannot delete PDF (403); Admin deletes PDF cleanly (200)
  const studentDel = await worker.fetch(
    new Request("https://edusangam-payment.rishabhsoni962.workers.dev/api/pdfs/delete?materialId=mat_paid_r2", {
      method: "DELETE",
      headers: { Authorization: `Bearer ${paidStudentToken}` },
    }),
    envWithR2
  );
  assert.equal(studentDel.status, 403);

  const adminDel = await worker.fetch(
    new Request("https://edusangam-payment.rishabhsoni962.workers.dev/api/pdfs/delete?materialId=mat_paid_r2", {
      method: "DELETE",
      headers: { Authorization: `Bearer ${adminToken}` },
    }),
    envWithR2
  );
  assert.equal(adminDel.status, 200);
  assert.equal(r2Bucket.store.has("pdfs/mat_paid_r2.pdf"), false);
});

test("13. Free Study Material Library R2 download: BA-only free access without purchase, B.Sc. lockout, disabled guard & paid catalog isolation", async () => {
  const { publicKey, privateKey } = await createRsaTestKeys();
  const nowSec = 1760000000;
  const nowMs = nowSec * 1000;
  const r2Bucket = createInMemoryR2Bucket();
  const envWithR2 = { ...BASE_SANDBOX_ENV, PDF_BUCKET: r2Bucket };

  const fs = createInMemoryFirestore({
    "users/admin_uid": {
      fullName: "Rishabh Admin",
      email: "rishabhsoni962@gmail.com",
      role: "super_admin",
      accountStatus: "active",
    },
    "users/ba_student": {
      fullName: "Ananya BA",
      email: "ba@example.com",
      programmePref: "Bachelor of Arts (BA)",
      role: "student",
      accountStatus: "active",
    },
    "users/bsc_student": {
      fullName: "Rohan BSc",
      email: "bsc@example.com",
      programmePref: "Bachelor of Science (B.Sc.)",
      role: "student",
      accountStatus: "active",
    },
    "free_library_materials/fl_mat_econ_u1": {
      subjectId: "fl_subj_indian_economy",
      semesterId: "fl_sem_1",
      title: "Indian Economy Unit 1",
      storagePath: "r2://edusangam-pdfs/pdfs/fl_mat_econ_u1.pdf",
      enabled: true,
    },
    "free_library_materials/fl_mat_disabled": {
      subjectId: "fl_subj_indian_economy",
      semesterId: "fl_sem_1",
      title: "Disabled Draft",
      storagePath: "r2://edusangam-pdfs/pdfs/fl_mat_disabled.pdf",
      enabled: false,
    },
    "study_materials/mat_paid_isolated": {
      title: "Paid Notes",
      priceInr: 99,
      isFree: false,
      published: true,
      storagePath: "r2://edusangam-pdfs/pdfs/mat_paid_isolated.pdf",
    },
  });

  const makeToken = (uid, email) =>
    signTestJwt(
      privateKey,
      { alg: "RS256", typ: "JWT", kid: "k1" },
      {
        aud: BASE_SANDBOX_ENV.FIREBASE_PROJECT_ID,
        iss: `https://securetoken.google.com/${BASE_SANDBOX_ENV.FIREBASE_PROJECT_ID}`,
        sub: uid,
        email,
        email_verified: true,
        iat: nowSec - 30,
        auth_time: nowSec - 30,
        exp: nowSec + 3600,
      }
    );

  const adminToken = await makeToken("admin_uid", "rishabhsoni962@gmail.com");
  const baToken = await makeToken("ba_student", "ba@example.com");
  const bscToken = await makeToken("bsc_student", "bsc@example.com");

  const worker = createWorkerHandler({
    nowMsImpl: () => nowMs,
    verifyIdTokenImpl: (tok, proj) =>
      verifyFirebaseIdToken(tok, proj, nowSec, { getPublicKey: async () => publicKey }),
    createFirestoreClientImpl: () => fs,
  });

  const pdfBytes = new TextEncoder().encode("%PDF-1.7\n%BAFreeLibraryPDF\n%%EOF");

  // Upload all 3 PDFs via Admin R2 upload endpoint
  for (const id of ["fl_mat_econ_u1", "fl_mat_disabled", "mat_paid_isolated"]) {
    const up = await worker.fetch(
      new Request(`https://edusangam-payment.rishabhsoni962.workers.dev/api/pdfs/upload?materialId=${id}`, {
        method: "POST",
        headers: { Authorization: `Bearer ${adminToken}`, "Content-Type": "application/pdf" },
        body: pdfBytes,
      }),
      envWithR2
    );
    assert.equal(up.status, 200);
  }

  // 1) BA student downloads enabled free library PDF with ZERO purchase record
  const baDl = await worker.fetch(
    new Request("https://edusangam-payment.rishabhsoni962.workers.dev/api/pdfs/download?materialId=fl_mat_econ_u1&source=free_library", {
      method: "GET",
      headers: { Authorization: `Bearer ${baToken}` },
    }),
    envWithR2
  );
  assert.equal(baDl.status, 200);
  assert.equal(baDl.headers.get("Content-Type"), "application/pdf");
  assert.equal(baDl.headers.get("X-EduSangam-Library-Source"), "free_library");
  assert.equal(fs.docs.has("users/ba_student/purchases/fl_mat_econ_u1"), false);

  // 2) B.Sc. student is strictly blocked (403 BA_ONLY_LIBRARY)
  const bscDl = await worker.fetch(
    new Request("https://edusangam-payment.rishabhsoni962.workers.dev/api/pdfs/download?materialId=fl_mat_econ_u1&source=free_library", {
      method: "GET",
      headers: { Authorization: `Bearer ${bscToken}` },
    }),
    envWithR2
  );
  assert.equal(bscDl.status, 403);
  assert.equal((await bscDl.json()).error, "BA_ONLY_LIBRARY");

  // 3) Disabled free library PDF is blocked for BA student (403) but previewable by Admin (200)
  const baDisabledDl = await worker.fetch(
    new Request("https://edusangam-payment.rishabhsoni962.workers.dev/api/pdfs/download?materialId=fl_mat_disabled&source=free_library", {
      method: "GET",
      headers: { Authorization: `Bearer ${baToken}` },
    }),
    envWithR2
  );
  assert.equal(baDisabledDl.status, 403);

  const adminDisabledDl = await worker.fetch(
    new Request("https://edusangam-payment.rishabhsoni962.workers.dev/api/pdfs/download?materialId=fl_mat_disabled&source=free_library", {
      method: "GET",
      headers: { Authorization: `Bearer ${adminToken}` },
    }),
    envWithR2
  );
  assert.equal(adminDisabledDl.status, 200);

  // 4) Paid PDF CANNOT be bypassed using ?source=free_library (returns 404 from free_library_materials!)
  const bypassAttempt = await worker.fetch(
    new Request("https://edusangam-payment.rishabhsoni962.workers.dev/api/pdfs/download?materialId=mat_paid_isolated&source=free_library", {
      method: "GET",
      headers: { Authorization: `Bearer ${baToken}` },
    }),
    envWithR2
  );
  assert.equal(bypassAttempt.status, 404);
});




