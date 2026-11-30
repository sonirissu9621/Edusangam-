/**
 * Cashfree Payment Gateway REST API client (API version 2023-08-01),
 * official webhook signature verifier, strict payment & customer validator,
 * environment/credential isolation guard, and canonical EduSangam purchase record builder.
 *
 * Security guarantees:
 * - Credentials (CASHFREE_APP_ID / CASHFREE_SECRET_KEY) exist strictly on the Worker.
 * - Sandbox and Production keys cannot be mixed across environments.
 * - Customer phone numbers are strictly validated (never substituted with a fake default).
 * - Create Order responses are verified to match requested order_id, amount, and INR currency.
 * - Webhook signatures are verified against the exact raw request body using:
 *     Base64(HMAC-SHA256(x-webhook-timestamp + rawBody, CASHFREE_SECRET_KEY))
 *   with constant-time comparison and replay-window protection.
 * - Payment unlocks require authoritative order_status === "PAID", payment_status === "SUCCESS",
 *   exact order_id, exact INR integer amount, and INR currency.
 */

const VALID_ENVIRONMENTS = new Set(["SANDBOX", "PRODUCTION"]);
const VALID_EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;
const SAFE_ID_PATTERN = /^[a-zA-Z0-9_-]{1,128}$/;

export function parseCashfreeEnv(rawEnv) {
  const cleaned = String(rawEnv ?? "").trim().toUpperCase();
  if (!cleaned) {
    return "SANDBOX";
  }
  if (!VALID_ENVIRONMENTS.has(cleaned)) {
    const err = new Error(
      `Invalid CASHFREE_ENV "${cleaned}". Must be strictly "SANDBOX" or "PRODUCTION".`
    );
    err.statusCode = 500;
    err.code = "INVALID_CASHFREE_ENV";
    throw err;
  }
  return cleaned;
}

// Backwards-compatible alias
export function normalizeCashfreeEnv(rawEnv) {
  return parseCashfreeEnv(rawEnv);
}

export function getCashfreeBaseUrl(rawEnv) {
  return parseCashfreeEnv(rawEnv) === "PRODUCTION"
    ? "https://api.cashfree.com/pg"
    : "https://sandbox.cashfree.com/pg";
}

function looksLikeSandboxKey(appId, secretKey) {
  return (
    /^TEST/i.test(appId) ||
    /^cfsk_ma_test_/i.test(secretKey) ||
    /_test_/i.test(secretKey)
  );
}

function looksLikeProductionKey(secretKey) {
  return /^cfsk_ma_prod_/i.test(secretKey) || /_prod_/i.test(secretKey);
}

/**
 * Ensures Cashfree credentials are present AND match CASHFREE_ENV so Sandbox
 * and Production credentials cannot accidentally be mixed.
 */
export function assertCashfreeCredentialsMatchEnv(env) {
  const environment = parseCashfreeEnv(env?.CASHFREE_ENV);
  const appId = String(env?.CASHFREE_APP_ID || "").trim();
  const secretKey = String(env?.CASHFREE_SECRET_KEY || "").trim();

  if (!appId || !secretKey) {
    const err = new Error(
      "Cashfree credentials (CASHFREE_APP_ID / CASHFREE_SECRET_KEY) are not configured in Cloudflare Worker secrets yet."
    );
    err.statusCode = 503;
    err.code = "CASHFREE_NOT_CONFIGURED";
    throw err;
  }

  if (environment === "PRODUCTION" && looksLikeSandboxKey(appId, secretKey)) {
    const err = new Error(
      "Configuration mismatch: Sandbox Cashfree credentials detected while CASHFREE_ENV is set to PRODUCTION."
    );
    err.statusCode = 500;
    err.code = "CASHFREE_ENV_CREDENTIAL_MISMATCH";
    throw err;
  }

  if (environment === "SANDBOX" && looksLikeProductionKey(secretKey)) {
    const err = new Error(
      "Configuration mismatch: Production Cashfree credentials detected while CASHFREE_ENV is set to SANDBOX."
    );
    err.statusCode = 500;
    err.code = "CASHFREE_ENV_CREDENTIAL_MISMATCH";
    throw err;
  }

  return { environment, appId, secretKey };
}

