const crypto = require("node:crypto");
const admin = require("firebase-admin");
const { getFirestore, FieldValue, Timestamp } = require("firebase-admin/firestore");
const { onRequest } = require("firebase-functions/v2/https");
const { onDocumentCreated } = require("firebase-functions/v2/firestore");
const { defineSecret } = require("firebase-functions/params");
const {
  verifyRazorpayWebhookSignature,
  validateWebhookPaymentPayload,
  classifyQrCodeClosedOutcome,
  buildUnlockedPurchaseRecord,
  chunkArray,
  isInvalidFcmTokenError,
} = require("./paymentLogic");

admin.initializeApp();

const FIRESTORE_DATABASE_ID =
  process.env.EDUSANGAM_FIRESTORE_DB ||
  "ai-studio-android-edusanga-5cc4b3a1-abb3-463a-b66b-24f276e4d982";
const BOOTSTRAPPED_SUPER_ADMIN_EMAIL = "rishabhsoni962@gmail.com";
const REGION = process.env.EDUSANGAM_FUNCTION_REGION || "asia-south1";

// Secrets stored exclusively in Google Secret Manager via Firebase Functions Secrets
const RAZORPAY_KEY_ID = defineSecret("RAZORPAY_KEY_ID");
const RAZORPAY_KEY_SECRET = defineSecret("RAZORPAY_KEY_SECRET");
const RAZORPAY_WEBHOOK_SECRET = defineSecret("RAZORPAY_WEBHOOK_SECRET");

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
 * 1. CREATE PAYMENT ORDER (Razorpay Orders + Single-Use Fixed-Amount UPI QR Code API)
 * Authenticated students call this endpoint with { materialId, subjectName, programmeName }.
 * Stores both razorpayOrderId and razorpayQrCodeId for strict webhook verification.
 * Never fabricates payments when Razorpay credentials are not yet configured.
 */
