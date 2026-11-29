/**
 * EduSangam Cashfree Payment Gateway Cloudflare Worker (`edusangam-payment`)
 *
 * Endpoints:
 *   GET  /health                     -> Health & configuration readiness check (never leaks secrets)
 *   POST /api/payments/create-order  -> Firebase-authenticated Cashfree PG order creation
 *   POST /api/payments/verify-order  -> Firebase-authenticated server-side Cashfree payment verification
 *   POST /api/payments/webhook       -> Cashfree signed webhook receiver (raw-body Base64 HMAC-SHA256)
 */

import {
  extractBearerToken,
  verifyFirebaseIdToken,
  verifyUserAccountAndTokenFreshness,
} from "./firebaseAuth.js";
import {
  createFirestoreClient,
  firestoreTimestamp,
  lookupFirebaseAuthAccount,
} from "./firestoreRest.js";
import {
  assertCashfreeCredentialsMatchEnv,
  buildUnlockedPurchaseRecord,
  createCashfreeOrder,
  fetchCashfreeOrder,
  fetchCashfreeOrderPayments,
  parseCashfreeEnv,
  validateCashfreeVerifiedPayment,
  validateCustomerDetails,
  validateWorkerRuntimeConfig,
  verifyCashfreeWebhookSignature,
} from "./cashfree.js";

const ID_PATTERN = /^[a-zA-Z0-9_-]{2,128}$/;
const MAX_JSON_BODY_BYTES = 16 * 1024; // 16 KB
const MAX_WEBHOOK_BODY_BYTES = 256 * 1024; // 256 KB
const RATE_WINDOW_MS = 60_000;

function randomHex(byteCount) {
  const bytes = new Uint8Array(byteCount);
  crypto.getRandomValues(bytes);
  return Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("").toUpperCase();
}

function buildCorsHeaders(request, env) {
  const origin = request.headers.get("Origin");
  const headers = {
    "X-Content-Type-Options": "nosniff",
    "Cache-Control": "no-store",
    "Referrer-Policy": "no-referrer",
  };
  if (!origin) return headers;

  const allowed = String(env?.ALLOWED_ORIGINS || "")
    .split(",")
    .map((s) => s.trim())
    .filter((s) => s && s !== "*");

  if (allowed.includes(origin)) {
    headers["Access-Control-Allow-Origin"] = origin;
    headers["Vary"] = "Origin";
    headers["Access-Control-Allow-Methods"] = "GET, POST, OPTIONS";
    headers["Access-Control-Allow-Headers"] = "Authorization, Content-Type";
    headers["Access-Control-Max-Age"] = "86400";
  }
  return headers;
}

function jsonResponse(request, env, status, body) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      ...buildCorsHeaders(request, env),
    },
  });
}

async function readBoundedText(request, maxBytes) {
  const contentLengthHeader = request.headers.get("content-length");
  if (contentLengthHeader) {
    const declared = Number(contentLengthHeader);
    if (Number.isFinite(declared) && declared > maxBytes) {
      const err = new Error("Request body exceeds maximum allowed size.");
      err.statusCode = 413;
      err.code = "PAYLOAD_TOO_LARGE";
      throw err;
    }
  }

  const buf = await request.arrayBuffer();
  if (buf.byteLength > maxBytes) {
    const err = new Error("Request body exceeds maximum allowed size.");
    err.statusCode = 413;
    err.code = "PAYLOAD_TOO_LARGE";
    throw err;
  }
  return new TextDecoder().decode(buf);
}

async function parseJsonBody(request, maxBytes = MAX_JSON_BODY_BYTES) {
  const contentType = String(request.headers.get("content-type") || "").toLowerCase();
  if (contentType && !contentType.includes("application/json")) {
    const err = new Error("Content-Type must be application/json.");
    err.statusCode = 415;
    err.code = "UNSUPPORTED_MEDIA_TYPE";
    throw err;
  }

  const text = await readBoundedText(request, maxBytes);
  if (!text.trim()) return {};
  try {
    const parsed = JSON.parse(text);
    if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
      const err = new Error("JSON request body must be an object.");
      err.statusCode = 400;
      err.code = "INVALID_JSON_BODY";
      throw err;
    }
    return parsed;
  } catch (err) {
    if (err?.statusCode) throw err;
    const parseErr = new Error("Invalid JSON request body.");
    parseErr.statusCode = 400;
    parseErr.code = "INVALID_JSON_BODY";
    throw parseErr;
  }
}

function createRateLimiter() {
  const buckets = new Map();
  return function checkRateLimit(key, maxRequests, nowMs = Date.now()) {
    if (buckets.size > 2000) {
      for (const [k, entry] of buckets.entries()) {
        if (entry.resetAtMs <= nowMs) buckets.delete(k);
      }
    }
    const existing = buckets.get(key);
    if (!existing || existing.resetAtMs <= nowMs) {
      buckets.set(key, { count: 1, resetAtMs: nowMs + RATE_WINDOW_MS });
      return;
    }
    if (existing.count >= maxRequests) {
      const err = new Error("Too many payment requests. Please wait a moment and try again.");
      err.statusCode = 429;
      err.code = "RATE_LIMITED";
      throw err;
    }
    existing.count += 1;
  };
}