/**
 * Validates overall Worker runtime configuration without ever exposing secret values.
 */
export function validateWorkerRuntimeConfig(env) {
  const issues = [];
  let environment = "INVALID";
  try {
    environment = parseCashfreeEnv(env?.CASHFREE_ENV);
  } catch {
    issues.push("INVALID_CASHFREE_ENV");
  }

  const projectId = String(env?.FIREBASE_PROJECT_ID || "").trim();
  const databaseId = String(env?.FIREBASE_DATABASE_ID || "").trim();
  const clientEmail = String(env?.FIREBASE_CLIENT_EMAIL || "").trim();
  const privateKey = String(env?.FIREBASE_PRIVATE_KEY || "").trim();

  if (!projectId) issues.push("MISSING_FIREBASE_PROJECT_ID");
  if (!databaseId) issues.push("MISSING_FIREBASE_DATABASE_ID");
  if (!clientEmail || !privateKey) issues.push("MISSING_FIREBASE_SERVICE_ACCOUNT");

  const appId = String(env?.CASHFREE_APP_ID || "").trim();
  const secretKey = String(env?.CASHFREE_SECRET_KEY || "").trim();
  const cashfreeConfigured = Boolean(appId && secretKey);
  if (!cashfreeConfigured) {
    issues.push("MISSING_CASHFREE_SECRETS");
  } else if (environment === "PRODUCTION" && looksLikeSandboxKey(appId, secretKey)) {
    issues.push("CASHFREE_ENV_CREDENTIAL_MISMATCH");
  } else if (environment === "SANDBOX" && looksLikeProductionKey(secretKey)) {
    issues.push("CASHFREE_ENV_CREDENTIAL_MISMATCH");
  }

  const firebaseConfigured = Boolean(projectId && databaseId && clientEmail && privateKey);

  return {
    valid: issues.length === 0,
    environment,
    cashfreeConfigured,
    firebaseConfigured,
    issues,
  };
}

function getCashfreeHeaders(env) {
  const { appId, secretKey } = assertCashfreeCredentialsMatchEnv(env);
  const apiVersion = String(env?.CASHFREE_API_VERSION || "2023-08-01").trim();

  return {
    "Content-Type": "application/json",
    Accept: "application/json",
    "x-api-version": apiVersion,
    "x-client-id": appId,
    "x-client-secret": secretKey,
  };
}

/**
 * Strictly validates an Indian 10-digit mobile number for Cashfree PG.
 * NEVER returns a fake placeholder number like "9999999999".
 * Returns a clean 10-digit string or null if invalid.
 */
export function validateCustomerPhone(rawPhone) {
  const digits = String(rawPhone || "").replace(/\D/g, "");
  let tenDigit = "";
  if (digits.length === 10) {
    tenDigit = digits;
  } else if (digits.length === 11 && digits.startsWith("0")) {
    tenDigit = digits.slice(1);
  } else if (digits.length === 12 && digits.startsWith("91")) {
    tenDigit = digits.slice(2);
  } else {
    return null;
  }

  if (!/^[6-9]\d{9}$/.test(tenDigit)) {
    return null;
  }
  // Reject obvious dummy/repeated digits such as 9999999999 or 8888888888
  if (/^(\d)\1{9}$/.test(tenDigit)) {
    return null;
  }
  return tenDigit;
}

/**
 * Validates customer details before calling Cashfree PG Create Order.
 */
