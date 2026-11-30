/**
 * Firebase Cloud Messaging (FCM) HTTP v1 sender for Cloudflare Workers.
 * Uses the existing Firebase Service Account credentials in Worker Secrets
 * (FIREBASE_PROJECT_ID, FIREBASE_CLIENT_EMAIL, FIREBASE_PRIVATE_KEY) via
 * Web Crypto RS256 OAuth2 — zero additional secrets or dependencies needed.
 */

import {
  FCM_SCOPE,
  getGoogleAccessToken,
  validateFirestoreConfig,
} from "./firestoreRest.js";

const FCM_CHANNEL_ID = "edusangam_notifications";
const FCM_TOKEN_MIN_LENGTH = 20;
const FCM_TOKEN_MAX_LENGTH = 4096;
const FCM_TOPIC_PATTERN = /^[a-zA-Z0-9-_.~%]{1,128}$/;

function sanitizeStringDataMap(rawData = {}) {
  const out = {};
  for (const [k, v] of Object.entries(rawData || {})) {
    if (v === null || v === undefined) continue;
    const key = String(k).trim().slice(0, 64);
    if (!key) continue;
    out[key] = String(v).slice(0, 500);
  }
  return out;
}

/**
 * Sends a single FCM HTTP v1 push notification to a device token OR topic.
 * Includes BOTH `notification` (for OS status-bar delivery when app is closed/background)
 * and `data` (for foreground handling and click deep-link routing).
 */
export async function sendFcmMessage(
  env,
  { token = "", topic = "", title, body, data = {} },
  { fetchImpl = fetch } = {}
) {
  const { projectId } = validateFirestoreConfig(env);
  const cleanTitle = String(title || "").trim().slice(0, 160);
  const cleanBody = String(body || "").trim().slice(0, 1000);
  if (!cleanTitle || !cleanBody) {
    const err = new Error("Notification title and message body are required.");
    err.statusCode = 400;
    err.code = "INVALID_NOTIFICATION_PAYLOAD";
    throw err;
  }

  const cleanToken = String(token || "").trim();
  const cleanTopic = String(topic || "").trim();
  if (!cleanToken && !cleanTopic) {
    const err = new Error("FCM target token or topic is required.");
    err.statusCode = 400;
    err.code = "MISSING_FCM_TARGET";
    throw err;
  }
  if (cleanToken && (cleanToken.length < FCM_TOKEN_MIN_LENGTH || cleanToken.length > FCM_TOKEN_MAX_LENGTH)) {
    return { ok: false, unregistered: true, status: 400, errorCode: "INVALID_TOKEN" };
  }
  if (!cleanToken && !FCM_TOPIC_PATTERN.test(cleanTopic)) {
    const err = new Error("Invalid FCM topic name.");
    err.statusCode = 400;
    err.code = "INVALID_FCM_TOPIC";
    throw err;
  }

  const payload = {
    message: {
      ...(cleanToken ? { token: cleanToken } : { topic: cleanTopic }),
      notification: {
        title: cleanTitle,
        body: cleanBody,
      },
      android: {
        priority: "HIGH",
        notification: {
          channel_id: FCM_CHANNEL_ID,
          sound: "default",
          default_vibrate_timings: true,
        },
      },
      data: sanitizeStringDataMap({
        title: cleanTitle,
        body: cleanBody,
        ...data,
      }),
    },
  };

  const url = `https://fcm.googleapis.com/v1/projects/${projectId}/messages:send`;

  const doSend = async (forceRefresh) => {
    const accessToken = await getGoogleAccessToken(env, FCM_SCOPE, {
      forceRefresh,
      fetchImpl,
    });
    return fetchImpl(url, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify(payload),
    });
  };

  let resp = await doSend(false);
  if (resp.status === 401) {
    resp = await doSend(true);
  }

  if (resp.ok) {
    const json = await resp.json().catch(() => ({}));
    return { ok: true, unregistered: false, messageName: String(json?.name || "") };
  }

  const errText = await resp.text().catch(() => "");
  const isUnregistered =
    resp.status === 404 ||
    /UNREGISTERED|NOT_FOUND|INVALID_ARGUMENT/i.test(errText);

  return {
    ok: false,
    unregistered: isUnregistered,
    status: resp.status,
    errorCode: isUnregistered ? "UNREGISTERED" : `FCM_HTTP_${resp.status}`,
  };
}

/**
 * Dispatches an FCM push notification to a deduplicated list of Android device tokens
 * with bounded concurrency to stay well within Cloudflare Worker limits.
 */
export async function sendFcmMulticast(
  env,
  { tokens = [], title, body, data = {} },
  { fetchImpl = fetch, sendFcmMessageImpl = null, concurrency = 10 } = {}
) {
  const uniqueTokens = Array.from(
    new Set(
      (Array.isArray(tokens) ? tokens : [])
        .map((t) => String(t || "").trim())
        .filter((t) => t.length >= FCM_TOKEN_MIN_LENGTH && t.length <= FCM_TOKEN_MAX_LENGTH)
    )
  );

  if (uniqueTokens.length === 0) {
    return { sentCount: 0, failedCount: 0, unregisteredTokens: [] };
  }

  const sender = (token) =>
    sendFcmMessageImpl
      ? sendFcmMessageImpl(env, { token, title, body, data })
      : sendFcmMessage(env, { token, title, body, data }, { fetchImpl });

  let sentCount = 0;
  let failedCount = 0;
  const unregisteredTokens = [];

  const step = Math.max(1, Math.min(Number(concurrency) || 10, 20));
  for (let i = 0; i < uniqueTokens.length; i += step) {
    const chunk = uniqueTokens.slice(i, i + step);
    const results = await Promise.all(
      chunk.map(async (tok) => {
        try {
          return { tok, res: await sender(tok) };
        } catch {
          return { tok, res: { ok: false, unregistered: false, errorCode: "NETWORK_ERROR" } };
        }
      })
    );
    for (const { tok, res } of results) {
      if (res?.ok) {
        sentCount += 1;
      } else {
        failedCount += 1;
        if (res?.unregistered) {
          unregisteredTokens.push(tok);
        }
      }
    }
  }

  return { sentCount, failedCount, unregisteredTokens };
}