function getWebhookMaxPastSkewMs(env) {
  const raw = Number(env?.WEBHOOK_MAX_SKEW_SECONDS);
  if (Number.isFinite(raw) && raw >= 60 && raw <= 86400) {
    return Math.floor(raw) * 1000;
  }
  return 60 * 60 * 1000; // 60 minutes default
}

function safeLogError(path, err) {
  const code = err?.code || "INTERNAL_ERROR";
  const status = Number(err?.statusCode) || 500;
  // Never log raw headers, tokens, secret keys, phone numbers, or session IDs.
  console.error(`Worker error [${path}] status=${status} code=${code}`);
}

/**
 * Atomically unlocks the single purchased PDF for the student and marks the transaction SUCCESS.
 * Concurrency-safe & idempotent:
 * - Uses Firestore `currentDocument.exists=false` precondition on new purchase documents so two
 *   simultaneous `/verify-order` + `/webhook` executions can NEVER overwrite an existing purchase.
 * - Uses deterministic document IDs for purchase (`users/{uid}/purchases/{materialId}`),
 *   notification (`pay_ok_{orderId}`), and audit log (`log_cf_{orderId}`).
 * - Recovers cleanly if a concurrent execution committed the purchase milliseconds earlier.
 */
async function finalizeVerifiedUnlock({
  firestore,
  orderId,
  txn,
  cfPaymentId,
  bankReference,
  verifiedBy,
  webhookEventDoc = null,
}) {
  if (!txn?.userId || !txn?.materialId || !Number.isInteger(txn?.amountInr) || txn.amountInr < 1) {
    const err = new Error("Transaction record is missing required ownership or amount fields.");
    err.statusCode = 500;
    err.code = "INVALID_TRANSACTION_RECORD";
    throw err;
  }

  const nowIso = new Date().toISOString();
  const nowTs = firestoreTimestamp(nowIso);
  const purchasePath = `users/${txn.userId}/purchases/${txn.materialId}`;
  const notifId = `pay_ok_${orderId}`.slice(0, 120);
  const logId = `log_cf_${orderId}`.slice(0, 120);

  const attemptCommit = async () => {
    const existingPurchase = await firestore.getDocument(purchasePath);
    const alreadyOwned =
      existingPurchase.exists && existingPurchase.data?.paymentStatus === "SUCCESS";

    const writes = [];

    if (webhookEventDoc) {
      writes.push(
        firestore.buildSetWrite(
          `webhook_events/${webhookEventDoc.eventId}`,
          {
            ...webhookEventDoc.data,
            outcome: alreadyOwned ? "DUPLICATE_PURCHASE_PREVENTED" : "UNLOCKED",
            processedAt: nowTs,
          },
          { requireAbsent: true }
        )
      );
    }

    writes.push(
      firestore.buildUpdateWrite(`transactions/${orderId}`, {
        status: "SUCCESS",
        cfPaymentId: String(cfPaymentId).slice(0, 160),
        gatewayReference: String(bankReference || cfPaymentId).slice(0, 160),
        verifiedAt: nowTs,
        updatedAt: nowTs,
      })
    );

    if (!alreadyOwned) {
      const purchaseId = `PUR_${orderId}`.slice(0, 128);
      // Enforce exists=false when no purchase exists yet so concurrent writers cannot overwrite!
      writes.push(
        firestore.buildSetWrite(
          purchasePath,
          buildUnlockedPurchaseRecord({
            purchaseId,
            studentUid: txn.userId,
            productId: txn.productId || txn.materialId,
            materialId: txn.materialId,
            materialTitle: txn.materialTitle,
            subjectName: txn.subjectName || "",
            programmeName: txn.programmeName || "",
            transactionId: orderId,
            gatewayPaymentId: String(cfPaymentId),
            amountInr: txn.amountInr,
            currency: txn.currency || "INR",
            verifiedBy,
            timestampValue: nowTs,
          }),
          { requireAbsent: !existingPurchase.exists }
        )
      );

      writes.push(
        firestore.buildSetWrite(`users/${txn.userId}/notifications/${notifId}`, {
          notificationId: notifId,
          userId: txn.userId,
          title: "Payment Successful & PDF Unlocked",
          message: `Your payment of ₹${txn.amountInr} for "${txn.materialTitle}" is verified via Cashfree. Open it anytime in My Purchases or My Library.`,
          audienceType: "PAYMENT",
          destinationType: "PDF",
          destinationId: txn.materialId,
          destinationLabel: String(txn.materialTitle || "").slice(0, 160),
          read: false,
          createdAt: nowTs,
        })
      );

      writes.push(
        firestore.buildSetWrite(`security_logs/${logId}`, {
          userId: txn.userId,
          userEmail: String(txn.userEmail || `${txn.userId}@edusangam.user`).slice(0, 200),
          eventType: "PAYMENT_VERIFIED",
          deviceId: verifiedBy,
          deviceName: "Cloudflare Worker Backend",
          details: `Cashfree ${verifiedBy} verified ${orderId} (cf_payment_id=${cfPaymentId}, ₹${txn.amountInr}) and unlocked PDF ${txn.materialId}`,
          createdAt: nowTs,
        })
      );
    }

    await firestore.commitWrites(writes);
    return { alreadyOwned, unlocked: !alreadyOwned, duplicateEvent: false };
  };

  try {
    return await attemptCommit();
  } catch (err) {
    if (!err?.isPreconditionFailure) {
      throw err;
    }

    // Concurrent race recovery: check whether webhook event already processed or purchase already exists
    if (webhookEventDoc) {
      const existingEvt = await firestore.getDocument(`webhook_events/${webhookEventDoc.eventId}`);
      if (existingEvt.exists) {
        return { alreadyOwned: true, unlocked: false, duplicateEvent: true };
      }
    }

    const recheckedPurchase = await firestore.getDocument(purchasePath);
    if (recheckedPurchase.exists && recheckedPurchase.data?.paymentStatus === "SUCCESS") {
      // Purchase was safely committed by the competing request; finalize transaction + webhook ledger only.
      const fallbackWrites = [
        firestore.buildUpdateWrite(`transactions/${orderId}`, {
          status: "SUCCESS",
          cfPaymentId: String(cfPaymentId).slice(0, 160),
          gatewayReference: String(bankReference || cfPaymentId).slice(0, 160),
          verifiedAt: nowTs,
          updatedAt: nowTs,
        }),
      ];
      if (webhookEventDoc) {
        fallbackWrites.push(
          firestore.buildSetWrite(
            `webhook_events/${webhookEventDoc.eventId}`,
            {
              ...webhookEventDoc.data,
              outcome: "DUPLICATE_PURCHASE_PREVENTED",
              processedAt: nowTs,
            },
            { requireAbsent: true }
          )
        );
      }
      try {
        await firestore.commitWrites(fallbackWrites);
      } catch (retryErr) {
        if (retryErr?.isPreconditionFailure && webhookEventDoc) {
          return { alreadyOwned: true, unlocked: false, duplicateEvent: true };
        }
        throw retryErr;
      }
      return { alreadyOwned: true, unlocked: false, duplicateEvent: false };
    }

    throw err;
  }
}