export function validateCustomerDetails({
  customerId,
  customerName,
  customerEmail,
  customerPhone,
}) {
  const cleanId = String(customerId || "").replace(/[^a-zA-Z0-9_-]/g, "_").slice(0, 50);
  if (!cleanId) {
    return {
      valid: false,
      errorCode: "INVALID_CUSTOMER_ID",
      message: "Authenticated student account ID is invalid.",
    };
  }

  const cleanPhone = validateCustomerPhone(customerPhone);
  if (!cleanPhone) {
    return {
      valid: false,
      errorCode: "INVALID_CUSTOMER_PHONE",
      message:
        "Please add a valid 10-digit Indian mobile number in your EduSangam Profile before proceeding to payment.",
    };
  }

  const cleanEmail = String(customerEmail || "").trim().slice(0, 100);
  if (!VALID_EMAIL_PATTERN.test(cleanEmail)) {
    return {
      valid: false,
      errorCode: "INVALID_CUSTOMER_EMAIL",
      message: "A valid email address is required on your EduSangam account to complete payment.",
    };
  }

  const cleanName = String(customerName || "").trim().replace(/\s+/g, " ").slice(0, 100);
  if (cleanName.length < 2) {
    return {
      valid: false,
      errorCode: "INVALID_CUSTOMER_NAME",
      message: "Please update your full name in your EduSangam Profile before proceeding to payment.",
    };
  }

  return {
    valid: true,
    customer: {
      customer_id: cleanId,
      customer_name: cleanName,
      customer_email: cleanEmail,
      customer_phone: cleanPhone,
    },
  };
}

/**
 * Creates a Cashfree PG order strictly server-side using Firestore-verified material pricing.
 * Validates that Cashfree's response matches the requested order_id, amountInr, and INR currency.
 */
export async function createCashfreeOrder(
  env,
  {
    orderId,
    amountInr,
    customer,
    orderNote,
    orderTags,
    returnUrl = "",
  },
  { fetchImpl = fetch } = {}
) {
  const baseUrl = getCashfreeBaseUrl(env.CASHFREE_ENV);
  const headers = getCashfreeHeaders(env);

  if (!Number.isInteger(amountInr) || amountInr < 1 || amountInr > 100000) {
    const err = new Error("Order amount must be a valid integer INR value.");
    err.statusCode = 400;
    err.code = "INVALID_MATERIAL_PRICE";
    throw err;
  }

  const cleanReturnUrl = String(returnUrl || "").trim();
  const payload = {
    order_id: orderId,
    order_amount: amountInr,
    order_currency: "INR",
    customer_details: customer,
    order_note: String(orderNote || "EduSangam Study Material").slice(0, 200),
    order_tags: orderTags || {},
    ...(cleanReturnUrl.startsWith("https://")
      ? { order_meta: { return_url: cleanReturnUrl } }
      : {}),
  };

  const resp = await fetchImpl(`${baseUrl}/orders`, {
    method: "POST",
    headers,
    body: JSON.stringify(payload),
  });

  const text = await resp.text();
  let json = null;
  try {
    json = JSON.parse(text);
  } catch {
    json = null;
  }

  if (!resp.ok || !json) {
    const err = new Error(
      json?.message || `Cashfree Create Order API failed (HTTP ${resp.status}).`
    );
    err.statusCode = resp.status >= 500 ? 503 : 502;
    err.code = "CASHFREE_ORDER_FAILED";
    throw err;
  }

  const returnedOrderId = String(json.order_id || "").trim();
  const paymentSessionId = String(json.payment_session_id || "").trim();
  const cfOrderId = String(json.cf_order_id ?? "").trim();

  if (returnedOrderId !== orderId) {
    const err = new Error("Cashfree returned a mismatched order_id for the newly created order.");
    err.statusCode = 502;
    err.code = "CASHFREE_ORDER_ID_MISMATCH";
    throw err;
  }
  if (!paymentSessionId || !cfOrderId) {
    const err = new Error("Cashfree response was missing required payment_session_id or cf_order_id.");
    err.statusCode = 502;
    err.code = "CASHFREE_INVALID_ORDER_RESPONSE";
    throw err;
  }
  if (
    json.order_amount !== undefined &&
    Math.round(Number(json.order_amount) * 100) !== amountInr * 100
  ) {
    const err = new Error("Cashfree returned an order amount mismatch.");
    err.statusCode = 502;
    err.code = "CASHFREE_ORDER_AMOUNT_MISMATCH";
    throw err;
  }
  if (
    json.order_currency !== undefined &&
    String(json.order_currency).trim().toUpperCase() !== "INR"
  ) {
    const err = new Error("Cashfree returned an unexpected order currency.");
    err.statusCode = 502;
    err.code = "CASHFREE_ORDER_CURRENCY_MISMATCH";
    throw err;
  }

  return {
    cfOrderId,
    orderId: returnedOrderId,
    paymentSessionId,
    orderStatus: String(json.order_status || "ACTIVE").toUpperCase(),
    orderExpiryTime: String(json.order_expiry_time || ""),
  };
}

