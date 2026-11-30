/**
 * Hardened, zero-dependency Firestore REST API v1 client for Cloudflare Workers.
 * Uses Service Account OAuth2 JWT (RS256 via Web Crypto) to authenticate against the
 * explicitly configured named Firestore database for EduSangam (never falls back to "(default)").
 */

const GOOGLE_OAUTH_TOKEN_URL = "https://oauth2.googleapis.com/token";
const FIRESTORE_SCOPE = "https://www.googleapis.com/auth/datastore";
const IDENTITY_TOOLKIT_SCOPE = "https://www.googleapis.com/auth/identitytoolkit";
export const FCM_SCOPE = "https://www.googleapis.com/auth/firebase.messaging";

const PROJECT_ID_PATTERN = /^[a-z0-9][a-z0-9-]{3,62}$/;
const DATABASE_ID_PATTERN = /^(\(default\)|[a-zA-Z0-9_-]{4,128})$/;
const PATH_SEGMENT_PATTERN = /^[a-zA-Z0-9_-]{1,128}$/;
const FIELD_PATH_PATTERN = /^[a-zA-Z_][a-zA-Z0-9_]{0,63}$/;

const tokenCacheByScope = new Map();

export function clearGoogleAccessTokenCache() {
  tokenCacheByScope.clear();
}