export function createWorkerHandler({
  fetchImpl = fetch,
  verifyIdTokenImpl = null,
  createFirestoreClientImpl = null,
  lookupAuthAccountImpl = null,
  createCashfreeOrderImpl = null,
  fetchCashfreeOrderImpl = null,
  fetchCashfreeOrderPaymentsImpl = null,
  nowMsImpl = () => Date.now(),
} = {}) {
  const checkRateLimit = createRateLimiter();

  const verifyIdToken = (token, projectId) =>
    verifyIdTokenImpl
      ? verifyIdTokenImpl(token, projectId)
      : verifyFirebaseIdToken(token, projectId, Math.floor(nowMsImpl() / 1000), { fetchImpl });

  const getFirestore = (env) =>
    createFirestoreClientImpl
      ? createFirestoreClientImpl(env)
      : createFirestoreClient(env, { fetchImpl });

  const lookupAccount = (env, uid) =>
    lookupAuthAccountImpl
      ? lookupAuthAccountImpl(env, uid)
      : lookupFirebaseAuthAccount(env, uid, { fetchImpl });

  const cfCreateOrder = (env, params) =>
    createCashfreeOrderImpl
      ? createCashfreeOrderImpl(env, params)
      : createCashfreeOrder(env, params, { fetchImpl });

  const cfFetchOrder = (env, orderId) =>
    fetchCashfreeOrderImpl
      ? fetchCashfreeOrderImpl(env, orderId)
      : fetchCashfreeOrder(env, orderId, { fetchImpl });

  const cfFetchPayments = (env, orderId) =>
    fetchCashfreeOrderPaymentsImpl
      ? fetchCashfreeOrderPaymentsImpl(env, orderId)
      : fetchCashfreeOrderPayments(env, orderId, { fetchImpl });

  async function resolveAuthenticatedActiveUser(request, env, firestore) {
    const idToken = extractBearerToken(request);
    const verifiedToken = await verifyIdToken(idToken, env.FIREBASE_PROJECT_ID);

    const userDoc = await firestore.getDocument(`users/${verifiedToken.uid}`);
    let identityLookupResult = null;
    if (String(env?.FIREBASE_CHECK_REVOKED || "").toLowerCase() === "true") {
      identityLookupResult = await lookupAccount(env, verifiedToken.uid);
    }

    const userData = verifyUserAccountAndTokenFreshness({
      userDoc,
      verifiedToken,
      identityLookupResult,
    });

    return { verifiedToken, userData };
  }

  /**
   * POST /api/payments/create-order
   * Input: Authorization: Bearer <Firebase ID Token>, Body: { materialId }
   * Never trusts amount, materialTitle, userId, or payment status from client.
   */
  async function handleCreateOrder(request, env) {
    const { environment: cfEnvironment } = assertCashfreeCredentialsMatchEnv(env);
    const firestore = getFirestore(env);
    const { verifiedToken, userData } = await resolveAuthenticatedActiveUser(request, env, firestore);

    const clientIp = request.headers.get("CF-Connecting-IP") || "unknown";
    checkRateLimit(`create:${verifiedToken.uid}:${clientIp}`, 20, nowMsImpl());

    const body = await parseJsonBody(request, MAX_JSON_BODY_BYTES);
    const materialId = String(body.materialId || "").trim();
    if (!ID_PATTERN.test(materialId)) {
      return jsonResponse(request, env, 400, {
        error: "INVALID_MATERIAL_ID",
        message: "Valid study material ID is required.",
      });
    }

    const [materialDoc, purchaseDoc] = await Promise.all([
      firestore.getDocument(`study_materials/${materialId}`),
      firestore.getDocument(`users/${verifiedToken.uid}/purchases/${materialId}`),
    ]);

    if (!materialDoc.exists || materialDoc.data?.published !== true) {
      return jsonResponse(request, env, 404, {
        error: "STUDY_MATERIAL_NOT_FOUND",
        message: "This study material is unavailable or unpublished.",
      });
    }

    if (purchaseDoc.exists && purchaseDoc.data?.paymentStatus === "SUCCESS") {
      return jsonResponse(request, env, 409, {
        error: "ALREADY_PURCHASED",
        message: "You already own this PDF in My Library.",
      });
    }

    const material = materialDoc.data;
    const rawPrice = material.priceInr;
    // Reject missing, non-integer, fractional, free, or out-of-range prices without rounding!
    if (
      material.isFree === true ||
      typeof rawPrice !== "number" ||
      !Number.isInteger(rawPrice) ||
      rawPrice < 1 ||
      rawPrice > 100000
    ) {
      return jsonResponse(request, env, 400, {
        error: "INVALID_MATERIAL_PRICE",
        message: "This study material is free or does not have a valid integer INR price.",
      });
    }
    const amountInr = rawPrice;

    const customerCheck = validateCustomerDetails({
      customerId: verifiedToken.uid,
      customerName: userData.fullName || verifiedToken.name || "EduSangam Student",
      customerEmail: userData.email || verifiedToken.email || "",
      customerPhone: userData.phone || "",
    });
    if (!customerCheck.valid) {
      return jsonResponse(request, env, 400, {
        error: customerCheck.errorCode,
        message: customerCheck.message,
      });
    }

    const [subjectDoc, programmeDoc] = await Promise.all([
      material.subjectId ? firestore.getDocument(`subjects/${material.subjectId}`) : Promise.resolve({ exists: false }),
      material.programmeId ? firestore.getDocument(`programmes/${material.programmeId}`) : Promise.resolve({ exists: false }),
    ]);

    const subjectName = String(subjectDoc.data?.name || "").slice(0, 160);
    const programmeName = String(programmeDoc.data?.name || "").slice(0, 160);
    const materialTitle = String(material.title || "Study Material").slice(0, 200);
    const productId = String(material.productId || materialId).slice(0, 128);

    // Phase 1: Reserve a unique PENDING transaction in Firestore (exists=false) BEFORE calling Cashfree
    // Guarantees unique order_id and prevents orphaned Cashfree orders if Firestore is unreachable.
    const paymentReference = `PAYREF_${randomHex(6)}`;
    const nowIso = new Date(nowMsImpl()).toISOString();
    let orderId = "";
    let reserved = false;

    for (let attempt = 0; attempt < 3; attempt++) {
      orderId = `TXN_EDS_${nowMsImpl()}_${randomHex(4)}`;
      const reservation = await firestore.createDocumentIfAbsent(`transactions/${orderId}`, {
        userId: verifiedToken.uid,
        userEmail: customerCheck.customer.customer_email,
        productId,
        materialId,
        materialTitle,
        subjectName,
        programmeName,
        amountInr,
        currency: "INR",
        gatewayProvider: "Cashfree PG",
        cfEnvironment,
        paymentReference,
        status: "PENDING",
        createdAt: firestoreTimestamp(nowIso),
        updatedAt: firestoreTimestamp(nowIso),
      });
      if (reservation.created) {
        reserved = true;
        break;
      }
    }

    if (!reserved) {
      return jsonResponse(request, env, 409, {
        error: "DUPLICATE_ORDER_CONFLICT",
        message: "Unable to reserve a unique order ID. Please retry.",
      });
    }

    // Phase 2: Create order with Cashfree PG API
    let cfOrder;
    try {
      cfOrder = await cfCreateOrder(env, {
        orderId,
        amountInr,
        customer: customerCheck.customer,
        orderNote: `EduSangam PDF: ${materialTitle}`.slice(0, 200),
        orderTags: {
          studentUid: verifiedToken.uid.slice(0, 64),
          materialId: materialId.slice(0, 64),
          productId: productId.slice(0, 64),
          paymentReference,
          cfEnvironment,
        },
      });
    } catch (cfErr) {
      // Mark the pre-reserved transaction FAILED so no unusable PENDING order lingers
      try {
        await firestore.updateDocument(`transactions/${orderId}`, {
          status: "FAILED",
          failureReason: String(cfErr?.message || "Cashfree order creation failed.").slice(0, 400),
          updatedAt: firestoreTimestamp(new Date(nowMsImpl()).toISOString()),
        });
      } catch {
        // Best-effort cleanup; original Cashfree error is surfaced below
      }
      throw cfErr;
    }

    const expiresIso = cfOrder.orderExpiryTime
      ? new Date(cfOrder.orderExpiryTime).toISOString()
      : new Date(nowMsImpl() + 20 * 60 * 1000).toISOString();

    // Phase 3: Persist Cashfree order metadata onto the reserved Firestore transaction (with 1 retry)
    const sessionPatch = {
      cashfreeOrderId: cfOrder.cfOrderId.slice(0, 160),
      paymentSessionId: cfOrder.paymentSessionId.slice(0, 400),
      cfEnvironment,
      expiresAt: firestoreTimestamp(expiresIso),
      updatedAt: firestoreTimestamp(new Date(nowMsImpl()).toISOString()),
    };

    try {
      await firestore.updateDocument(`transactions/${orderId}`, sessionPatch);
    } catch {
      // Retry once before failing; note the reserved Firestore transaction already holds authoritative
      // userId, materialId, amountInr, and cfEnvironment so webhook reconciliation still works!
      await firestore.updateDocument(`transactions/${orderId}`, sessionPatch);
    }

    return jsonResponse(request, env, 200, {
      orderId,
      transactionId: orderId,
      cfOrderId: cfOrder.cfOrderId,
      paymentSessionId: cfOrder.paymentSessionId,
      paymentReference,
      cfEnvironment,
      amountInr,
      currency: "INR",
      materialId,
      materialTitle,
      status: "PENDING",
      expiresAt: expiresIso,
    });
  }

  /**
   * POST /api/payments/verify-order
   * Input: Authorization: Bearer <Firebase ID Token>, Body: { orderId }
   * Independently verifies the payment with Cashfree's server-side PG API before unlocking.
   */
  async function handleVerifyOrder(request, env) {
    assertCashfreeCredentialsMatchEnv(env);
    const firestore = getFirestore(env);
    const { verifiedToken } = await resolveAuthenticatedActiveUser(request, env, firestore);

    const clientIp = request.headers.get("CF-Connecting-IP") || "unknown";
    checkRateLimit(`verify:${verifiedToken.uid}:${clientIp}`, 40, nowMsImpl());

    const body = await parseJsonBody(request, MAX_JSON_BODY_BYTES);
    const orderId = String(body.orderId || body.transactionId || "").trim();
    if (!ID_PATTERN.test(orderId)) {
      return jsonResponse(request, env, 400, {
        error: "INVALID_ORDER_ID",
        message: "Valid order ID is required.",
      });
    }

    const txnDoc = await firestore.getDocument(`transactions/${orderId}`);
    if (!txnDoc.exists || !txnDoc.data) {
      return jsonResponse(request, env, 404, {
        error: "TRANSACTION_NOT_FOUND",
        message: "Payment order not found.",
      });
    }

    const txn = txnDoc.data;
    if (txn.userId !== verifiedToken.uid) {
      return jsonResponse(request, env, 403, {
        error: "FORBIDDEN_ORDER_ACCESS",
        message: "You are not authorized to verify this payment order.",
      });
    }

    // Already verified & unlocked
    if (txn.status === "SUCCESS") {
      return jsonResponse(request, env, 200, {
        verified: true,
        status: "SUCCESS",
        orderId,
        cfPaymentId: txn.cfPaymentId || "",
        materialId: txn.materialId,
        message: "Payment already verified and PDF is unlocked in My Library.",
      });
    }

    // Query Cashfree server-side API (authoritative source of truth).
    // Temporary Cashfree API/network failures bubble up as 502/503 and NEVER mark the transaction FAILED.
    const [cfOrder, cfPayments] = await Promise.all([
      cfFetchOrder(env, orderId),
      cfFetchPayments(env, orderId),
    ]);

    const orderStatus = String(cfOrder.order_status || "").toUpperCase();
    const successPayment = cfPayments.find(
      (p) => String(p?.payment_status || "").toUpperCase() === "SUCCESS"
    );

    if (orderStatus === "PAID" && successPayment) {
      const validation = validateCashfreeVerifiedPayment({
        expectedOrderId: orderId,
        expectedAmountInr: txn.amountInr,
        expectedCurrency: txn.currency || "INR",
        orderStatus,
        requirePaidOrderStatus: true,
        payloadOrderId: cfOrder.order_id || successPayment.order_id,
        cfPaymentId: successPayment.cf_payment_id,
        paymentStatus: successPayment.payment_status,
        paymentAmount: successPayment.payment_amount ?? cfOrder.order_amount,
        paymentCurrency: successPayment.payment_currency || cfOrder.order_currency,
      });

      if (!validation.valid) {
        await firestore.updateDocument(`transactions/${orderId}`, {
          status: "FAILED",
          failureReason: `Backend verification failed: ${validation.reason}`.slice(0, 400),
          updatedAt: firestoreTimestamp(new Date(nowMsImpl()).toISOString()),
        });
        return jsonResponse(request, env, 400, {
          verified: false,
          status: "FAILED",
          orderId,
          message: "Payment verification mismatch. Please contact support with your Order ID.",
        });
      }

      await finalizeVerifiedUnlock({
        firestore,
        orderId,
        txn,
        cfPaymentId: String(successPayment.cf_payment_id),
        bankReference: String(successPayment.bank_reference || ""),
        verifiedBy: "cashfree_server_verify",
      });

      return jsonResponse(request, env, 200, {
        verified: true,
        status: "SUCCESS",
        orderId,
        cfPaymentId: String(successPayment.cf_payment_id),
        materialId: txn.materialId,
        message: "Payment verified via Cashfree server API and PDF unlocked.",
      });
    }

    if (orderStatus === "EXPIRED" || orderStatus === "TERMINATED") {
      const nextStatus = orderStatus === "EXPIRED" ? "EXPIRED" : "FAILED";
      await firestore.updateDocument(`transactions/${orderId}`, {
        status: nextStatus,
        failureReason:
          nextStatus === "EXPIRED"
            ? "Cashfree payment session expired before payment completion."
            : "Cashfree payment order was terminated.",
        updatedAt: firestoreTimestamp(new Date(nowMsImpl()).toISOString()),
      });
      return jsonResponse(request, env, 200, {
        verified: false,
        status: nextStatus,
        orderId,
        materialId: txn.materialId,
        message:
          nextStatus === "EXPIRED"
            ? "Payment session expired. Please retry to create a fresh order."
            : "Payment order was terminated. Please retry.",
      });
    }

    const cancelledAttempt = cfPayments.find(
      (p) => String(p?.payment_status || "").toUpperCase() === "CANCELLED"
    );
    const failedAttempt = cfPayments.find(
      (p) => String(p?.payment_status || "").toUpperCase() === "FAILED"
    );

    if ((cancelledAttempt || failedAttempt) && orderStatus !== "ACTIVE") {
      const nextStatus = cancelledAttempt ? "CANCELLED" : "FAILED";
      const reason = String(
        (cancelledAttempt || failedAttempt)?.payment_message ||
          (nextStatus === "CANCELLED"
            ? "Payment was cancelled before completion."
            : "Payment failed at Cashfree / bank.")
      ).slice(0, 400);
      await firestore.updateDocument(`transactions/${orderId}`, {
        status: nextStatus,
        failureReason: reason,
        updatedAt: firestoreTimestamp(new Date(nowMsImpl()).toISOString()),
      });
      return jsonResponse(request, env, 200, {
        verified: false,
        status: nextStatus,
        orderId,
        materialId: txn.materialId,
        message: reason,
      });
    }

    return jsonResponse(request, env, 200, {
      verified: false,
      status: "PENDING",
      orderId,
      materialId: txn.materialId,
      message:
        failedAttempt
          ? "Last payment attempt did not succeed, but your order is still active. You can retry payment or check status again."
          : "Payment is still awaiting confirmation from Cashfree. Once confirmed, your PDF unlocks automatically.",
    });
  }

  /**
   * POST /api/payments/webhook
   * Official Cashfree server-to-server webhook receiver.
   * Verifies raw-body Base64 HMAC-SHA256 signature, independently re-verifies with Cashfree PG API,
   * and commits webhook_events/{eventId} atomically alongside transaction/purchase updates so
   * transient failures never lock out future Cashfree retries.
   */
  async function handleCashfreeWebhook(request, env) {
    const { secretKey } = assertCashfreeCredentialsMatchEnv(env);
    const rawBody = await readBoundedText(request, MAX_WEBHOOK_BODY_BYTES);
    const timestampHeader = request.headers.get("x-webhook-timestamp") || "";
    const signatureHeader = request.headers.get("x-webhook-signature") || "";

    const sigCheck = await verifyCashfreeWebhookSignature({
      rawBody,
      timestampHeader,
      signatureHeader,
      secretKey,
      nowMs: nowMsImpl(),
      maxPastSkewMs: getWebhookMaxPastSkewMs(env),
    });

    if (!sigCheck.valid) {
      return jsonResponse(request, env, 401, {
        error: "INVALID_WEBHOOK_SIGNATURE",
        reason: sigCheck.reason,
      });
    }

    let payload;
    try {
      payload = JSON.parse(rawBody);
    } catch {
      return jsonResponse(request, env, 400, { error: "INVALID_WEBHOOK_JSON" });
    }

    const eventType = String(payload?.type || "").trim().toUpperCase();
    const orderEntity = payload?.data?.order || {};
    const paymentEntity = payload?.data?.payment || {};
    const orderId = String(orderEntity.order_id || "").trim();
    const cfPaymentId = String(paymentEntity.cf_payment_id ?? "").trim();
    const eventTime = String(payload?.event_time || timestampHeader).trim();

    if (!orderId || !ID_PATTERN.test(orderId)) {
      return jsonResponse(request, env, 200, { status: "ignored_no_valid_order_id" });
    }

    const rawEventKey = `cf_${eventType}_${orderId}_${cfPaymentId || eventTime}`;
    const eventId = rawEventKey.replace(/[^a-zA-Z0-9_-]/g, "_").slice(0, 128);

    const firestore = getFirestore(env);
    const existingEvent = await firestore.getDocument(`webhook_events/${eventId}`);
    if (existingEvent.exists) {
      return jsonResponse(request, env, 200, { status: "duplicate_ignored", eventId });
    }

    const txnDoc = await firestore.getDocument(`transactions/${orderId}`);
    if (!txnDoc.exists || !txnDoc.data) {
      await firestore.createDocumentIfAbsent(`webhook_events/${eventId}`, {
        eventId,
        eventType,
        orderId,
        cfPaymentId,
        outcome: "TRANSACTION_NOT_FOUND",
        processedAt: firestoreTimestamp(new Date(nowMsImpl()).toISOString()),
      });
      return jsonResponse(request, env, 200, { status: "transaction_not_found" });
    }

    const txn = txnDoc.data;
    if (txn.status === "SUCCESS") {
      await firestore.createDocumentIfAbsent(`webhook_events/${eventId}`, {
        eventId,
        eventType,
        orderId,
        cfPaymentId,
        outcome: "ALREADY_UNLOCKED",
        processedAt: firestoreTimestamp(new Date(nowMsImpl()).toISOString()),
      });
      return jsonResponse(request, env, 200, { status: "already_unlocked" });
    }

    const nowTs = firestoreTimestamp(new Date(nowMsImpl()).toISOString());

    if (eventType === "PAYMENT_SUCCESS_WEBHOOK") {
      const webhookPreCheck = validateCashfreeVerifiedPayment({
        expectedOrderId: orderId,
        expectedAmountInr: txn.amountInr,
        expectedCurrency: txn.currency || "INR",
        requirePaidOrderStatus: false,
        payloadOrderId: orderId,
        cfPaymentId,
        paymentStatus: paymentEntity.payment_status,
        paymentAmount: paymentEntity.payment_amount ?? orderEntity.order_amount,
        paymentCurrency: paymentEntity.payment_currency || orderEntity.order_currency,
      });

      if (!webhookPreCheck.valid) {
        try {
          await firestore.commitWrites([
            firestore.buildSetWrite(
              `webhook_events/${eventId}`,
              {
                eventId,
                eventType,
                orderId,
                cfPaymentId,
                outcome: "VALIDATION_FAILED",
                reason: webhookPreCheck.reason,
                processedAt: nowTs,
              },
              { requireAbsent: true }
            ),
            firestore.buildUpdateWrite(`transactions/${orderId}`, {
              status: "FAILED",
              failureReason: `Webhook verification failed: ${webhookPreCheck.reason}`.slice(0, 400),
              updatedAt: nowTs,
            }),
          ]);
        } catch (err) {
          if (err?.isPreconditionFailure) {
            return jsonResponse(request, env, 200, { status: "duplicate_ignored", eventId });
          }
          throw err;
        }
        return jsonResponse(request, env, 200, {
          status: "validation_failed",
          reason: webhookPreCheck.reason,
        });
      }

      // Independent server-side Cashfree API confirmation (order MUST be PAID + matching SUCCESS payment).
      // Transient API failures return 502/503 without recording webhook_events so Cashfree safely retries.
      const [cfOrder, cfPayments] = await Promise.all([
        cfFetchOrder(env, orderId),
        cfFetchPayments(env, orderId),
      ]);

      const matchedPayment =
        cfPayments.find(
          (p) =>
            String(p?.cf_payment_id ?? "").trim() === cfPaymentId &&
            String(p?.payment_status || "").toUpperCase() === "SUCCESS"
        ) ||
        cfPayments.find((p) => String(p?.payment_status || "").toUpperCase() === "SUCCESS");

      const serverCheck = validateCashfreeVerifiedPayment({
        expectedOrderId: orderId,
        expectedAmountInr: txn.amountInr,
        expectedCurrency: txn.currency || "INR",
        orderStatus: cfOrder.order_status,
        requirePaidOrderStatus: true,
        payloadOrderId: cfOrder.order_id,
        cfPaymentId: matchedPayment?.cf_payment_id ?? "",
        paymentStatus: matchedPayment?.payment_status ?? "",
        paymentAmount: matchedPayment?.payment_amount ?? cfOrder.order_amount,
        paymentCurrency: matchedPayment?.payment_currency || cfOrder.order_currency,
      });

      if (!serverCheck.valid) {
        // Do NOT mark transaction FAILED or lock out retries if Cashfree hasn't settled to PAID yet!
        if (String(cfOrder.order_status || "").toUpperCase() === "ACTIVE") {
          return jsonResponse(request, env, 503, {
            error: "ORDER_NOT_YET_PAID",
            message: "Cashfree order is still ACTIVE; retry webhook shortly.",
          });
        }
        await firestore.createDocumentIfAbsent(`webhook_events/${eventId}`, {
          eventId,
          eventType,
          orderId,
          cfPaymentId,
          outcome: "SERVER_RECHECK_FAILED",
          reason: serverCheck.reason,
          processedAt: nowTs,
        });
        return jsonResponse(request, env, 200, {
          status: "server_recheck_failed",
          reason: serverCheck.reason,
        });
      }

      const unlockResult = await finalizeVerifiedUnlock({
        firestore,
        orderId,
        txn,
        cfPaymentId: String(matchedPayment.cf_payment_id),
        bankReference: String(matchedPayment.bank_reference || paymentEntity.bank_reference || ""),
        verifiedBy: "cashfree_webhook",
        webhookEventDoc: {
          eventId,
          data: {
            eventId,
            eventType,
            orderId,
            cfPaymentId: String(matchedPayment.cf_payment_id),
          },
        },
      });

      if (unlockResult.duplicateEvent) {
        return jsonResponse(request, env, 200, { status: "duplicate_ignored", eventId });
      }
      return jsonResponse(request, env, 200, {
        status: unlockResult.alreadyOwned ? "already_unlocked" : "unlocked",
        orderId,
        cfPaymentId: String(matchedPayment.cf_payment_id),
      });
    }

    if (eventType === "PAYMENT_FAILED_WEBHOOK") {
      const reason = String(
        paymentEntity.payment_message || "Payment failed at Cashfree / bank."
      ).slice(0, 400);

      // Check authoritative order status so an attempt failure on an ACTIVE order does not
      // prematurely kill a retryable order, and commit webhook_events + transaction atomically!
      let nextStatus = "FAILED";
      try {
        const cfOrder = await cfFetchOrder(env, orderId);
        const authoritativeStatus = String(cfOrder.order_status || "").toUpperCase();
        if (authoritativeStatus === "PAID") {
          // Order already paid by another attempt; do not mark FAILED!
          await firestore.createDocumentIfAbsent(`webhook_events/${eventId}`, {
            eventId,
            eventType,
            orderId,
            cfPaymentId,
            outcome: "IGNORED_ORDER_ALREADY_PAID",
            processedAt: nowTs,
          });
          return jsonResponse(request, env, 200, { status: "order_already_paid", orderId });
        }
        if (authoritativeStatus === "EXPIRED") {
          nextStatus = "EXPIRED";
        } else if (authoritativeStatus === "ACTIVE") {
          nextStatus = "PENDING";
        }
      } catch (apiErr) {
        // Temporary Cashfree API outage: return 503 so Cashfree retries cleanly without marking FAILED.
        if (apiErr?.isTransient || apiErr?.statusCode >= 500) {
          throw apiErr;
        }
      }

      try {
        await firestore.commitWrites([
          firestore.buildSetWrite(
            `webhook_events/${eventId}`,
            {
              eventId,
              eventType,
              orderId,
              cfPaymentId,
              outcome: nextStatus === "PENDING" ? "ATTEMPT_FAILED_KEPT_PENDING" : `MARKED_${nextStatus}`,
              reason,
              processedAt: nowTs,
            },
            { requireAbsent: true }
          ),
          firestore.buildUpdateWrite(`transactions/${orderId}`, {
            status: nextStatus,
            failureReason: reason,
            updatedAt: nowTs,
          }),
        ]);
      } catch (err) {
        if (err?.isPreconditionFailure) {
          return jsonResponse(request, env, 200, { status: "duplicate_ignored", eventId });
        }
        throw err;
      }

      return jsonResponse(request, env, 200, {
        status: nextStatus === "PENDING" ? "attempt_failed_kept_pending" : `marked_${nextStatus.toLowerCase()}`,
        orderId,
      });
    }

    if (eventType === "PAYMENT_USER_DROPPED_WEBHOOK") {
      // Keep order PENDING so user can retry or complete payment; never unlock!
      const recorded = await firestore.createDocumentIfAbsent(`webhook_events/${eventId}`, {
        eventId,
        eventType,
        orderId,
        cfPaymentId,
        outcome: "USER_DROPPED_KEPT_PENDING",
        processedAt: nowTs,
      });
      if (!recorded.created) {
        return jsonResponse(request, env, 200, { status: "duplicate_ignored", eventId });
      }
      return jsonResponse(request, env, 200, { status: "kept_pending", orderId });
    }

    await firestore.createDocumentIfAbsent(`webhook_events/${eventId}`, {
      eventId,
      eventType,
      orderId,
      cfPaymentId,
      outcome: "UNHANDLED_EVENT",
      processedAt: nowTs,
    });
    return jsonResponse(request, env, 200, { status: "ignored_event", eventType });
  }

  return {
    async fetch(request, env) {
      const url = new URL(request.url);
      const path = url.pathname.replace(/\/+$/, "") || "/";

      if (request.method === "OPTIONS") {
        return new Response(null, {
          status: 204,
          headers: buildCorsHeaders(request, env),
        });
      }

      try {
        if (request.method === "GET" && path === "/health") {
          const configStatus = validateWorkerRuntimeConfig(env);
          return jsonResponse(request, env, configStatus.valid ? 200 : 503, {
            ok: configStatus.valid,
            service: "edusangam-payment",
            environment: configStatus.environment,
            configValid: configStatus.valid,
            cashfreeConfigured: configStatus.cashfreeConfigured,
            firebaseConfigured: configStatus.firebaseConfigured,
            issues: configStatus.issues,
          });
        }

        if (request.method === "POST" && path === "/api/payments/create-order") {
          return await handleCreateOrder(request, env);
        }

        if (request.method === "POST" && path === "/api/payments/verify-order") {
          return await handleVerifyOrder(request, env);
        }

        if (request.method === "POST" && path === "/api/payments/webhook") {
          return await handleCashfreeWebhook(request, env);
        }

        return jsonResponse(request, env, 404, {
          error: "NOT_FOUND",
          message: "Unknown payment endpoint.",
        });
      } catch (err) {
        const status = Number(err?.statusCode) || 500;
        const code = err?.code || (status === 401 ? "UNAUTHORIZED" : "INTERNAL_ERROR");
        safeLogError(path, err);
        return jsonResponse(request, env, status, {
          error: code,
          message:
            status >= 500 && code === "INTERNAL_ERROR"
              ? "Payment backend encountered an unexpected error."
              : err?.message || "Payment request could not be completed.",
        });
      }
    },
  };
}

export default createWorkerHandler();