/**
 * Fetches authoritative order status from Cashfree PG server-side API.
 */
export async function fetchCashfreeOrder(env, orderId, { fetchImpl = fetch } = {}) {
  const baseUrl = getCashfreeBaseUrl(env.CASHFREE_ENV);
  const headers = getCashfreeHeaders(env);

  const resp = await fetchImpl(`${baseUrl}/orders/${encodeURIComponent(orderId)}`, {
    method: "GET",
    headers,
  });

  const text = await resp.text();
  let json = null;
  try {
    json = JSON.parse(text);
  } catch {
    json = null;
  }

  if (!resp.ok || !json) {
    const err = new Error(
      json?.message || `Cashfree Get Order API failed (HTTP ${resp.status}).`
    );
    err.statusCode = resp.status === 404 ? 404 : resp.status >= 500 ? 503 : 502;
    err.code = "CASHFREE_FETCH_ORDER_FAILED";
    err.isTransient = resp.status >= 500 || resp.status === 429;
    throw err;
  }

  return json;
}

/**
 * Fetches all payment attempts for an order from Cashfree PG server-side API.
 */
export async function fetchCashfreeOrderPayments(env, orderId, { fetchImpl = fetch } = {}) {
  const baseUrl = getCashfreeBaseUrl(env.CASHFREE_ENV);
  const headers = getCashfreeHeaders(env);

  const resp = await fetchImpl(`${baseUrl}/orders/${encodeURIComponent(orderId)}/payments`, {
    method: "GET",
    headers,
  });

  const text = await resp.text();
  let json = null;
  try {
    json = JSON.parse(text);
  } catch {
    json = null;
  }

  if (!resp.ok) {
    const err = new Error(
      json?.message || `Cashfree Get Order Payments API failed (HTTP ${resp.status}).`
    );
    err.statusCode = resp.status >= 500 ? 503 : 502;
    err.code = "CASHFREE_FETCH_PAYMENTS_FAILED";
    err.isTransient = resp.status >= 500 || resp.status === 429;
    throw err;
  }

  return Array.isArray(json) ? json : [];
}

function uint8ArrayToBase64(bytes) {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary);
}

export function timingSafeEqualStrings(a, b) {
  const aBytes = new TextEncoder().encode(String(a || ""));
  const bBytes = new TextEncoder().encode(String(b || ""));
  if (aBytes.length !== bBytes.length || aBytes.length === 0) {
    return false;
  }
  let diff = 0;
  for (let i = 0; i < aBytes.length; i++) {
    diff |= aBytes[i] ^ bBytes[i];
  }
  return diff === 0;
}

/**
 * Computes Cashfree's official Base64 HMAC-SHA256 webhook signature over `timestamp + rawBody`.
 * Matches Cashfree PG SDK `PGVerifyWebhookSignature(signature, rawBody, timestamp)`.
 */