exports.createPaymentOrder = onRequest(
  {
    region: REGION,
    invoker: "public",
    secrets: [RAZORPAY_KEY_ID, RAZORPAY_KEY_SECRET],
    maxInstances: 20,
  },
  async (req, res) => {
    if (req.method !== "POST") {
      return res.status(405).json({ error: "METHOD_NOT_ALLOWED" });
    }
    try {
      const decoded = await verifyBearerUser(req);
      const uid = decoded.uid;
      const email = decoded.email || `${uid}@edusangam.user`;
      const materialId = String((req.body && req.body.materialId) || "").trim();
      const subjectName = String((req.body && req.body.subjectName) || "").trim().slice(0, 160);
      const programmeName = String((req.body && req.body.programmeName) || "").trim().slice(0, 160);

      if (!materialId || !/^[a-zA-Z0-9_-]{2,128}$/.test(materialId)) {
        return res.status(400).json({ error: "INVALID_MATERIAL_ID" });
      }

      const keyId = RAZORPAY_KEY_ID.value();
      const keySecret = RAZORPAY_KEY_SECRET.value();
      if (!keyId || !keySecret) {
        return res.status(503).json({
          error: "RAZORPAY_NOT_CONFIGURED",
          message:
            "Razorpay credentials have not been configured in Firebase Functions Secrets yet. Payment automation activates once RAZORPAY_KEY_ID and RAZORPAY_KEY_SECRET are set.",
        });
      }

      const firestore = db();
      const [userSnap, materialSnap, purchaseSnap] = await Promise.all([
        firestore.collection("users").doc(uid).get(),
        firestore.collection("study_materials").doc(materialId).get(),
        firestore.collection("users").doc(uid).collection("purchases").doc(materialId).get(),
      ]);

      if (userSnap.exists && userSnap.get("accountStatus") === "suspended") {
        return res.status(403).json({ error: "ACCOUNT_SUSPENDED" });
      }
      if (!materialSnap.exists || materialSnap.get("published") !== true) {
        return res.status(404).json({ error: "STUDY_MATERIAL_NOT_FOUND" });
      }
      if (purchaseSnap.exists && purchaseSnap.get("paymentStatus") === "SUCCESS") {
        return res.status(409).json({
          error: "ALREADY_PURCHASED",
          message: "You have already purchased and unlocked this PDF.",
        });
      }

      const material = materialSnap.data();
      const amountInr = Number(material.priceInr || 0);
      if (material.isFree === true || amountInr < 1) {
        return res.status(400).json({ error: "MATERIAL_IS_FREE" });
      }

      const productId = String(material.productId || materialId);
      const amountPaise = Math.round(amountInr * 100);
      const transactionId = `TXN_EDS_${Date.now()}_${crypto.randomBytes(3).toString("hex").toUpperCase()}`;
      const paymentReference = `PAYREF_${crypto.randomBytes(6).toString("hex").toUpperCase()}`;
      const expiresAtUnix = Math.floor(Date.now() / 1000) + 15 * 60; // 15 min UPI QR validity

      const basicAuth = Buffer.from(`${keyId}:${keySecret}`).toString("base64");

      // Step A: Create official Razorpay Order
      const orderResp = await fetch("https://api.razorpay.com/v1/orders", {
        method: "POST",
        headers: {
          Authorization: `Basic ${basicAuth}`,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          amount: amountPaise,
          currency: "INR",
          receipt: transactionId,
          notes: {
            transactionId,
            paymentReference,
            studentUid: uid,
            materialId,
            productId,
          },
        }),
      });

      if (!orderResp.ok) {
        const errBody = await orderResp.text();
        console.error("Razorpay order creation failed:", orderResp.status, errBody);
        return res.status(502).json({
          error: "RAZORPAY_ORDER_FAILED",
          message: "Could not create Razorpay payment order.",
        });
      }
      const rzpOrder = await orderResp.json();

      // Step B: Create official Razorpay Single-Use Fixed-Amount UPI QR Code
      let razorpayQrCodeId = "";
      let qrCodeUrl = "";
      let upiIntentUrl = "";
      try {
        const qrResp = await fetch("https://api.razorpay.com/v1/payments/qr_codes", {
          method: "POST",
          headers: {
            Authorization: `Basic ${basicAuth}`,
            "Content-Type": "application/json",
          },
          body: JSON.stringify({
            type: "upi_qr",
            name: `EDUSANGAM ${String(material.title || "PDF").slice(0, 60)}`,
            usage: "single_use",
            fixed_amount: true,
            payment_amount: amountPaise,
            description: `Individual PDF: ${String(material.title || materialId).slice(0, 120)}`,
            close_by: expiresAtUnix,
            notes: {
              transactionId,
              paymentReference,
              razorpayOrderId: rzpOrder.id,
              studentUid: uid,
              materialId,
              productId,
            },
          }),
        });
        if (qrResp.ok) {
          const qrData = await qrResp.json();
          razorpayQrCodeId = String(qrData.id || "");
          qrCodeUrl = String(qrData.image_url || "");
          upiIntentUrl = String(qrData.short_url || "");
        }
      } catch (qrErr) {
        console.warn("Razorpay UPI QR generation optional fallback:", qrErr.message);
      }

      await firestore.collection("transactions").doc(transactionId).set({
        userId: uid,
        userEmail: email.slice(0, 200),
        productId,
        materialId,
        materialTitle: String(material.title || "Study Material").slice(0, 200),
        subjectName,
        programmeName,
        amountInr,
        currency: "INR",
        gatewayProvider: "Razorpay UPI",
        paymentReference,
        razorpayOrderId: String(rzpOrder.id || ""),
        razorpayQrCodeId,
        qrCodeUrl,
        upiIntentUrl,
        status: "PENDING",
        expiresAt: Timestamp.fromMillis(expiresAtUnix * 1000),
        createdAt: FieldValue.serverTimestamp(),
        updatedAt: FieldValue.serverTimestamp(),
      });

      return res.status(200).json({
        transactionId,
        paymentReference,
        productId,
        razorpayOrderId: rzpOrder.id,
        razorpayQrCodeId,
        amountInr,
        amountPaise,
        currency: "INR",
        qrCodeUrl,
        upiIntentUrl,
        expiresAtMillis: expiresAtUnix * 1000,
        status: "PENDING",
      });
    } catch (err) {
      console.error("createPaymentOrder error:", err);
      const status = err.statusCode || 500;
      return res.status(status).json({ error: "ORDER_ERROR", message: err.message });
    }
  }
);

