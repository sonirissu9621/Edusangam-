/**
 * Cryptographic Firebase Auth ID Token verifier for Cloudflare Workers (Web Crypto RS256).
 * Verifies signature against Google's official Secure Token JWKS endpoint plus standard Firebase claims:
 * alg, kid, iss, aud, sub, user_id, exp, iat, auth_time, and nbf.
 */

const GOOGLE_SECURETOKEN_JWKS_URL =
  "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";

const SAFE_UID_PATTERN = /^[a-zA-Z0-9_-]{1,128}$/;
const CLOCK_SKEW_SECONDS = 300;

let jwksCache = {
  keysByKid: new Map(),
  expiresAtMs: 0,
};

export function clearJwksCache() {
  jwksCache = {
    keysByKid: new Map(),
    expiresAtMs: 0,
  };
}

function base64UrlToUint8Array(base64Url) {
  const str = String(base64Url || "");
  if (!/^[A-Za-z0-9_-]+$/.test(str)) {
    throw new Error("Invalid base64url segment.");
  }
  const padded = str
    .replace(/-/g, "+")
    .replace(/_/g, "/")
    .padEnd(Math.ceil(str.length / 4) * 4, "=");
  const binary = atob(padded);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

function decodeJwtJsonPart(part) {
  const bytes = base64UrlToUint8Array(part);
  const text = new TextDecoder().decode(bytes);
  const parsed = JSON.parse(text);
  if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
    throw new Error("JWT part is not a JSON object.");
  }
  return parsed;
}

function parseMaxAgeSeconds(cacheControlHeader) {
  const match = /max-age=(\d+)/i.exec(String(cacheControlHeader || ""));
  if (!match) return 300;
  const seconds = Number(match[1]);
  return Number.isFinite(seconds) && seconds > 30 ? Math.min(seconds, 21600) : 300;
}