export async function computeCashfreeWebhookSignature(rawBody, timestampHeader, secretKey) {
  const signedPayload = `${String(timestampHeader)}${String(rawBody)}`;
  const key = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(String(secretKey)),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const sigBuffer = await crypto.subtle.sign(
    "HMAC",
    key,
    new TextEncoder().encode(signedPayload)
  );
  return uint8ArrayToBase64(new Uint8Array(sigBuffer));
}

/**
 * Verifies a Cashfree PG webhook signature using exact raw request body + x-webhook-timestamp
 * + x-webhook-signature.
 * Protects against replays (rejecting future timestamps > 5m and timestamps older than
 * maxPastSkewMs — default 60m to accommodate legitimate Cashfree delayed retries).
 */
export async function verifyCashfreeWebhookSignature({
  rawBody,
  timestampHeader,
  signatureHeader,
  secretKey,
  nowMs = Date.now(),
  maxPastSkewMs = 60 * 60 * 1000,
  maxFutureSkewMs = 5 * 60 * 1000,
}) {
  if (!rawBody || !timestampHeader || !signatureHeader || !secretKey) {
    return { valid: false, reason: "MISSING_SIGNATURE_HEADERS_OR_SECRET" };
  }

  const tsString = String(timestampHeader).trim();
  const parsedTs = Number(tsString);
  if (!Number.isFinite(parsedTs) || parsedTs <= 0) {
    return { valid: false, reason: "INVALID_WEBHOOK_TIMESTAMP" };
  }

  // Cashfree sends x-webhook-timestamp in milliseconds (13 digits), or occasionally seconds (10 digits)
  const tsMs = parsedTs < 1_000_000_000_000 ? parsedTs * 1000 : parsedTs;
  if (maxFutureSkewMs > 0 && tsMs - nowMs > maxFutureSkewMs) {
    return { valid: false, reason: "WEBHOOK_TIMESTAMP_IN_FUTURE" };
  }
  if (maxPastSkewMs > 0 && nowMs - tsMs > maxPastSkewMs) {
    return { valid: false, reason: "WEBHOOK_TIMESTAMP_OUT_OF_WINDOW" };
  }

  const expectedSig = await computeCashfreeWebhookSignature(rawBody, tsString, secretKey);
  const matches = timingSafeEqualStrings(expectedSig, String(signatureHeader).trim());
  if (!matches) {
    return { valid: false, reason: "SIGNATURE_MISMATCH" };
  }
  return { valid: true, reason: null };
}

/**
 * Strictly validates that a Cashfree payment matches the Firestore pending order's
 * exact orderId, integer INR amount, currency, payment_status === "SUCCESS",
 * and (by default) authoritative order_status === "PAID".
 */