/**
 * 2. RAZORPAY WEBHOOK HANDLER (Strictly Backend-Verified + Idempotent Auto-Unlock)
 * Supports:
 * - qr_code.credited (verifies QR code ID, payment ID, amount, currency, status === "captured")
 * - payment.captured / order.paid (verifies order ID, payment ID, amount, currency, status === "captured")
 * - payment.authorized / payment.pending (keeps status PENDING; never unlocks early)
 * - payment.failed (marks transaction FAILED; never unlocks)
 * - qr_code.closed (marks EXPIRED only when close_reason !== "paid" and still PENDING)
 * Deduplicates via webhook_events/{eventId} AND existing purchase verification.
 */
exports.razorpayWebhook = onRequest(
  {
    region: REGION,
    invoker: "public",
    secrets: [RAZORPAY_WEBHOOK_SECRET],
    maxInstances: 20,
  },
  async (req, res) => {
    if (req.method !== "POST") {
      return res.status(405).send("Method Not Allowed");
    }

    const webhookSecret = RAZORPAY_WEBHOOK_SECRET.value();
    const signature = req.headers["x-razorpay-signature"];
    if (!verifyRazorpayWebhookSignature(req.rawBody, signature, webhookSecret)) {
      console.warn("Rejected Razorpay webhook: invalid signature");
      return res.status(401).json({ error: "INVALID_WEBHOOK_SIGNATURE" });
    }

    const event = req.body || {};
    const eventType = String(event.event || "").trim();
    const paymentEntity =
      (event.payload && event.payload.payment && event.payload.payment.entity) || {};
    const qrEntity =
      (event.payload && event.payload.qr_code && event.payload.qr_code.entity) || {};
    const orderEntity =
      (event.payload && event.payload.order && event.payload.order.entity) || {};
    const notes = {
      ...(orderEntity.notes || {}),
      ...(qrEntity.notes || {}),
      ...(paymentEntity.notes || {}),
    };

    const eventIdHeader = String(req.headers["x-razorpay-event-id"] || "").trim();
    const fallbackEventId = crypto
      .createHash("sha256")
      .update(`${eventType}:${paymentEntity.id || ""}:${qrEntity.id || ""}:${event.created_at || ""}`)
      .digest("hex");
    const eventId = (eventIdHeader || fallbackEventId).replace(/[^a-zA-Z0-9_-]/g, "_").slice(0, 128);

    const transactionId = String(notes.transactionId || orderEntity.receipt || "").trim();
    if (!transactionId) {
      console.warn("Webhook missing transactionId in notes:", eventType);
      return res.status(200).json({ status: "ignored_no_transaction_id" });
    }

    const firestore = db();
    const webhookRef = firestore.collection("webhook_events").doc(eventId);
    const txnRef = firestore.collection("transactions").doc(transactionId);

    try {
      let notifyStudent = null;

      const outcome = await firestore.runTransaction(async (tx) => {
        const existingEvent = await tx.get(webhookRef);
        if (existingEvent.exists) {
          return { status: "duplicate_ignored" };
        }

        const txnSnap = await tx.get(txnRef);
        if (!txnSnap.exists) {
          tx.set(webhookRef, {
            eventId,
            eventType,
            transactionId,
            outcome: "TRANSACTION_NOT_FOUND",
            processedAt: FieldValue.serverTimestamp(),
          });
          return { status: "transaction_not_found" };
        }

        const txn = txnSnap.data();

        // Already finalized as SUCCESS -> record idempotency and exit cleanly
        if (txn.status === "SUCCESS") {
          tx.set(webhookRef, {
            eventId,
            eventType,
            transactionId,
            outcome: "ALREADY_UNLOCKED",
            processedAt: FieldValue.serverTimestamp(),
          });
          return { status: "already_unlocked" };
        }

        // Capture/Settlement events: qr_code.credited, payment.captured, order.paid
        if (
          eventType === "qr_code.credited" ||
          eventType === "payment.captured" ||
          eventType === "order.paid"
        ) {
          const check = validateWebhookPaymentPayload({
            eventType,
            expectedAmountInr: txn.amountInr,
            expectedCurrency: txn.currency || "INR",
            expectedOrderId: txn.razorpayOrderId || "",
            expectedQrCodeId: txn.razorpayQrCodeId || "",
            payloadPaymentId: paymentEntity.id || "",
            payloadAmountPaise: paymentEntity.amount,
            payloadCurrency: paymentEntity.currency,
            payloadOrderId: paymentEntity.order_id || orderEntity.id || "",
            payloadQrCodeId: qrEntity.id || "",
            payloadStatus: paymentEntity.status || "",
          });

          if (!check.valid) {
            tx.update(txnRef, {
              status: "FAILED",
              failureReason: `Backend verification failed: ${check.reason}`,
              updatedAt: FieldValue.serverTimestamp(),
            });
            tx.set(webhookRef, {
              eventId,
              eventType,
              transactionId,
              outcome: "VALIDATION_FAILED",
              reason: check.reason,
              processedAt: FieldValue.serverTimestamp(),
            });
            return { status: "validation_failed", reason: check.reason };
          }

          const gatewayPaymentId = String(paymentEntity.id).trim();
          const purchaseId = `PUR_${transactionId}`;
          const purchaseRef = firestore
            .collection("users")
            .doc(txn.userId)
            .collection("purchases")
            .doc(txn.materialId);

          // Prevent duplicate purchase creation even across distinct webhook event IDs
          const existingPurchaseSnap = await tx.get(purchaseRef);
          const alreadyOwned =
            existingPurchaseSnap.exists && existingPurchaseSnap.get("paymentStatus") === "SUCCESS";

          tx.update(txnRef, {
            status: "SUCCESS",
            razorpayPaymentId: gatewayPaymentId,
            razorpayQrCodeId: String(qrEntity.id || txn.razorpayQrCodeId || "").slice(0, 160),
            gatewayReference: String(
              (paymentEntity.acquirer_data && paymentEntity.acquirer_data.rrn) || gatewayPaymentId
            ).slice(0, 160),
            verifiedAt: FieldValue.serverTimestamp(),
            updatedAt: FieldValue.serverTimestamp(),
          });

          if (!alreadyOwned) {
            tx.set(
              purchaseRef,
              buildUnlockedPurchaseRecord({
                purchaseId,
                studentUid: txn.userId,
                productId: txn.productId || txn.materialId,
                materialId: txn.materialId,
                materialTitle: txn.materialTitle,
                subjectName: txn.subjectName,
                programmeName: txn.programmeName,
                transactionId,
                gatewayPaymentId,
                amountInr: txn.amountInr,
                currency: txn.currency || "INR",
                verifiedBy: `razorpay_${eventType}`,
                serverTimestampValue: FieldValue.serverTimestamp(),
              })
            );

            const notifId = `pay_ok_${transactionId}`;
            const userNotifRef = firestore
              .collection("users")
              .doc(txn.userId)
              .collection("notifications")
              .doc(notifId);
            tx.set(userNotifRef, {
              notificationId: notifId,
              userId: txn.userId,
              title: "Payment Successful & PDF Unlocked",
              message: `Your payment of ₹${txn.amountInr} for "${txn.materialTitle}" is verified. Open it anytime in My Purchases or My Library.`,
              audienceType: "PAYMENT",
              destinationType: "PDF",
              destinationId: txn.materialId,
              destinationLabel: txn.materialTitle,
              read: false,
              createdAt: FieldValue.serverTimestamp(),
            });

            const logRef = firestore.collection("security_logs").doc();
            tx.set(logRef, {
              userId: txn.userId,
              userEmail: txn.userEmail,
              eventType: "PAYMENT_VERIFIED",
              deviceId: "razorpay_webhook",
              deviceName: "Cloud Functions Backend",
              details: `Razorpay ${eventType} verified ${transactionId} (${gatewayPaymentId}, ₹${txn.amountInr}) and unlocked PDF ${txn.materialId}`,
              createdAt: FieldValue.serverTimestamp(),
            });

            notifyStudent = {
              uid: txn.userId,
              title: "Payment Successful & PDF Unlocked",
              body: `₹${txn.amountInr} received for ${txn.materialTitle}. Tap to open your PDF now.`,
              materialId: txn.materialId,
            };
          }

          tx.set(webhookRef, {
            eventId,
            eventType,
            transactionId,
            gatewayPaymentId,
            qrCodeId: String(qrEntity.id || ""),
            outcome: alreadyOwned ? "DUPLICATE_PURCHASE_PREVENTED" : "UNLOCKED",
            processedAt: FieldValue.serverTimestamp(),
          });

          return { status: alreadyOwned ? "already_unlocked" : "unlocked" };
        }

        // Pending / Authorized events: keep PENDING, do NOT unlock, do NOT mark failed
        if (eventType === "payment.authorized" || eventType === "payment.pending") {
          tx.set(webhookRef, {
            eventId,
            eventType,
            transactionId,
            outcome: "KEPT_PENDING",
            processedAt: FieldValue.serverTimestamp(),
          });
          return { status: "kept_pending" };
        }

        // Payment failed: mark FAILED if not already SUCCESS
        if (eventType === "payment.failed") {
          const reason = String(
            paymentEntity.error_description || paymentEntity.error_reason || "Payment failed at UPI/bank."
          ).slice(0, 400);
          tx.update(txnRef, {
            status: "FAILED",
            failureReason: reason,
            updatedAt: FieldValue.serverTimestamp(),
          });
          tx.set(webhookRef, {
            eventId,
            eventType,
            transactionId,
            outcome: "MARKED_FAILED",
            processedAt: FieldValue.serverTimestamp(),
          });
          return { status: "marked_failed" };
        }

        // QR closed: mark EXPIRED only when NOT closed due to successful payment
        if (eventType === "qr_code.closed") {
          const qrOutcome = classifyQrCodeClosedOutcome(qrEntity, txn.status);
          if (qrOutcome === "MARK_EXPIRED") {
            tx.update(txnRef, {
              status: "EXPIRED",
              failureReason: "UPI QR code expired before payment completion.",
              updatedAt: FieldValue.serverTimestamp(),
            });
          }
          tx.set(webhookRef, {
            eventId,
            eventType,
            transactionId,
            closeReason: String(qrEntity.close_reason || ""),
            outcome: qrOutcome,
            processedAt: FieldValue.serverTimestamp(),
          });
          return { status: qrOutcome.toLowerCase() };
        }

        tx.set(webhookRef, {
          eventId,
          eventType,
          transactionId,
          outcome: "UNHANDLED_EVENT",
          processedAt: FieldValue.serverTimestamp(),
        });
        return { status: "ignored_event" };
      });

      // Send FCM push notification to the student after transaction commits
      if (notifyStudent) {
        const tokenSnaps = await firestore
          .collection("users")
          .doc(notifyStudent.uid)
          .collection("fcm_tokens")
          .get();
        const entries = tokenSnaps.docs
          .map((d) => ({ token: d.get("token"), docRef: d.ref }))
          .filter((e) => typeof e.token === "string" && e.token.length >= 20);
        await sendMulticastAndPruneTokens(
          entries,
          { title: notifyStudent.title, body: notifyStudent.body },
          {
            destinationType: "PDF",
            destinationId: notifyStudent.materialId,
          }
        );
      }

      return res.status(200).json(outcome);
    } catch (err) {
      console.error("razorpayWebhook processing error:", err);
      return res.status(500).json({ error: "WEBHOOK_PROCESSING_FAILED" });
    }
  }
);

/**
 * 3. ADMIN BROADCAST NOTIFICATION SENDER (Server-Verified Admin Only + Batched FCM Push)
 * Delivers in-app notifications (idempotently without resetting read state) + batched FCM push
 * notifications to ALL users, selected INDIVIDUALS, or selected GROUPS, and prunes stale tokens.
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

      // 1. Write in-app notification documents idempotently only if not already written by Admin client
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

      // 2. Collect FCM tokens and deliver push notifications in batches of 500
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

      // 3. Persist/Update Admin master broadcast record without clobbering existing createdAt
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
 * 4. LIVE CHAT REAL-TIME PUSH ALERT TRIGGER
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
      // Alert ALL authorized admins (both users with role=='super_admin' and /admins registry)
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
      // Alert the specific student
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