function uint8ArrayToBase64Url(bytes) {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function stringToBase64Url(str) {
  return uint8ArrayToBase64Url(new TextEncoder().encode(str));
}

function pemToArrayBuffer(pem) {
  const normalized = String(pem || "")
    .replace(/\\n/g, "\n")
    .replace(/-----BEGIN PRIVATE KEY-----/g, "")
    .replace(/-----END PRIVATE KEY-----/g, "")
    .replace(/\s+/g, "");
  if (!normalized) {
    const err = new Error("Firebase Service Account private key is empty or invalid.");
    err.statusCode = 500;
    err.code = "FIREBASE_KEY_INVALID";
    throw err;
  }
  const binary = atob(normalized);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes.buffer;
}

/**
 * Validates and normalizes Firestore project & database identifiers.
 * Fails fast if FIREBASE_DATABASE_ID is omitted (no silent fallback to "(default)").
 */
export function validateFirestoreConfig(env) {
  const projectId = String(env?.FIREBASE_PROJECT_ID || "").trim();
  const databaseId = String(env?.FIREBASE_DATABASE_ID || "").trim();

  if (!projectId || !PROJECT_ID_PATTERN.test(projectId)) {
    const err = new Error("FIREBASE_PROJECT_ID is missing or invalid on the Worker.");
    err.statusCode = 500;
    err.code = "FIRESTORE_CONFIG_ERROR";
    throw err;
  }
  if (!databaseId || !DATABASE_ID_PATTERN.test(databaseId)) {
    const err = new Error(
      "FIREBASE_DATABASE_ID is missing or invalid on the Worker. Refusing silent fallback to (default)."
    );
    err.statusCode = 500;
    err.code = "FIRESTORE_CONFIG_ERROR";
    throw err;
  }

  return { projectId, databaseId };
}

export function assertValidDocumentPath(relativePath) {
  const clean = String(relativePath || "").trim().replace(/^\/+/, "");
  if (!clean || clean.includes("..") || clean.includes("?") || clean.includes("#")) {
    const err = new Error("Invalid Firestore document path.");
    err.statusCode = 400;
    err.code = "INVALID_DOCUMENT_PATH";
    throw err;
  }
  const segments = clean.split("/");
  if (segments.length < 2 || segments.length % 2 !== 0) {
    const err = new Error("Firestore document path must contain collection/document pairs.");
    err.statusCode = 400;
    err.code = "INVALID_DOCUMENT_PATH";
    throw err;
  }
  for (const segment of segments) {
    if (!PATH_SEGMENT_PATTERN.test(segment)) {
      const err = new Error("Firestore document path contains an invalid segment.");
      err.statusCode = 400;
      err.code = "INVALID_DOCUMENT_PATH";
      throw err;
    }
  }
  return clean;
}

export function assertValidCollectionPath(relativePath) {
  const clean = String(relativePath || "").trim().replace(/^\/+|\/+$/g, "");
  if (!clean || clean.includes("..") || clean.includes("?") || clean.includes("#")) {
    const err = new Error("Invalid Firestore collection path.");
    err.statusCode = 400;
    err.code = "INVALID_COLLECTION_PATH";
    throw err;
  }
  const segments = clean.split("/");
  if (segments.length < 1 || segments.length % 2 !== 1) {
    const err = new Error("Firestore collection path must point to a collection.");
    err.statusCode = 400;
    err.code = "INVALID_COLLECTION_PATH";
    throw err;
  }
  for (const segment of segments) {
    if (!PATH_SEGMENT_PATTERN.test(segment)) {
      const err = new Error("Firestore collection path contains an invalid segment.");
      err.statusCode = 400;
      err.code = "INVALID_COLLECTION_PATH";
      throw err;
    }
  }
  return clean;
}

export function assertValidFieldPaths(patchData) {
  if (!patchData || typeof patchData !== "object" || Array.isArray(patchData)) {
    const err = new Error("Firestore update payload must be a plain object.");
    err.statusCode = 400;
    err.code = "INVALID_UPDATE_FIELDS";
    throw err;
  }
  const keys = Object.keys(patchData).filter((k) => patchData[k] !== undefined);
  if (keys.length === 0) {
    const err = new Error("Firestore update payload must include at least one field.");
    err.statusCode = 400;
    err.code = "INVALID_UPDATE_FIELDS";
    throw err;
  }
  for (const key of keys) {
    if (!FIELD_PATH_PATTERN.test(key)) {
      const err = new Error(`Invalid Firestore update field path: ${key.slice(0, 32)}`);
      err.statusCode = 400;
      err.code = "INVALID_UPDATE_FIELDS";
      throw err;
    }
  }
  return keys;
}

export async function getGoogleAccessToken(env, scope = FIRESTORE_SCOPE, { forceRefresh = false, fetchImpl = fetch } = {}) {
  const clientEmail = String(env?.FIREBASE_CLIENT_EMAIL || "").trim();
  const privateKeyPem = String(env?.FIREBASE_PRIVATE_KEY || "").trim();
  if (!clientEmail || !privateKeyPem) {
    const err = new Error("Firebase Service Account secrets are not configured on the Worker.");
    err.statusCode = 503;
    err.code = "FIREBASE_NOT_CONFIGURED";
    throw err;
  }

  const cacheKey = `${clientEmail}|${scope}`;
  const now = Date.now();
  const cached = tokenCacheByScope.get(cacheKey);
  if (!forceRefresh && cached && cached.token && now < cached.expiresAtMs - 60_000) {
    return cached.token;
  }

  const iat = Math.floor(now / 1000);
  const exp = iat + 3600;
  const header = stringToBase64Url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claimSet = stringToBase64Url(
    JSON.stringify({
      iss: clientEmail,
      scope,
      aud: GOOGLE_OAUTH_TOKEN_URL,
      iat,
      exp,
    })
  );

  const signingInput = `${header}.${claimSet}`;
  const key = await crypto.subtle.importKey(
    "pkcs8",
    pemToArrayBuffer(privateKeyPem),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const sigBuf = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    key,
    new TextEncoder().encode(signingInput)
  );
  const assertion = `${signingInput}.${uint8ArrayToBase64Url(new Uint8Array(sigBuf))}`;

  const tokenResp = await fetchImpl(GOOGLE_OAUTH_TOKEN_URL, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
  });

  if (!tokenResp.ok) {
    const err = new Error(`Failed to obtain Google OAuth2 access token (HTTP ${tokenResp.status}).`);
    err.statusCode = 503;
    err.code = "GOOGLE_OAUTH_FAILED";
    throw err;
  }

  let tokenJson;
  try {
    tokenJson = await tokenResp.json();
  } catch {
    const err = new Error("Google OAuth2 endpoint returned non-JSON response.");
    err.statusCode = 503;
    err.code = "GOOGLE_OAUTH_INVALID_RESPONSE";
    throw err;
  }

  const accessToken = typeof tokenJson?.access_token === "string" ? tokenJson.access_token.trim() : "";
  const rawExpiresIn = Number(tokenJson?.expires_in);
  if (!accessToken || accessToken.length < 20) {
    const err = new Error("Google OAuth2 response did not contain a valid access token.");
    err.statusCode = 503;
    err.code = "GOOGLE_OAUTH_INVALID_TOKEN";
    throw err;
  }
  const expiresInSec =
    Number.isFinite(rawExpiresIn) && rawExpiresIn >= 60
      ? Math.min(Math.floor(rawExpiresIn), 3600)
      : 300;

  tokenCacheByScope.set(cacheKey, {
    token: accessToken,
    expiresAtMs: now + expiresInSec * 1000,
  });
  return accessToken;
}

