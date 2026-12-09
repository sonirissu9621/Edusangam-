/**
 * EduSangam Cashfree Payment Gateway Cloudflare Worker (`edusangam-payment`)
 *
 * Endpoints:
 *   GET  /health                     -> Health & configuration readiness check (never leaks secrets)
 *   POST /api/payments/create-order  -> Firebase-authenticated Cashfree PG order creation
 *   GET  /api/payments/checkout      -> Cashfree Hosted Web Checkout launcher (JS SDK v3) for APK/Web
 *   GET  /api/payments/return        -> Post-payment return page redirecting back to EduSangam app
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
  timingSafeEqualStrings,
  validateCashfreeVerifiedPayment,
  validateCustomerDetails,
  validateWorkerRuntimeConfig,
  verifyCashfreeWebhookSignature,
} from "./cashfree.js";
import { sendFcmMessage, sendFcmMulticast } from "./fcm.js";

const ID_PATTERN = /^[a-zA-Z0-9_-]{2,128}$/;
const PAYMENT_REF_PATTERN = /^PAYREF_[A-F0-9]{12}$/i;
const ANDROID_APP_PACKAGE = "com.aistudio.edusangam.kqxvmr";
const BOOTSTRAPPED_SUPER_ADMIN_EMAIL = "rishabhsoni962@gmail.com";
const ALL_STUDENTS_FCM_TOPIC = "edusangam_all_students";
const ALLOWED_AUDIENCE_TYPES = new Set(["ALL", "GROUP", "INDIVIDUAL"]);
const ALLOWED_DESTINATION_TYPES = new Set(["NONE", "PDF", "COURSE", "PAGE", "ANNOUNCEMENT"]);
const MAX_JSON_BODY_BYTES = 16 * 1024; // 16 KB
const MAX_PUSH_BODY_BYTES = 64 * 1024; // 64 KB (supports up to 500 target UIDs)
const MAX_WEBHOOK_BODY_BYTES = 256 * 1024; // 256 KB
const MAX_PDF_UPLOAD_BYTES = 25 * 1024 * 1024; // 25 MB raw PDF safety bound
const R2_STORAGE_URI_PREFIX = "r2://edusangam-pdfs/";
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
    headers["Access-Control-Allow-Methods"] = "GET, POST, DELETE, OPTIONS";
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

function escapeHtml(value) {
  return String(value ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

function safeJsonForHtml(obj) {
  return JSON.stringify(obj)
    .replace(/</g, "\\u003c")
    .replace(/>/g, "\\u003e")
    .replace(/&/g, "\\u0026")
    .replace(/\u2028/g, "\\u2028")
    .replace(/\u2029/g, "\\u2029");
}

function resolvePublicWorkerOrigin(request, env) {
  const configured = String(env?.CHECKOUT_RETURN_BASE_URL || "").trim().replace(/\/+$/, "");
  if (configured.startsWith("https://")) {
    return configured;
  }
  return new URL(request.url).origin;
}

function buildAppReturnLinks(orderId) {
  const safeOrderId = ID_PATTERN.test(String(orderId || "")) ? String(orderId) : "";
  const query = safeOrderId ? `?order_id=${encodeURIComponent(safeOrderId)}` : "";
  return {
    deepLinkUrl: `edusangam://payment-return${query}`,
    androidIntentUrl: `intent://payment-return${query}#Intent;scheme=edusangam;package=${ANDROID_APP_PACKAGE};end`,
  };
}

function htmlResponse(status, html, { allowCashfreeSdk = false } = {}) {
  const csp = allowCashfreeSdk
    ? "default-src 'none'; script-src 'unsafe-inline' https://sdk.cashfree.com; connect-src https://api.cashfree.com https://sandbox.cashfree.com https://sdk.cashfree.com; style-src 'unsafe-inline'; frame-src https://*.cashfree.com; form-action https://*.cashfree.com; img-src https://*.cashfree.com data:; base-uri 'none'; frame-ancestors 'none';"
    : "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; base-uri 'none'; frame-ancestors 'none';";

  return new Response(html, {
    status,
    headers: {
      "Content-Type": "text/html; charset=utf-8",
      "Content-Security-Policy": csp,
      "X-Content-Type-Options": "nosniff",
      "X-Frame-Options": "DENY",
      "Cache-Control": "no-store",
      "Referrer-Policy": "strict-origin-when-cross-origin",
    },
  });
}

function buildReturnToAppHtml({
  orderId = "",
  title = "Returning to EduSangam",
  subtitle = "Opening EduSangam to verify your payment securely with our server. Your PDF unlocks only after server-side confirmation.",
  autoRedirect = true,
  isError = false,
}) {
  const safeOrderId = ID_PATTERN.test(String(orderId || "")) ? String(orderId) : "";
  const { deepLinkUrl, androidIntentUrl } = buildAppReturnLinks(safeOrderId);
  const configJson = safeJsonForHtml({ deepLinkUrl, autoRedirect });

  return `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>${escapeHtml(title)} - EduSangam</title>
  <style>
    * { box-sizing: border-box; }
    body { margin: 0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; background: #F4F7FB; color: #0B1F3A; min-height: 100vh; display: flex; align-items: center; justify-content: center; padding: 20px; }
    .card { width: 100%; max-width: 420px; background: #FFFFFF; border-radius: 18px; padding: 24px; box-shadow: 0 10px 30px rgba(11, 31, 58, 0.08); border: 1px solid #DCE5F2; text-align: center; }
    .badge { display: inline-block; padding: 5px 12px; border-radius: 999px; font-size: 12px; font-weight: 700; letter-spacing: 0.4px; margin-bottom: 14px; background: ${isError ? "#FDECEC" : "#E8F1FD"}; color: ${isError ? "#B42318" : "#153E75"}; }
    h1 { margin: 0 0 10px; font-size: 20px; }
    p { margin: 0 0 18px; font-size: 14px; line-height: 1.5; color: #475467; }
    .order { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 12px; color: #153E75; background: #F0F5FC; padding: 8px 12px; border-radius: 10px; margin-bottom: 18px; word-break: break-all; }
    .btn { display: block; width: 100%; padding: 14px 16px; border-radius: 12px; text-decoration: none; font-weight: 700; font-size: 15px; background: #153E75; color: #FFFFFF; margin-bottom: 10px; }
    .btn-alt { display: block; width: 100%; padding: 12px 16px; border-radius: 12px; text-decoration: none; font-weight: 600; font-size: 14px; background: #FFFFFF; color: #153E75; border: 1px solid #C5D5EA; }
  </style>
</head>
<body>
  <main class="card">
    <div class="badge">EDUSANGAM SECURE PAYMENT</div>
    <h1>${escapeHtml(title)}</h1>
    <p>${escapeHtml(subtitle)}</p>
    ${safeOrderId ? `<div class="order">Order ID: ${escapeHtml(safeOrderId)}</div>` : ""}
    <a class="btn" href="${escapeHtml(androidIntentUrl)}">Return to EduSangam App</a>
    <a class="btn-alt" href="${escapeHtml(deepLinkUrl)}">Open via App Link</a>
  </main>
  <script id="edusangam-return-config" type="application/json">${configJson}</script>
  <script>
    (function () {
      try {
        var el = document.getElementById("edusangam-return-config");
        var cfg = el ? JSON.parse(el.textContent || "{}") : {};
        if (cfg.autoRedirect && typeof cfg.deepLinkUrl === "string" && cfg.deepLinkUrl.indexOf("edusangam://") === 0) {
          setTimeout(function () {
            window.location.replace(cfg.deepLinkUrl);
          }, 250);
        }
      } catch (_) {}
    })();
  </script>
</body>
</html>`;
}

function buildHostedCheckoutHtml({
  orderId,
  materialTitle,
  amountInr,
  paymentSessionId,
  cfEnvironment,
}) {
  const mode = String(cfEnvironment || "").toUpperCase() === "PRODUCTION" ? "production" : "sandbox";
  const { androidIntentUrl, deepLinkUrl } = buildAppReturnLinks(orderId);
  const configJson = safeJsonForHtml({
    paymentSessionId,
    mode,
  });

  return `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>EduSangam Secure Checkout</title>
  <style>
    * { box-sizing: border-box; }
    body { margin: 0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; background: #F4F7FB; color: #0B1F3A; min-height: 100vh; display: flex; align-items: center; justify-content: center; padding: 20px; }
    .card { width: 100%; max-width: 430px; background: #FFFFFF; border-radius: 18px; padding: 24px; box-shadow: 0 10px 30px rgba(11, 31, 58, 0.08); border: 1px solid #DCE5F2; text-align: center; }
    .badge { display: inline-block; padding: 5px 12px; border-radius: 999px; font-size: 12px; font-weight: 700; background: #FEF3C7; color: #92400E; margin-bottom: 14px; }
    h1 { margin: 0 0 8px; font-size: 20px; }
    .amount { font-size: 28px; font-weight: 800; color: #153E75; margin: 10px 0; }
    .meta { font-size: 13px; color: #475467; margin-bottom: 16px; line-height: 1.45; }
    .order { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 12px; color: #153E75; background: #F0F5FC; padding: 8px 12px; border-radius: 10px; margin-bottom: 16px; word-break: break-all; }
    .status { font-size: 13px; color: #153E75; background: #E8F1FD; padding: 10px 12px; border-radius: 10px; margin-bottom: 16px; }
    .status.error { color: #B42318; background: #FDECEC; }
    .btn { display: block; width: 100%; border: 0; cursor: pointer; padding: 14px 16px; border-radius: 12px; font-weight: 700; font-size: 15px; background: #153E75; color: #FFFFFF; margin-bottom: 10px; text-decoration: none; }
    .btn:disabled { opacity: 0.6; cursor: wait; }
    .btn-alt { display: block; width: 100%; padding: 12px 16px; border-radius: 12px; text-decoration: none; font-weight: 600; font-size: 14px; background: #FFFFFF; color: #153E75; border: 1px solid #C5D5EA; }
  </style>
</head>
<body>
  <main class="card">
    <div class="badge">CASHFREE HOSTED CHECKOUT • ${escapeHtml(mode.toUpperCase())}</div>
    <h1>${escapeHtml(materialTitle || "EduSangam Study Material")}</h1>
    <div class="amount">&#8377;${escapeHtml(String(amountInr))}</div>
    <div class="meta">Pay securely via UPI, Cards, NetBanking, or Wallets. After payment, you will return to EduSangam for automatic server verification.</div>
    <div class="order">Order ID: ${escapeHtml(orderId)}</div>
    <div id="cf-status" class="status">Launching Cashfree Secure Checkout&hellip;</div>
    <button id="cf-pay-btn" type="button" class="btn">Continue to Cashfree Payment</button>
    <a class="btn-alt" href="${escapeHtml(androidIntentUrl)}" data-fallback="${escapeHtml(deepLinkUrl)}">Back to EduSangam App</a>
  </main>
  <script id="cf-checkout-config" type="application/json">${configJson}</script>
  <script src="https://sdk.cashfree.com/js/v3/cashfree.js"></script>
  <script>
    (function () {
      var statusEl = document.getElementById("cf-status");
      var payBtn = document.getElementById("cf-pay-btn");
      var cfgEl = document.getElementById("cf-checkout-config");
      var cfg = {};
      try {
        cfg = JSON.parse((cfgEl && cfgEl.textContent) || "{}");
      } catch (_) {}

      function setStatus(text, isError) {
        if (!statusEl) return;
        statusEl.textContent = text;
        statusEl.className = isError ? "status error" : "status";
      }

      function startCheckout() {
        if (typeof window.Cashfree !== "function") {
          setStatus("Could not load Cashfree checkout script. Please check your internet connection and tap Continue.", true);
          return;
        }
        if (!cfg.paymentSessionId) {
          setStatus("Missing payment session. Please return to EduSangam and create a fresh order.", true);
          return;
        }
        try {
          if (payBtn) payBtn.disabled = true;
          setStatus("Redirecting to Cashfree Secure Payment page...", false);
          var cashfree = window.Cashfree({ mode: cfg.mode === "production" ? "production" : "sandbox" });
          cashfree.checkout({
            paymentSessionId: cfg.paymentSessionId,
            redirectTarget: "_self"
          }).then(function (result) {
            if (payBtn) payBtn.disabled = false;
            if (result && result.error && result.error.message) {
              setStatus("Cashfree Checkout Error: " + String(result.error.message), true);
            }
          }).catch(function (err) {
            if (payBtn) payBtn.disabled = false;
            setStatus("Unable to open Cashfree Checkout: " + String((err && err.message) || "Please try again."), true);
          });
        } catch (err) {
          if (payBtn) payBtn.disabled = false;
          setStatus("Unable to initialize Cashfree Checkout: " + String((err && err.message) || "Please try again."), true);
        }
      }

      if (payBtn) {
        payBtn.addEventListener("click", startCheckout);
      }
      window.addEventListener("load", function () {
        setTimeout(startCheckout, 150);
      });
    })();
  </script>
</body>
</html>`;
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
  sendFcmMessageImpl = null,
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

    const publicOrigin = resolvePublicWorkerOrigin(request, env);
    const returnUrl = `${publicOrigin}/api/payments/return?order_id={order_id}`;
    const checkoutUrl = `${publicOrigin}/api/payments/checkout?orderId=${encodeURIComponent(orderId)}&ref=${encodeURIComponent(paymentReference)}`;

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
        returnUrl,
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
      checkoutUrl,
      amountInr,
      currency: "INR",
      materialId,
      materialTitle,
      status: "PENDING",
      expiresAt: expiresIso,
    });
  }

  /**
   * GET /api/payments/checkout?orderId=<orderId>&ref=<paymentReference>
   * Hosted Web Checkout launcher using Cashfree official JS SDK v3 (`redirectTarget: "_self"`).
   * Enables real Cashfree Production/Sandbox payments from direct APK installs without Play Store SDK locks.
   * Never trusts query params for session ID or environment — reads authoritative order data from Firestore.
   */
  async function handleHostedCheckout(request, env) {
    const clientIp = request.headers.get("CF-Connecting-IP") || "unknown";
    checkRateLimit(`checkout:${clientIp}`, 60, nowMsImpl());

    const url = new URL(request.url);
    const orderId = String(url.searchParams.get("orderId") || "").trim();
    const ref = String(url.searchParams.get("ref") || "").trim();

    if (!ID_PATTERN.test(orderId) || !PAYMENT_REF_PATTERN.test(ref)) {
      return htmlResponse(
        400,
        buildReturnToAppHtml({
          title: "Invalid Checkout Link",
          subtitle: "This payment checkout link is invalid or incomplete. Please return to EduSangam and start checkout again.",
          autoRedirect: false,
          isError: true,
        })
      );
    }

    const firestore = getFirestore(env);
    const txnDoc = await firestore.getDocument(`transactions/${orderId}`);
    if (!txnDoc.exists || !txnDoc.data) {
      return htmlResponse(
        404,
        buildReturnToAppHtml({
          title: "Payment Order Not Found",
          subtitle: "We could not find this payment order. Please return to EduSangam and create a fresh order.",
          autoRedirect: false,
          isError: true,
        })
      );
    }

    const txn = txnDoc.data;
    const storedRef = String(txn.paymentReference || "").trim();
    if (!storedRef || !timingSafeEqualStrings(storedRef.toUpperCase(), ref.toUpperCase())) {
      return htmlResponse(
        403,
        buildReturnToAppHtml({
          title: "Unauthorized Checkout Link",
          subtitle: "This checkout link could not be verified. Please return to EduSangam and tap Pay Now again.",
          autoRedirect: false,
          isError: true,
        })
      );
    }

    if (txn.status === "SUCCESS") {
      return htmlResponse(
        200,
        buildReturnToAppHtml({
          orderId,
          title: "Payment Already Verified",
          subtitle: "This payment is already verified on our server. Returning to EduSangam so you can open your unlocked PDF.",
          autoRedirect: true,
          isError: false,
        })
      );
    }

    const expiresMs = txn.expiresAt ? Date.parse(String(txn.expiresAt)) : NaN;
    const isExpired = Number.isFinite(expiresMs) && expiresMs <= nowMsImpl();
    const sessionId = String(txn.paymentSessionId || "").trim();
    const cfEnv = String(txn.cfEnvironment || "").trim().toUpperCase();

    if (
      txn.status !== "PENDING" ||
      isExpired ||
      !sessionId ||
      (cfEnv !== "SANDBOX" && cfEnv !== "PRODUCTION")
    ) {
      return htmlResponse(
        410,
        buildReturnToAppHtml({
          orderId,
          title: "Payment Session Expired",
          subtitle: "This payment order is no longer active. Please return to EduSangam and tap Create Fresh Payment Order.",
          autoRedirect: false,
          isError: true,
        })
      );
    }

    return htmlResponse(
      200,
      buildHostedCheckoutHtml({
        orderId,
        materialTitle: String(txn.materialTitle || "EduSangam Study Material").slice(0, 200),
        amountInr: Number(txn.amountInr) || 0,
        paymentSessionId: sessionId,
        cfEnvironment: cfEnv,
      }),
      { allowCashfreeSdk: true }
    );
  }

  /**
   * GET /api/payments/return?order_id=<orderId>
   * Cashfree redirects here after hosted checkout finishes.
   * NEVER unlocks or trusts query parameters as proof of payment — simply bounces the user
   * back to the EduSangam app so the app triggers server-side `/api/payments/verify-order`.
   */
  function handleCheckoutReturn(request) {
    const url = new URL(request.url);
    const rawOrderId = String(
      url.searchParams.get("order_id") || url.searchParams.get("orderId") || ""
    ).trim();
    const validOrderId = ID_PATTERN.test(rawOrderId) ? rawOrderId : "";

    return htmlResponse(
      200,
      buildReturnToAppHtml({
        orderId: validOrderId,
        title: "Payment Step Completed",
        subtitle:
          "Returning you to EduSangam to verify payment status with our server. Your PDF unlocks automatically once verified.",
        autoRedirect: true,
        isError: false,
      })
    );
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

  /**
   * POST /api/notifications/broadcast (and legacy alias POST /sendBroadcastNotification)
   * Admin-only FCM push dispatcher so Admin announcements appear directly in Android
   * notification bars even when EduSangam is closed or in the background.
   */
  async function handleAdminBroadcastPush(request, env) {
    const firestore = getFirestore(env);
    const { verifiedToken, userData } = await resolveAuthenticatedActiveUser(request, env, firestore);

    const callerEmail = String(verifiedToken.email || userData.email || "").trim().toLowerCase();
    const callerRole = String(userData.role || "").trim().toLowerCase();
    const isBootstrappedSuperAdmin =
      callerEmail === BOOTSTRAPPED_SUPER_ADMIN_EMAIL && verifiedToken.emailVerified === true;
    const isAuthorizedAdmin =
      isBootstrappedSuperAdmin || callerRole === "super_admin" || callerRole === "admin";

    if (!isAuthorizedAdmin) {
      return jsonResponse(request, env, 403, {
        error: "ADMIN_REQUIRED",
        message: "Only authorized EduSangam administrators can dispatch push notifications.",
      });
    }

    const clientIp = request.headers.get("CF-Connecting-IP") || "unknown";
    checkRateLimit(`push:${verifiedToken.uid}:${clientIp}`, 15, nowMsImpl());

    const body = await parseJsonBody(request, MAX_PUSH_BODY_BYTES);
    const title = String(body.title || "").trim().slice(0, 160);
    const message = String(body.message || body.body || "").trim().slice(0, 1000);
    if (!title || !message) {
      return jsonResponse(request, env, 400, {
        error: "INVALID_NOTIFICATION",
        message: "Notification title and message are required.",
      });
    }

    const rawNotificationId = String(body.notificationId || "").trim();
    const notificationId = ID_PATTERN.test(rawNotificationId) ? rawNotificationId : "";
    const rawAudience = String(body.audienceType || "ALL").trim().toUpperCase();
    const audienceType = ALLOWED_AUDIENCE_TYPES.has(rawAudience) ? rawAudience : "ALL";
    const rawDestType = String(body.destinationType || "NONE").trim().toUpperCase();
    const destinationType = ALLOWED_DESTINATION_TYPES.has(rawDestType) ? rawDestType : "NONE";
    const destinationId = String(body.destinationId || "").trim().slice(0, 160);
    const destinationLabel = String(body.destinationLabel || "").trim().slice(0, 160);

    const rawTargetUids = Array.isArray(body.targetUids) ? body.targetUids : [];
    let targetUids = Array.from(
      new Set(
        rawTargetUids
          .map((uid) => String(uid || "").trim())
          .filter((uid) => ID_PATTERN.test(uid))
      )
    ).slice(0, 500);

    if (targetUids.length === 0 && audienceType === "ALL" && typeof firestore.listDocuments === "function") {
      const listedUsers = await firestore.listDocuments("users", { pageSize: 300 });
      targetUids = (listedUsers.documents || [])
        .filter((d) => String(d?.data?.accountStatus || "active").toLowerCase() !== "suspended")
        .map((d) => d.id)
        .filter((uid) => ID_PATTERN.test(uid))
        .slice(0, 500);
    }

    const collectedTokens = [];
    if (typeof firestore.listDocuments === "function" && targetUids.length > 0) {
      const batchSize = 10;
      for (let i = 0; i < targetUids.length; i += batchSize) {
        const uidChunk = targetUids.slice(i, i + batchSize);
        const tokenLists = await Promise.all(
          uidChunk.map(async (uid) => {
            try {
              const res = await firestore.listDocuments(`users/${uid}/fcm_tokens`, { pageSize: 20 });
              return (res.documents || [])
                .map((d) => String(d?.data?.token || "").trim())
                .filter((tok) => tok.length >= 20);
            } catch {
              return [];
            }
          })
        );
        for (const list of tokenLists) {
          for (const tok of list) collectedTokens.push(tok);
        }
      }
    }

    const pushData = {
      notificationId: notificationId || `push_${nowMsImpl()}`,
      destinationType,
      destinationId,
      destinationLabel,
      edusangam_dest_type: destinationType,
      edusangam_dest_id: destinationId,
    };

    let pushSentCount = 0;
    let pushFailedCount = 0;
    let deliveredViaTopic = false;

    if (collectedTokens.length > 0) {
      const multicast = await sendFcmMulticast(
        env,
        {
          tokens: collectedTokens,
          title,
          body: message,
          data: pushData,
        },
        { fetchImpl, sendFcmMessageImpl }
      );
      pushSentCount = multicast.sentCount;
      pushFailedCount = multicast.failedCount;
    } else if (audienceType === "ALL") {
      const topicSender = sendFcmMessageImpl
        ? sendFcmMessageImpl(env, {
            topic: ALL_STUDENTS_FCM_TOPIC,
            title,
            body: message,
            data: pushData,
          })
        : sendFcmMessage(
            env,
            {
              topic: ALL_STUDENTS_FCM_TOPIC,
              title,
              body: message,
              data: pushData,
            },
            { fetchImpl }
          );
      const topicResult = await topicSender;
      if (topicResult?.ok) {
        pushSentCount = 1;
        deliveredViaTopic = true;
      } else {
        pushFailedCount = 1;
      }
    }

    if (notificationId) {
      try {
        await firestore.updateDocument(`notifications/${notificationId}`, {
          pushSentCount,
          pushFailedCount,
          updatedAt: firestoreTimestamp(new Date(nowMsImpl()).toISOString()),
        });
      } catch {
        // Best-effort metrics update; push delivery result still returned cleanly
      }
    }

    return jsonResponse(request, env, 200, {
      ok: true,
      notificationId,
      audienceType,
      pushSentCount,
      pushFailedCount,
      deliveredViaTopic,
    });
  }

  async function isAuthorizedAdminCaller(verifiedToken, userData, firestore) {
    const callerEmail = String(verifiedToken.email || userData?.email || "").trim().toLowerCase();
    const callerRole = String(userData?.role || "").trim().toLowerCase();
    if (callerEmail === BOOTSTRAPPED_SUPER_ADMIN_EMAIL && verifiedToken.emailVerified === true) {
      return true;
    }
    if (callerRole === "super_admin" || callerRole === "admin") {
      return true;
    }
    try {
      const adminDoc = await firestore.getDocument(`admins/${verifiedToken.uid}`);
      return Boolean(adminDoc?.exists);
    } catch {
      return false;
    }
  }

  async function computeSha256Hex(arrayBuffer) {
    const digest = await crypto.subtle.digest("SHA-256", arrayBuffer);
    return Array.from(new Uint8Array(digest), (b) => b.toString(16).padStart(2, "0")).join("");
  }

  function resolveValidatedR2PdfKey(rawMaterialId) {
    const cleanId = String(rawMaterialId || "").trim();
    if (!ID_PATTERN.test(cleanId)) {
      return null;
    }
    return {
      materialId: cleanId,
      objectKey: `pdfs/${cleanId}.pdf`,
      storagePath: `${R2_STORAGE_URI_PREFIX}pdfs/${cleanId}.pdf`,
    };
  }

  /**
   * POST /api/pdfs/upload?materialId=<id>
   * Super Admin-only raw PDF upload directly into Cloudflare R2 (`env.PDF_BUCKET`).
   * Consumes ZERO Firestore write units for PDF binary storage.
   */
  async function handleAdminPdfUpload(request, env) {
    const firestore = getFirestore(env);
    const { verifiedToken, userData } = await resolveAuthenticatedActiveUser(request, env, firestore);
    const isAdmin = await isAuthorizedAdminCaller(verifiedToken, userData, firestore);
    if (!isAdmin) {
      return jsonResponse(request, env, 403, {
        error: "ADMIN_REQUIRED",
        message: "Only authorized EduSangam administrators can upload PDF files.",
      });
    }

    if (!env?.PDF_BUCKET || typeof env.PDF_BUCKET.put !== "function") {
      return jsonResponse(request, env, 503, {
        error: "R2_NOT_CONFIGURED",
        message:
          "Cloudflare R2 bucket 'edusangam-pdfs' (binding PDF_BUCKET) is not connected on the Worker yet.",
      });
    }

    const url = new URL(request.url);
    const resolved = resolveValidatedR2PdfKey(url.searchParams.get("materialId"));
    if (!resolved) {
      return jsonResponse(request, env, 400, {
        error: "INVALID_MATERIAL_ID",
        message: "A valid materialId query parameter is required.",
      });
    }

    const clientIp = request.headers.get("CF-Connecting-IP") || "unknown";
    checkRateLimit(`pdf_upload:${verifiedToken.uid}:${clientIp}`, 30, nowMsImpl());

    const declaredLength = Number(request.headers.get("Content-Length") || 0);
    if (Number.isFinite(declaredLength) && declaredLength > MAX_PDF_UPLOAD_BYTES) {
      return jsonResponse(request, env, 413, {
        error: "PDF_TOO_LARGE",
        message: "PDF exceeds the 25 MB maximum upload limit.",
      });
    }

    const rawBuffer = await request.arrayBuffer();
    const bytes = new Uint8Array(rawBuffer);
    if (bytes.byteLength < 8) {
      return jsonResponse(request, env, 400, {
        error: "INVALID_PDF",
        message: "Uploaded file is empty or too small to be a valid PDF.",
      });
    }
    if (bytes.byteLength > MAX_PDF_UPLOAD_BYTES) {
      return jsonResponse(request, env, 413, {
        error: "PDF_TOO_LARGE",
        message: "PDF exceeds the 25 MB maximum upload limit.",
      });
    }
    // Verify genuine %PDF magic header bytes
    if (bytes[0] !== 0x25 || bytes[1] !== 0x50 || bytes[2] !== 0x44 || bytes[3] !== 0x46) {
      return jsonResponse(request, env, 400, {
        error: "INVALID_PDF",
        message: "Uploaded file is not a valid PDF document (missing %PDF header).",
      });
    }

    const sha256 = await computeSha256Hex(rawBuffer);
    await env.PDF_BUCKET.put(resolved.objectKey, rawBuffer, {
      httpMetadata: {
        contentType: "application/pdf",
      },
      customMetadata: {
        materialId: resolved.materialId,
        uploadedBy: verifiedToken.uid,
        sha256,
      },
    });

    return jsonResponse(request, env, 200, {
      ok: true,
      materialId: resolved.materialId,
      storagePath: resolved.storagePath,
      sizeBytes: bytes.byteLength,
      sha256,
    });
  }

  function isBaStudentProgrammePref(programmePref) {
    const normalized = String(programmePref || "").trim().toLowerCase();
    if (!normalized) return false;
    if (/(b\.?\s?sc|science)/i.test(normalized)) return false;
    return /(bachelor of arts|\(ba\)|^ba$|^ba[^a-z]|[^a-z]ba$|[^a-z]ba[^a-z]|b\.a\.?)/i.test(normalized);
  }

  /**
   * GET /api/pdfs/download?materialId=<id>[&source=free_library]
   * Zero-trust entitlement-gated PDF streaming from Cloudflare R2 (`env.PDF_BUCKET`).
   * - Default (`study_materials`): Grants access ONLY to Super Admin, published FREE PYQ,
   *   or active student holding a verified SUCCESS purchase document for this materialId.
   * - `source=free_library` (`free_library_materials`): Grants access ONLY to Super Admin
   *   or active BA students for enabled Free Study Material Library PDFs (ZERO purchase check).
   */
  async function handleAuthorizedPdfDownload(request, env) {
    const firestore = getFirestore(env);
    const { verifiedToken, userData } = await resolveAuthenticatedActiveUser(request, env, firestore);

    if (!env?.PDF_BUCKET || typeof env.PDF_BUCKET.get !== "function") {
      return jsonResponse(request, env, 503, {
        error: "R2_NOT_CONFIGURED",
        message: "Cloudflare R2 PDF vault is not configured on the backend.",
      });
    }

    const url = new URL(request.url);
    const resolved = resolveValidatedR2PdfKey(url.searchParams.get("materialId"));
    if (!resolved) {
      return jsonResponse(request, env, 400, {
        error: "INVALID_MATERIAL_ID",
        message: "A valid materialId query parameter is required.",
      });
    }

    const clientIp = request.headers.get("CF-Connecting-IP") || "unknown";
    checkRateLimit(`pdf_download:${verifiedToken.uid}:${clientIp}`, 40, nowMsImpl());

    const source = String(url.searchParams.get("source") || "").trim().toLowerCase();
    const isAdmin = await isAuthorizedAdminCaller(verifiedToken, userData, firestore);

    if (source === "free_library") {
      const freeDoc = await firestore.getDocument(`free_library_materials/${resolved.materialId}`);
      if (!freeDoc?.exists || !freeDoc.data) {
        return jsonResponse(request, env, 404, {
          error: "MATERIAL_NOT_FOUND",
          message: "Requested free study material could not be found.",
        });
      }
      if (!isAdmin) {
        if (!isBaStudentProgrammePref(userData?.programmePref)) {
          return jsonResponse(request, env, 403, {
            error: "BA_ONLY_LIBRARY",
            message: "Free Study Material Library is available exclusively to BA students.",
          });
        }
        if (freeDoc.data.enabled !== true) {
          return jsonResponse(request, env, 403, {
            error: "ACCESS_DENIED",
            message: "This free study material is currently unavailable.",
          });
        }
      }
    } else {
      const materialDoc = await firestore.getDocument(`study_materials/${resolved.materialId}`);
      if (!materialDoc?.exists || !materialDoc.data) {
        return jsonResponse(request, env, 404, {
          error: "MATERIAL_NOT_FOUND",
          message: "Requested study material could not be found.",
        });
      }

      if (!isAdmin) {
        const mat = materialDoc.data;
        if (mat.published !== true) {
          return jsonResponse(request, env, 403, {
            error: "ACCESS_DENIED",
            message: "This study material is not published.",
          });
        }
        const isFreeMaterial = mat.isFree === true && Number(mat.priceInr) === 0;
        if (!isFreeMaterial) {
          const purchaseDoc = await firestore.getDocument(
            `users/${verifiedToken.uid}/purchases/${resolved.materialId}`
          );
          const isUnlocked =
            Boolean(purchaseDoc?.exists) &&
            String(purchaseDoc?.data?.paymentStatus || "").toUpperCase() === "SUCCESS";
          if (!isUnlocked) {
            return jsonResponse(request, env, 403, {
              error: "PURCHASE_REQUIRED",
              message: "Access denied. Verified purchase is required to open this protected PDF.",
            });
          }
        }
      }
    }

    const r2Object = await env.PDF_BUCKET.get(resolved.objectKey);
    if (!r2Object) {
      return jsonResponse(request, env, 404, {
        error: "PDF_FILE_NOT_FOUND",
        message: "Protected PDF binary could not be found in Cloudflare R2 vault.",
      });
    }

    const headers = new Headers({
      "Content-Type": "application/pdf",
      "Cache-Control": "private, no-store",
      "X-Content-Type-Options": "nosniff",
      "Referrer-Policy": "no-referrer",
      "X-EduSangam-Material-Id": resolved.materialId,
    });
    if (source === "free_library") {
      headers.set("X-EduSangam-Library-Source", "free_library");
    }
    if (Number.isFinite(Number(r2Object.size)) && Number(r2Object.size) > 0) {
      headers.set("Content-Length", String(r2Object.size));
    }
    return new Response(r2Object.body, { status: 200, headers });
  }

  /**
   * DELETE /api/pdfs/delete?materialId=<id>
   * Super Admin-only cleanup of a PDF binary stored in Cloudflare R2.
   */
  async function handleAdminPdfDelete(request, env) {
    const firestore = getFirestore(env);
    const { verifiedToken, userData } = await resolveAuthenticatedActiveUser(request, env, firestore);
    const isAdmin = await isAuthorizedAdminCaller(verifiedToken, userData, firestore);
    if (!isAdmin) {
      return jsonResponse(request, env, 403, {
        error: "ADMIN_REQUIRED",
        message: "Only authorized EduSangam administrators can delete PDF files.",
      });
    }

    if (!env?.PDF_BUCKET || typeof env.PDF_BUCKET.delete !== "function") {
      return jsonResponse(request, env, 503, {
        error: "R2_NOT_CONFIGURED",
        message: "Cloudflare R2 PDF vault is not configured on the backend.",
      });
    }

    const url = new URL(request.url);
    const resolved = resolveValidatedR2PdfKey(url.searchParams.get("materialId"));
    if (!resolved) {
      return jsonResponse(request, env, 400, {
        error: "INVALID_MATERIAL_ID",
        message: "A valid materialId query parameter is required.",
      });
    }

    await env.PDF_BUCKET.delete(resolved.objectKey);
    return jsonResponse(request, env, 200, {
      ok: true,
      materialId: resolved.materialId,
      deleted: true,
    });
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
            hostedWebCheckout: true,
            fcmBroadcastPush: true,
            r2PdfStorage: Boolean(env?.PDF_BUCKET),
            configValid: configStatus.valid,
            cashfreeConfigured: configStatus.cashfreeConfigured,
            firebaseConfigured: configStatus.firebaseConfigured,
            issues: configStatus.issues,
          });
        }

        if (request.method === "GET" && path === "/api/payments/checkout") {
          return await handleHostedCheckout(request, env);
        }

        if (request.method === "GET" && path === "/api/payments/return") {
          return handleCheckoutReturn(request);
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

        if (
          request.method === "POST" &&
          (path === "/api/notifications/broadcast" || path === "/sendBroadcastNotification")
        ) {
          return await handleAdminBroadcastPush(request, env);
        }

        if (request.method === "POST" && path === "/api/pdfs/upload") {
          return await handleAdminPdfUpload(request, env);
        }

        if (request.method === "GET" && path === "/api/pdfs/download") {
          return await handleAuthorizedPdfDownload(request, env);
        }

        if (request.method === "DELETE" && path === "/api/pdfs/delete") {
          return await handleAdminPdfDelete(request, env);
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