async function defaultGetFirebasePublicKey(kid, forceRefresh = false, fetchImpl = fetch) {
  const now = Date.now();
  if (!forceRefresh && now < jwksCache.expiresAtMs && jwksCache.keysByKid.has(kid)) {
    return jwksCache.keysByKid.get(kid);
  }

  const resp = await fetchImpl(GOOGLE_SECURETOKEN_JWKS_URL, {
    headers: { Accept: "application/json" },
  });
  if (!resp.ok) {
    const err = new Error(`Failed to fetch Firebase JWKS (HTTP ${resp.status}).`);
    err.statusCode = 503;
    err.code = "FIREBASE_JWKS_UNAVAILABLE";
    throw err;
  }

  const maxAgeSec = parseMaxAgeSeconds(resp.headers.get("cache-control"));
  const body = await resp.json();
  const keys = Array.isArray(body?.keys) ? body.keys : [];
  const nextMap = new Map();

  for (const jwk of keys) {
    if (jwk?.kid && jwk.kty === "RSA") {
      const cryptoKey = await crypto.subtle.importKey(
        "jwk",
        jwk,
        { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
        false,
        ["verify"]
      );
      nextMap.set(jwk.kid, cryptoKey);
    }
  }

  jwksCache = {
    keysByKid: nextMap,
    expiresAtMs: now + maxAgeSec * 1000,
  };

  return nextMap.get(kid) || null;
}

/**
 * Verifies a Firebase Auth ID token from an Authorization: Bearer <token> header.
 * Returns { uid, email, emailVerified, name, authTime, iat, exp } or throws Error(.statusCode = 401).
 */
export async function verifyFirebaseIdToken(
  idToken,
  projectId,
  nowSec = Math.floor(Date.now() / 1000),
  { getPublicKey = null, fetchImpl = fetch } = {}
) {
  const fail = (message, code = "UNAUTHORIZED") => {
    const err = new Error(message);
    err.statusCode = 401;
    err.code = code;
    return err;
  };

  if (!idToken || typeof idToken !== "string") {
    throw fail("Missing Firebase Auth ID token.");
  }
  const cleanProjectId = String(projectId || "").trim();
  if (!cleanProjectId) {
    const err = new Error("FIREBASE_PROJECT_ID is not configured on the Worker.");
    err.statusCode = 500;
    err.code = "FIREBASE_CONFIG_ERROR";
    throw err;
  }

  const trimmed = idToken.trim();
  if (trimmed.length > 8192) {
    throw fail("Firebase Auth token exceeds maximum allowed size.");
  }

  const parts = trimmed.split(".");
  if (parts.length !== 3 || parts.some((p) => !p)) {
    throw fail("Malformed Firebase Auth token.");
  }

  const [headerB64, payloadB64, sigB64] = parts;
  let header;
  let payload;
  let signatureBytes;
  try {
    header = decodeJwtJsonPart(headerB64);
    payload = decodeJwtJsonPart(payloadB64);
    signatureBytes = base64UrlToUint8Array(sigB64);
  } catch {
    throw fail("Invalid Firebase Auth token encoding.");
  }

  if (header?.alg !== "RS256" || typeof header?.kid !== "string" || !header.kid.trim()) {
    throw fail("Unsupported Firebase Auth token header.");
  }
  if (header.typ !== undefined && header.typ !== "JWT") {
    throw fail("Invalid Firebase Auth token type.");
  }

  const expectedIss = `https://securetoken.google.com/${cleanProjectId}`;
  if (payload?.aud !== cleanProjectId) {
    throw fail("Firebase Auth token audience mismatch.");
  }
  if (payload?.iss !== expectedIss) {
    throw fail("Firebase Auth token issuer mismatch.");
  }
  if (typeof payload?.sub !== "string" || !SAFE_UID_PATTERN.test(payload.sub)) {
    throw fail("Firebase Auth token missing valid subject.");
  }
  if (payload?.user_id !== undefined && payload.user_id !== payload.sub) {
    throw fail("Firebase Auth token subject/user_id mismatch.");
  }
  if (typeof payload?.exp !== "number" || !Number.isFinite(payload.exp) || payload.exp <= nowSec) {
    throw fail("Firebase Auth token has expired. Please sign in again.", "TOKEN_EXPIRED");
  }
  if (
    typeof payload?.iat !== "number" ||
    !Number.isFinite(payload.iat) ||
    payload.iat <= 0 ||
    payload.iat > nowSec + CLOCK_SKEW_SECONDS ||
    payload.iat > payload.exp
  ) {
    throw fail("Firebase Auth token issued-at time is invalid.");
  }
  if (payload?.auth_time !== undefined) {
    if (
      typeof payload.auth_time !== "number" ||
      !Number.isFinite(payload.auth_time) ||
      payload.auth_time <= 0 ||
      payload.auth_time > nowSec + CLOCK_SKEW_SECONDS ||
      payload.auth_time > payload.exp
    ) {
      throw fail("Firebase Auth token auth_time is invalid.");
    }
  }
  if (payload?.nbf !== undefined) {
    if (
      typeof payload.nbf !== "number" ||
      !Number.isFinite(payload.nbf) ||
      payload.nbf > nowSec + CLOCK_SKEW_SECONDS
    ) {
      throw fail("Firebase Auth token is not yet valid (nbf).");
    }
  }

  const keyResolver =
    getPublicKey ||
    ((kid, forceRefresh) => defaultGetFirebasePublicKey(kid, forceRefresh, fetchImpl));

  let publicKey = await keyResolver(header.kid, false);
  if (!publicKey) {
    publicKey = await keyResolver(header.kid, true);
  }
  if (!publicKey) {
    throw fail("Unknown Firebase signing key.");
  }

  const signingInput = new TextEncoder().encode(`${headerB64}.${payloadB64}`);
  const valid = await crypto.subtle.verify(
    "RSASSA-PKCS1-v1_5",
    publicKey,
    signatureBytes,
    signingInput
  );

  if (!valid) {
    throw fail("Invalid Firebase Auth token signature.");
  }

  return {
    uid: payload.sub,
    email: typeof payload.email === "string" ? payload.email : "",
    emailVerified: payload.email_verified === true,
    name: typeof payload.name === "string" ? payload.name : "",
    authTime: typeof payload.auth_time === "number" ? payload.auth_time : payload.iat,
    iat: payload.iat,
    exp: payload.exp,
  };
}

function parseEpochSeconds(value) {
  if (typeof value === "number" && Number.isFinite(value) && value > 0) {
    return value > 1_000_000_000_000 ? Math.floor(value / 1000) : Math.floor(value);
  }
  if (typeof value === "string" && value.trim()) {
    const asNum = Number(value.trim());
    if (Number.isFinite(asNum) && asNum > 0) {
      return asNum > 1_000_000_000_000 ? Math.floor(asNum / 1000) : Math.floor(asNum);
    }
    const parsedMs = Date.parse(value.trim());
    if (Number.isFinite(parsedMs) && parsedMs > 0) {
      return Math.floor(parsedMs / 1000);
    }
  }
  return 0;
}

/**
 * Validates that the authenticated Firebase user has an active Firestore user record,
 * is neither suspended nor disabled, and has not had their session/tokens revoked.
 */
export function verifyUserAccountAndTokenFreshness({
  userDoc,
  verifiedToken,
  identityLookupResult = null,
}) {
  if (!userDoc?.exists || !userDoc?.data) {
    const err = new Error("Your EduSangam student profile was not found. Please complete registration first.");
    err.statusCode = 403;
    err.code = "USER_PROFILE_NOT_FOUND";
    throw err;
  }

  const data = userDoc.data;
  const accountStatus = String(data.accountStatus || "active").trim().toLowerCase();
  if (
    accountStatus === "suspended" ||
    accountStatus === "disabled" ||
    accountStatus === "banned" ||
    data.disabled === true ||
    identityLookupResult?.disabled === true
  ) {
    const err = new Error("Your account is currently suspended or disabled.");
    err.statusCode = 403;
    err.code = "ACCOUNT_SUSPENDED";
    throw err;
  }

  const tokenAuthTime = Number(verifiedToken?.authTime || verifiedToken?.iat || 0);
  const revokedAfterSec = Math.max(
    parseEpochSeconds(data.tokensValidAfterSeconds),
    parseEpochSeconds(data.sessionRevokedAt),
    parseEpochSeconds(identityLookupResult?.validSince)
  );
  if (revokedAfterSec > 0 && tokenAuthTime > 0 && tokenAuthTime < revokedAfterSec) {
    const err = new Error("Your session has been revoked. Please sign in again.");
    err.statusCode = 401;
    err.code = "TOKEN_REVOKED";
    throw err;
  }

  return data;
}

export function extractBearerToken(request) {
  const header = request.headers.get("authorization") || request.headers.get("Authorization") || "";
  if (!header.startsWith("Bearer ")) {
    const err = new Error("Missing Authorization Bearer token.");
    err.statusCode = 401;
    err.code = "MISSING_AUTH_TOKEN";
    throw err;
  }
  const token = header.slice("Bearer ".length).trim();
  if (!token) {
    const err = new Error("Empty Authorization Bearer token.");
    err.statusCode = 401;
    err.code = "EMPTY_AUTH_TOKEN";
    throw err;
  }
  return token;
}
