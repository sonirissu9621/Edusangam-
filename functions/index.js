const crypto = require("node:crypto");
const admin = require("firebase-admin");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const { onRequest } = require("firebase-functions/v2/https");
const { onDocumentCreated } = require("firebase-functions/v2/firestore");
const { chunkArray, isInvalidFcmTokenError } = require("./paymentLogic");

admin.initializeApp();

const FIRESTORE_DATABASE_ID =
  process.env.EDUSANGAM_FIRESTORE_DB ||
  "ai-studio-android-edusanga-5cc4b3a1-abb3-463a-b66b-24f276e4d982";
const BOOTSTRAPPED_SUPER_ADMIN_EMAIL = "rishabhsoni962@gmail.com";
const REGION = process.env.EDUSANGAM_FUNCTION_REGION || "asia-south1";

function db() {
  return getFirestore(FIRESTORE_DATABASE_ID);
}

async function verifyBearerUser(req) {
  const header = req.headers.authorization || "";
  if (!header.startsWith("Bearer ")) {
    const err = new Error("Missing Firebase Auth Bearer token.");
    err.statusCode = 401;
    throw err;
  }
  const idToken = header.slice("Bearer ".length).trim();
  if (!idToken) {
    const err = new Error("Empty Firebase Auth Bearer token.");
    err.statusCode = 401;
    throw err;
  }
  return admin.auth().verifyIdToken(idToken, true);
}

async function isAuthorizedAdmin(decodedToken) {
  if (
    decodedToken.email_verified === true &&
    decodedToken.email === BOOTSTRAPPED_SUPER_ADMIN_EMAIL
  ) {
    return true;
  }
  const adminSnap = await db().collection("admins").doc(decodedToken.uid).get();
  return adminSnap.exists;
}

async function sendMulticastAndPruneTokens(tokenEntries, notification, dataPayload) {
  if (!tokenEntries.length) {
    return { sentCount: 0, failedCount: 0, prunedCount: 0 };
  }
  let sentCount = 0;
  let failedCount = 0;
  let prunedCount = 0;

  const batches = chunkArray(tokenEntries, 500);
  for (const batch of batches) {
    const tokens = batch.map((e) => e.token);
    const response = await admin.messaging().sendEachForMulticast({
      tokens,
      notification,
      data: dataPayload,
      android: {
        priority: "high",
        notification: {
          channelId: "edusangam_notifications",
          sound: "default",
        },
      },
    });
    sentCount += response.successCount;
    failedCount += response.failureCount;

    const pruneBatch = db().batch();
    let hasPrunes = false;
    response.responses.forEach((res, idx) => {
      if (!res.success && isInvalidFcmTokenError(res.error && res.error.code)) {
        pruneBatch.delete(batch[idx].docRef);
        hasPrunes = true;
        prunedCount += 1;
      }
    });
    if (hasPrunes) {
      await pruneBatch.commit();
    }
  }
  return { sentCount, failedCount, prunedCount };
}

/**
 * 1. ADMIN BROADCAST NOTIFICATION SENDER (Server-Verified Admin Only + Batched FCM Push)
 * Delivers in-app notifications (idempotently without resetting read state) + batched FCM push
 * notifications to ALL users, selected INDIVIDUALS, or selected GROUPS, and prunes stale tokens.
 *
 * Note: Cashfree Payment Gateway orders, server-side verification, and webhooks are handled
 * exclusively by the standalone Cloudflare Worker in /cloudflare-worker.
 */