/**
 * Optional server-side Identity Toolkit check for Firebase Auth `disabled` and `validSince`.
 * Enabled when `FIREBASE_CHECK_REVOKED === "true"`.
 */
export async function lookupFirebaseAuthAccount(env, uid, { fetchImpl = fetch } = {}) {
  const { projectId } = validateFirestoreConfig(env);
  const accessToken = await getGoogleAccessToken(env, IDENTITY_TOOLKIT_SCOPE, { fetchImpl });
  const resp = await fetchImpl(
    `https://identitytoolkit.googleapis.com/v1/projects/${projectId}/accounts:lookup`,
    {
      method: "POST",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({ localId: [uid] }),
    }
  );
  if (!resp.ok) {
    const err = new Error(`Identity Toolkit account lookup failed (HTTP ${resp.status}).`);
    err.statusCode = 503;
    err.code = "IDENTITY_LOOKUP_FAILED";
    throw err;
  }
  const json = await resp.json();
  const account = Array.isArray(json?.users) ? json.users[0] : null;
  if (!account) {
    return { exists: false, disabled: true, validSince: 0 };
  }
  return {
    exists: true,
    disabled: account.disabled === true,
    validSince: Number(account.validSince || 0),
  };
}

// ---------------------------------------------------------------------------
// Firestore REST Value Encoding / Decoding
// ---------------------------------------------------------------------------

export function toFirestoreValue(value) {
  if (value === null || value === undefined) {
    return { nullValue: null };
  }
  if (value instanceof Date) {
    return { timestampValue: value.toISOString() };
  }
  if (typeof value === "boolean") {
    return { booleanValue: value };
  }
  if (typeof value === "number") {
    if (!Number.isFinite(value)) {
      throw new Error("Cannot encode non-finite number for Firestore.");
    }
    if (Number.isInteger(value)) {
      return { integerValue: String(value) };
    }
    return { doubleValue: value };
  }
  if (typeof value === "string") {
    return { stringValue: value };
  }
  if (Array.isArray(value)) {
    return {
      arrayValue: {
        values: value.map((item) => toFirestoreValue(item)),
      },
    };
  }
  if (typeof value === "object") {
    if (value.__firestoreTimestampIso) {
      return { timestampValue: String(value.__firestoreTimestampIso) };
    }
    const fields = {};
    for (const [k, v] of Object.entries(value)) {
      if (v !== undefined) {
        fields[k] = toFirestoreValue(v);
      }
    }
    return { mapValue: { fields } };
  }
  return { stringValue: String(value) };
}

export function fromFirestoreValue(val) {
  if (!val || typeof val !== "object") return null;
  if ("nullValue" in val) return null;
  if ("booleanValue" in val) return Boolean(val.booleanValue);
  if ("integerValue" in val) return Number(val.integerValue);
  if ("doubleValue" in val) return Number(val.doubleValue);
  if ("stringValue" in val) return String(val.stringValue);
  if ("timestampValue" in val) return String(val.timestampValue);
  if ("arrayValue" in val) {
    const items = Array.isArray(val.arrayValue?.values) ? val.arrayValue.values : [];
    return items.map((item) => fromFirestoreValue(item));
  }
  if ("mapValue" in val) {
    const fields = val.mapValue?.fields || {};
    const out = {};
    for (const [k, v] of Object.entries(fields)) {
      out[k] = fromFirestoreValue(v);
    }
    return out;
  }
  return null;
}

export function toFirestoreFields(obj) {
  const fields = {};
  for (const [k, v] of Object.entries(obj || {})) {
    if (v !== undefined) {
      fields[k] = toFirestoreValue(v);
    }
  }
  return fields;
}

export function fromFirestoreDocument(doc) {
  if (!doc || typeof doc !== "object" || !doc.fields) return null;
  const out = {};
  for (const [k, v] of Object.entries(doc.fields)) {
    out[k] = fromFirestoreValue(v);
  }
  return out;
}

