# EduSangam — Future PhonePe Payment Gateway Architecture (Preparation Blueprint)

> **Status:** Preparation only — **NOT YET INTEGRATED**. Activate only after official PhonePe Payment Gateway merchant approval and secure backend deployment.

This architecture blueprint ensures full compatibility with the existing EduSangam Firebase project (`gen-lang-client-0346979795`, named Firestore database `ai-studio-android-edusanga-5cc4b3a1-abb3-463a-b66b-24f276e4d982`, and canonical purchase entitlement `paymentStatus == "SUCCESS"`) without modifying the existing Android application.

---

## Core Security Principles

1. **Zero Secrets in Frontend**: PhonePe Client ID, Client Secret, Client Version, Webhook Username/Password, and Firebase Admin credentials must live **exclusively** in Google Secret Manager / Firebase Functions Secrets (or dedicated backend env vars), never in `edusangam-website/`.
2. **Never Trust Browser/App Redirects**: Redirecting back from PhonePe checkout only triggers a read-only status check against our backend. PDFs are never unlocked from a client callback or success screen.
3. **Single-PDF Entitlement**: Purchasing one PDF creates/updates only `users/{uid}/purchases/{materialId}` with `paymentStatus: "SUCCESS"`. No other paid PDF is unlocked.
4. **Protected PDF Storage**: Paid PDFs remain inside Firebase Storage `/protected_pdfs/{materialId}/{fileName}` (or Firestore `pdf_vault/{materialId}/chunks/{chunkId}`), guarded by existing Security Rules requiring `paymentStatus == "SUCCESS"`. Never publish permanent public download URLs for paid PDFs.

---

## End-to-End Server-Verified Flow (Post-Approval)

1. **Student Authentication**:
   - Student signs in with Google (Firebase Auth Web SDK added later only when web checkout is activated) and sends their Firebase Auth ID token (`Authorization: Bearer <idToken>`) to the backend.
2. **Server-Side Order Creation (`POST /payments/phonepe/create-order`)**:
   - Backend verifies Firebase ID token (`uid`).
   - Backend reads authoritative `priceInr`, `published`, and `isFree` directly from Firestore `study_materials/{materialId}` (never trusts price sent by browser).
   - Backend checks `users/{uid}/purchases/{materialId}` to prevent duplicate purchases of an already-unlocked PDF.
   - Backend generates a unique `merchantOrderId` and writes a `PENDING` document in `transactions/{transactionId}`.
   - Backend obtains a PhonePe OAuth token and calls the official PhonePe Standard Checkout / Create Payment API using server-only credentials, returning `checkoutRedirectUrl` to `js/payment-integration.js`.
3. **PhonePe Hosted Checkout**:
   - Browser redirects the student to the official PhonePe hosted checkout URL.
4. **Webhook + Server-Side Order Status Verification**:
   - PhonePe calls our backend webhook (`POST /payments/phonepe/webhook`).
   - Backend authenticates the PhonePe webhook authorization header (`SHA256(username:password)` per official PhonePe V2 webhook spec) and/or independently verifies status via PhonePe's official **Order Status API**.
   - Backend verifies exact amount (in paise), currency (`INR`), `merchantOrderId`, and terminal payment state (`COMPLETED` vs `FAILED`).
5. **Atomic & Idempotent Firestore Unlock**:
   - Inside a Firestore transaction:
     - Checks `webhook_events/{eventId}` and `transactions/{transactionId}.status` and existing `users/{uid}/purchases/{materialId}` to prevent duplicate purchase processing.
     - Marks `transactions/{transactionId}` as `SUCCESS` (or `FAILED`).
     - Writes `users/{uid}/purchases/{materialId}` with canonical `paymentStatus: "SUCCESS"`, `studentUid`, `materialId`, `productId`, `amountInr`, `currency: "INR"`, `transactionId`, `gatewayPaymentId`, `verifiedBy: "phonepe_webhook"`, and server timestamps.
     - Writes a student notification under `users/{uid}/notifications/{notifId}` and immutable audit log under `security_logs/{logId}`.
6. **Automatic Cross-Platform Access**:
   - Because the Firestore entitlement matches the exact canonical schema already enforced by the EduSangam Android app, `firestore.rules`, and `storage.rules`, the purchased PDF unlocks immediately in the student's Android app (`My Purchases` & `My Library`) with zero app changes required.