export function validateCashfreeVerifiedPayment({
  expectedOrderId,
  expectedAmountInr,
  expectedCurrency = "INR",
  orderStatus = "",
  requirePaidOrderStatus = true,
  payloadOrderId = "",
  cfPaymentId = "",
  paymentStatus = "",
  paymentAmount,
  paymentCurrency = "",
}) {
  const cleanExpectedOrder = String(expectedOrderId || "").trim();
  const cleanPayloadOrder = String(payloadOrderId || "").trim();
  const cleanPaymentId = String(cfPaymentId ?? "").trim();

  if (!cleanPaymentId) {
    return { valid: false, reason: "MISSING_CF_PAYMENT_ID" };
  }
  if (!cleanExpectedOrder || cleanPayloadOrder !== cleanExpectedOrder) {
    return {
      valid: false,
      reason: `ORDER_ID_MISMATCH: expected ${cleanExpectedOrder}, got ${cleanPayloadOrder || "<empty>"}`,
    };
  }

  const normalizedPaymentStatus = String(paymentStatus || "").trim().toUpperCase();
  if (normalizedPaymentStatus !== "SUCCESS") {
    return {
      valid: false,
      reason: `PAYMENT_NOT_SUCCESS: status=${normalizedPaymentStatus || "<missing>"}`,
    };
  }

  const normalizedOrderStatus = String(orderStatus || "").trim().toUpperCase();
  if (requirePaidOrderStatus) {
    if (normalizedOrderStatus !== "PAID") {
      return {
        valid: false,
        reason: `ORDER_NOT_PAID: order_status=${normalizedOrderStatus || "<missing>"}`,
      };
    }
  } else if (normalizedOrderStatus && normalizedOrderStatus !== "PAID") {
    return {
      valid: false,
      reason: `ORDER_NOT_PAID: order_status=${normalizedOrderStatus}`,
    };
  }

  if (typeof expectedAmountInr !== "number" || !Number.isInteger(expectedAmountInr) || expectedAmountInr < 1) {
    return { valid: false, reason: "INVALID_EXPECTED_AMOUNT" };
  }
  const expectedPaise = expectedAmountInr * 100;
  const numericActual = Number(paymentAmount);
  const actualPaise = Number.isFinite(numericActual) ? Math.round(numericActual * 100) : NaN;
  if (!Number.isFinite(actualPaise) || actualPaise !== expectedPaise) {
    return {
      valid: false,
      reason: `AMOUNT_MISMATCH: expected ${expectedPaise} paise, got ${actualPaise}`,
    };
  }

  if (String(paymentCurrency || "").trim().toUpperCase() !== String(expectedCurrency).toUpperCase()) {
    return {
      valid: false,
      reason: `CURRENCY_MISMATCH: expected ${expectedCurrency}, got ${paymentCurrency || "<empty>"}`,
    };
  }

  return { valid: true, reason: null };
}

/**
 * Builds the canonical EduSangam Firestore purchase entitlement document under
 * /users/{uid}/purchases/{materialId}.
 * Validates every required field independently because Service Account writes bypass Firestore Rules.
 */
export function buildUnlockedPurchaseRecord({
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
  timestampValue,
}) {
  if (!SAFE_ID_PATTERN.test(String(studentUid || ""))) {
    throw new Error("Cannot build purchase record with invalid studentUid.");
  }
  if (!SAFE_ID_PATTERN.test(String(materialId || ""))) {
    throw new Error("Cannot build purchase record with invalid materialId.");
  }
  if (!Number.isInteger(amountInr) || amountInr < 1 || amountInr > 100000) {
    throw new Error("Cannot build purchase record with invalid amountInr.");
  }
  const cleanTxnId = String(transactionId || "").trim();
  if (cleanTxnId.length < 4 || cleanTxnId.length > 128) {
    throw new Error("Cannot build purchase record with invalid transactionId.");
  }
  const cleanGatewayPayId = String(gatewayPaymentId ?? "").trim();
  if (!cleanGatewayPayId) {
    throw new Error("Cannot build purchase record without gatewayPaymentId.");
  }

  return {
    purchaseId: String(purchaseId || `PUR_${cleanTxnId}`).slice(0, 128),
    userId: studentUid,
    studentUid,
    productId: String(productId || materialId).slice(0, 128),
    materialId,
    pdfId: materialId,
    materialTitle: String(materialTitle || "Study Material").slice(0, 200),
    subjectName: String(subjectName || "").slice(0, 160),
    programmeName: String(programmeName || "").slice(0, 160),
    transactionId: cleanTxnId,
    gatewayPaymentId: cleanGatewayPayId.slice(0, 160),
    amountInr,
    amount: amountInr,
    currency: String(currency || "INR").trim().toUpperCase(),
    paymentStatus: "SUCCESS",
    verifiedBy: String(verifiedBy || "cashfree_webhook").slice(0, 128),
    createdAt: timestampValue,
    verifiedAt: timestampValue,
    purchasedAt: timestampValue,
  };
}