export function firestoreTimestamp(isoString = new Date().toISOString()) {
  return { __firestoreTimestampIso: isoString };
}

function isPreconditionFailure(status, bodyText) {
  return (
    status === 409 ||
    status === 412 ||
    /ALREADY_EXISTS|FAILED_PRECONDITION/i.test(String(bodyText || ""))
  );
}

// ---------------------------------------------------------------------------
// Firestore REST Client Operations
// ---------------------------------------------------------------------------

export function createFirestoreClient(env, { fetchImpl = fetch } = {}) {
  const { projectId, databaseId } = validateFirestoreConfig(env);

  const dbPath = `projects/${projectId}/databases/${databaseId}`;
  const documentsBaseUrl = `https://firestore.googleapis.com/v1/${dbPath}/documents`;
  const commitUrl = `https://firestore.googleapis.com/v1/${dbPath}/documents:commit`;

  const docName = (relativePath) => `${dbPath}/documents/${assertValidDocumentPath(relativePath)}`;

  async function authedFetch(url, options = {}) {
    const doRequest = async (forceRefresh) => {
      const accessToken = await getGoogleAccessToken(env, FIRESTORE_SCOPE, {
        forceRefresh,
        fetchImpl,
      });
      return fetchImpl(url, {
        ...options,
        headers: {
          Authorization: `Bearer ${accessToken}`,
          "Content-Type": "application/json",
          ...(options.headers || {}),
        },
      });
    };

    let resp = await doRequest(false);
    if (resp.status === 401) {
      resp = await doRequest(true);
    }
    return resp;
  }

  return {
    projectId,
    databaseId,
    docName,

    async getDocument(relativePath) {
      const clean = assertValidDocumentPath(relativePath);
      const resp = await authedFetch(`${documentsBaseUrl}/${clean}`, { method: "GET" });
      if (resp.status === 404) {
        return { exists: false, data: null, updateTime: null };
      }
      if (!resp.ok) {
        const err = new Error(`Firestore GET failed (HTTP ${resp.status}).`);
        err.statusCode = resp.status >= 500 ? 503 : 500;
        err.code = "FIRESTORE_READ_FAILED";
        throw err;
      }
      const json = await resp.json();
      return {
        exists: true,
        data: fromFirestoreDocument(json),
        updateTime: json?.updateTime || null,
        raw: json,
      };
    },

    async listDocuments(collectionPath, { pageSize = 100, pageToken = null } = {}) {
      const clean = assertValidCollectionPath(collectionPath);
      const boundedSize = Math.min(Math.max(Number(pageSize) || 100, 1), 300);
      const params = new URLSearchParams({ pageSize: String(boundedSize) });
      if (pageToken) {
        params.set("pageToken", String(pageToken));
      }
      const resp = await authedFetch(`${documentsBaseUrl}/${clean}?${params.toString()}`, {
        method: "GET",
      });
      if (resp.status === 404) {
        return { documents: [], nextPageToken: null };
      }
      if (!resp.ok) {
        const err = new Error(`Firestore LIST failed (HTTP ${resp.status}).`);
        err.statusCode = resp.status >= 500 ? 503 : 500;
        err.code = "FIRESTORE_LIST_FAILED";
        throw err;
      }
      const json = await resp.json();
      const rawDocs = Array.isArray(json?.documents) ? json.documents : [];
      const documents = rawDocs.map((doc) => {
        const name = String(doc?.name || "");
        const id = name.split("/").pop() || "";
        return {
          id,
          name,
          data: fromFirestoreDocument(doc) || {},
          updateTime: doc?.updateTime || null,
        };
      });
      return {
        documents,
        nextPageToken: json?.nextPageToken || null,
      };
    },

    /**
     * Creates a document only if it does NOT already exist (`currentDocument.exists=false`).
     * Returns { created: true } or { created: false, alreadyExists: true }.
     */
    async createDocumentIfAbsent(relativePath, data) {
      const clean = assertValidDocumentPath(relativePath);
      const url = `${documentsBaseUrl}/${clean}?currentDocument.exists=false`;
      const resp = await authedFetch(url, {
        method: "PATCH",
        body: JSON.stringify({ fields: toFirestoreFields(data) }),
      });
      if (resp.status === 409 || resp.status === 412 || resp.status === 400) {
        const txt = await resp.text();
        if (isPreconditionFailure(resp.status, txt)) {
          return { created: false, alreadyExists: true };
        }
        const err = new Error(`Firestore createDocumentIfAbsent failed (HTTP ${resp.status}).`);
        err.statusCode = 500;
        err.code = "FIRESTORE_WRITE_FAILED";
        throw err;
      }
      if (!resp.ok) {
        const err = new Error(`Firestore createDocumentIfAbsent failed (HTTP ${resp.status}).`);
        err.statusCode = resp.status >= 500 ? 503 : 500;
        err.code = "FIRESTORE_WRITE_FAILED";
        throw err;
      }
      return { created: true, alreadyExists: false };
    },

    async setDocument(relativePath, data) {
      const clean = assertValidDocumentPath(relativePath);
      const resp = await authedFetch(`${documentsBaseUrl}/${clean}`, {
        method: "PATCH",
        body: JSON.stringify({ fields: toFirestoreFields(data) }),
      });
      if (!resp.ok) {
        const err = new Error(`Firestore SET failed (HTTP ${resp.status}).`);
        err.statusCode = resp.status >= 500 ? 503 : 500;
        err.code = "FIRESTORE_WRITE_FAILED";
        throw err;
      }
      return resp.json();
    },

    async updateDocument(relativePath, patchData, { updateTime = null } = {}) {
      const clean = assertValidDocumentPath(relativePath);
      const fieldPaths = assertValidFieldPaths(patchData);
      const maskQuery = fieldPaths
        .map((f) => `updateMask.fieldPaths=${encodeURIComponent(f)}`)
        .join("&");
      const precondition = updateTime
        ? `currentDocument.updateTime=${encodeURIComponent(updateTime)}`
        : "currentDocument.exists=true";
      const resp = await authedFetch(
        `${documentsBaseUrl}/${clean}?${precondition}&${maskQuery}`,
        {
          method: "PATCH",
          body: JSON.stringify({ fields: toFirestoreFields(patchData) }),
        }
      );
      if (!resp.ok) {
        const txt = await resp.text();
        const err = new Error(`Firestore UPDATE failed (HTTP ${resp.status}).`);
        err.statusCode = isPreconditionFailure(resp.status, txt)
          ? 409
          : resp.status >= 500
          ? 503
          : 500;
        err.code = isPreconditionFailure(resp.status, txt)
          ? "FIRESTORE_PRECONDITION_FAILED"
          : "FIRESTORE_WRITE_FAILED";
        throw err;
      }
      return resp.json();
    },

    /**
     * Atomically commits multiple document writes (create/set/update) in a single Firestore batch commit.
     */
    async commitWrites(writes) {
      if (!Array.isArray(writes) || writes.length === 0) {
        return { writeResults: [] };
      }
      const resp = await authedFetch(commitUrl, {
        method: "POST",
        body: JSON.stringify({ writes }),
      });
      if (!resp.ok) {
        const txt = await resp.text();
        const precondition = isPreconditionFailure(resp.status, txt);
        const err = new Error(
          precondition
            ? "Firestore atomic commit rejected by precondition."
            : `Firestore commit failed (HTTP ${resp.status}).`
        );
        err.statusCode = precondition ? 409 : resp.status >= 500 ? 503 : 500;
        err.code = precondition ? "FIRESTORE_PRECONDITION_FAILED" : "FIRESTORE_COMMIT_FAILED";
        err.isPreconditionFailure = precondition;
        throw err;
      }
      return resp.json();
    },

    buildSetWrite(relativePath, data, { requireAbsent = false } = {}) {
      const write = {
        update: {
          name: docName(relativePath),
          fields: toFirestoreFields(data),
        },
      };
      if (requireAbsent) {
        write.currentDocument = { exists: false };
      }
      return write;
    },

    buildUpdateWrite(relativePath, patchData, { updateTime = null } = {}) {
      const fieldPaths = assertValidFieldPaths(patchData);
      return {
        update: {
          name: docName(relativePath),
          fields: toFirestoreFields(patchData),
        },
        updateMask: {
          fieldPaths,
        },
        currentDocument: updateTime ? { updateTime } : { exists: true },
      };
    },
  };
}