exports.sendBroadcastNotification = onRequest(
  {
    region: REGION,
    invoker: "public",
    maxInstances: 10,
  },
  async (req, res) => {
    if (req.method !== "POST") {
      return res.status(405).json({ error: "METHOD_NOT_ALLOWED" });
    }
    try {
      const decoded = await verifyBearerUser(req);
      const adminAllowed = await isAuthorizedAdmin(decoded);
      if (!adminAllowed) {
        return res.status(403).json({ error: "ADMIN_AUTHORIZATION_REQUIRED" });
      }

      const body = req.body || {};
      const notificationId =
        String(body.notificationId || "").trim() ||
        `notif_${Date.now()}_${crypto.randomBytes(3).toString("hex")}`;
      const title = String(body.title || "").trim().slice(0, 160);
      const message = String(body.message || "").trim().slice(0, 2000);
      const audienceType = ["ALL", "INDIVIDUAL", "GROUP"].includes(body.audienceType)
        ? body.audienceType
        : "ALL";
      const targetUids = Array.isArray(body.targetUids) ? body.targetUids.map(String) : [];
      const targetGroup = String(body.targetGroup || "").trim().slice(0, 80);
      const destinationType = ["NONE", "PDF", "COURSE", "ANNOUNCEMENT", "PAGE"].includes(
        body.destinationType
      )
        ? body.destinationType
        : "NONE";
      const destinationId = String(body.destinationId || "").trim().slice(0, 160);
      const destinationLabel = String(body.destinationLabel || "").trim().slice(0, 160);
      const skipInboxWrite = body.skipInboxWrite === true;

      if (!title || !message) {
        return res.status(400).json({ error: "TITLE_AND_MESSAGE_REQUIRED" });
      }

      const firestore = db();
      let recipientUids = [];
      if (audienceType === "INDIVIDUAL") {
        recipientUids = [...new Set(targetUids.filter(Boolean))];
      } else {
        const usersSnap = await firestore.collection("users").get();
        recipientUids = usersSnap.docs
          .filter((doc) => {
            if (doc.get("accountStatus") === "suspended") return false;
            if (audienceType === "ALL") return true;
            const pref = String(doc.get("programmePref") || "").toLowerCase();
            return pref.includes(targetGroup.toLowerCase());
          })
          .map((doc) => doc.id);
      }

      if (!skipInboxWrite) {
        const uidBatches = chunkArray(recipientUids, 450);
        for (const batchUids of uidBatches) {
          const writeBatch = firestore.batch();
          for (const uid of batchUids) {
            const ref = firestore
              .collection("users")
              .doc(uid)
              .collection("notifications")
              .doc(notificationId);
            writeBatch.set(
              ref,
              {
                notificationId,
                userId: uid,
                title,
                message,
                audienceType,
                destinationType,
                destinationId,
                destinationLabel,
                read: false,
                createdAt: FieldValue.serverTimestamp(),
              },
              { merge: false }
            );
          }
          await writeBatch.commit();
        }
      }

      const tokenEntries = [];
      for (const uid of recipientUids) {
        const tokensSnap = await firestore
          .collection("users")
          .doc(uid)
          .collection("fcm_tokens")
          .get();
        tokensSnap.docs.forEach((doc) => {
          const token = doc.get("token");
          if (typeof token === "string" && token.length >= 20) {
            tokenEntries.push({ token, docRef: doc.ref });
          }
        });
      }

      const pushStats = await sendMulticastAndPruneTokens(
        tokenEntries,
        { title, body: message.slice(0, 240) },
        {
          notificationId,
          destinationType,
          destinationId,
          destinationLabel,
        }
      );

      const masterRef = firestore.collection("notifications").doc(notificationId);
      const existingMaster = await masterRef.get();
      if (existingMaster.exists) {
        await masterRef.update({
          recipientCount: recipientUids.length,
          pushSentCount: pushStats.sentCount,
          pushFailedCount: pushStats.failedCount,
          updatedAt: FieldValue.serverTimestamp(),
        });
      } else {
        await masterRef.set({
          title,
          message,
          audienceType,
          targetUids: audienceType === "INDIVIDUAL" ? recipientUids.slice(0, 500) : [],
          targetGroup,
          destinationType,
          destinationId,
          destinationLabel,
          sentBy: decoded.uid,
          sentByEmail: decoded.email || "",
          recipientCount: recipientUids.length,
          pushSentCount: pushStats.sentCount,
          pushFailedCount: pushStats.failedCount,
          archived: false,
          createdAt: FieldValue.serverTimestamp(),
          updatedAt: FieldValue.serverTimestamp(),
        });
      }

      return res.status(200).json({
        notificationId,
        recipientCount: recipientUids.length,
        pushSentCount: pushStats.sentCount,
        pushFailedCount: pushStats.failedCount,
        prunedTokens: pushStats.prunedCount,
      });
    } catch (err) {
      console.error("sendBroadcastNotification error:", err);
      return res.status(err.statusCode || 500).json({ error: "BROADCAST_FAILED", message: err.message });
    }
  }
);

/**
 * 2. LIVE CHAT REAL-TIME PUSH ALERT TRIGGER
 * Notifies ALL authorized admins (super_admin role + /admins registry) when a student messages,
 * and notifies the student when Admin replies.
 */
exports.onSupportMessageCreated = onDocumentCreated(
  {
    document: "support_chats/{studentUid}/messages/{messageId}",
    database: FIRESTORE_DATABASE_ID,
    region: REGION,
  },
  async (event) => {
    const snap = event.data;
    if (!snap) return;
    const msg = snap.data();
    const studentUid = event.params.studentUid;
    const firestore = db();

    if (msg.senderRole === "student") {
      const [adminUsersSnap, adminRegistrySnap] = await Promise.all([
        firestore.collection("users").where("role", "==", "super_admin").get(),
        firestore.collection("admins").get(),
      ]);
      const adminUids = new Set([
        ...adminUsersSnap.docs.map((d) => d.id),
        ...adminRegistrySnap.docs.map((d) => d.id),
      ]);

      const tokenEntries = [];
      for (const adminUid of adminUids) {
        const tSnap = await firestore
          .collection("users")
          .doc(adminUid)
          .collection("fcm_tokens")
          .get();
        tSnap.docs.forEach((d) => {
          const token = d.get("token");
          if (typeof token === "string" && token.length >= 20) {
            tokenEntries.push({ token, docRef: d.ref });
          }
        });
      }
      await sendMulticastAndPruneTokens(
        tokenEntries,
        {
          title: `New Support Message • ${msg.senderName || "Student"}`,
          body: String(msg.text || "").slice(0, 180),
        },
        {
          destinationType: "PAGE",
          destinationId: `admin_chat:${studentUid}`,
        }
      );
    } else if (msg.senderRole === "admin") {
      const tSnap = await firestore
        .collection("users")
        .doc(studentUid)
        .collection("fcm_tokens")
        .get();
      const tokenEntries = tSnap.docs
        .map((d) => ({ token: d.get("token"), docRef: d.ref }))
        .filter((e) => typeof e.token === "string" && e.token.length >= 20);
      await sendMulticastAndPruneTokens(
        tokenEntries,
        {
          title: "EDUSANGAM Support Replied",
          body: String(msg.text || "").slice(0, 180),
        },
        {
          destinationType: "PAGE",
          destinationId: "live_chat",
        }
      );
    }
  }
);
