# EduSangam Cashfree Payment Gateway — Cloudflare Worker (`edusangam-payment`)

This standalone Cloudflare Worker handles all sensitive Cashfree PG operations for the **EduSangam** Android application (`com.aistudio.edusangam.kqxvmr`).

## Security Architecture
- `CASHFREE_APP_ID`, `CASHFREE_SECRET_KEY`, `FIREBASE_CLIENT_EMAIL`, and `FIREBASE_PRIVATE_KEY` are stored **strictly as Cloudflare Worker secrets** and are never embedded in the Android APK or Firestore.
- `FIREBASE_DATABASE_ID` is strictly required at runtime (no silent fallback to `(default)`).
- Sandbox and Production credentials are cross-checked against `CASHFREE_ENV` so test keys cannot be used in `PRODUCTION` and live keys cannot be used in `SANDBOX`.
- Every order creation (`POST /api/payments/create-order`) and verification (`POST /api/payments/verify-order`) cryptographically verifies the student's Firebase Auth ID token (`RS256` via Google Secure Token JWKS, validating `aud`, `iss`, `sub`, `exp`, `iat`, `auth_time`, and `nbf`), checks that the user profile exists and is active (not suspended/disabled), and enforces token revocation timestamps.
- Material price, title, publication status, and existing purchase ownership are fetched authoritatively from Firestore (`study_materials/{materialId}` and `users/{uid}/purchases/{materialId}`). Client-supplied amounts, titles, UIDs, or statuses are never trusted, and fractional/invalid prices are rejected without rounding.
- Valid 10-digit Indian customer phone numbers are validated from the student's profile (no fake placeholder phone numbers are ever substituted).
- Webhooks (`POST /api/payments/webhook`) verify Cashfree's `x-webhook-signature` over the exact raw request body (`x-webhook-timestamp + rawBody`, Base64 HMAC-SHA256) with timestamp replay protection, independently re-verify order (`order_status === "PAID"`) and payment status via Cashfree's server-side API, and commit `webhook_events/{eventId}` atomically alongside transaction/purchase updates so failed commits are safely retryable.
- PDFs unlock strictly when the backend writes `users/{uid}/purchases/{materialId}` with `paymentStatus: "SUCCESS"` using Firestore `exists: false` preconditions to prevent overwriting or duplicating successful purchases.

## Endpoints
| Method | Path | Auth | Purpose |
| --- | --- | --- | --- |
| `GET` | `/health` | Public | Health & configuration readiness check (never exposes secrets) |
| `POST` | `/api/payments/create-order` | Firebase ID Token (`Bearer`) | Validates active user, phone, and published paid material; reserves `transactions/{orderId}`; creates Cashfree order; stores `cfEnvironment` + session; returns `orderId` + `paymentSessionId` |
| `POST` | `/api/payments/verify-order` | Firebase ID Token (`Bearer`) | Verifies order ownership & active account; queries Cashfree server API (`PAID` + `SUCCESS` payment); atomically unlocks PDF |
| `POST` | `/api/payments/webhook` | Cashfree `x-webhook-signature` | Processes `PAYMENT_SUCCESS_WEBHOOK`, `PAYMENT_FAILED_WEBHOOK`, and `PAYMENT_USER_DROPPED_WEBHOOK` idempotently and atomically |

## Deployment Steps (Cloudflare Wrangler)

### 1. Install dependencies & authenticate
```bash
cd cloudflare-worker
npm install
npx wrangler login
```

### 2. Configure Secrets for Sandbox Testing (Default `edusangam-payment` or `--env sandbox`)
Obtain your Firebase Service Account JSON from **Firebase Console -> Project Settings -> Service Accounts -> Generate new private key**, and your Cashfree Sandbox credentials from **Cashfree Merchant Dashboard (Test Mode) -> Developers -> API Keys**.

```bash
npx wrangler secret put CASHFREE_APP_ID
npx wrangler secret put CASHFREE_SECRET_KEY
npx wrangler secret put FIREBASE_CLIENT_EMAIL
npx wrangler secret put FIREBASE_PRIVATE_KEY
```
> **Note for `FIREBASE_PRIVATE_KEY`:** Paste the exact `private_key` value from the Firebase Service Account JSON (real newlines or `\n` escaped format are both supported).

### 3. Run Tests & Deploy Sandbox
```bash
npm test
npm run deploy
# Or deploy to a separate isolated sandbox worker:
# npm run deploy:sandbox
```
Verify readiness:
`GET https://edusangam-payment.<your-subdomain>.workers.dev/health`
Confirm `"configValid": true`, `"environment": "SANDBOX"`, `"cashfreeConfigured": true`, and `"firebaseConfigured": true`.

### 4. Configure Cashfree Webhook (Mandatory in API `2023-08-01`)
In **Cashfree Merchant Dashboard -> Developers -> Webhooks**:
- **Webhook URL:** `https://edusangam-payment.<your-subdomain>.workers.dev/api/payments/webhook`
- **Webhook Version:** `2023-08-01`
- **Events to enable:**
  - `PAYMENT_SUCCESS_WEBHOOK`
  - `PAYMENT_FAILED_WEBHOOK`
  - `PAYMENT_USER_DROPPED_WEBHOOK`

### 5. Activate Inside EduSangam Super Admin Panel
Open **EduSangam App -> Super Admin Dashboard -> Payments Tab -> Configure Cashfree & Payment Settings**:
1. Enable **Cashfree Payment Gateway (Automated)**.
2. Select **SANDBOX** for initial testing.
3. Enter your deployed **Cloudflare Worker Base URL** (`https://edusangam-payment.<your-subdomain>.workers.dev`).
4. Save settings. (Do **NOT** enter Cashfree App ID or Secret Key anywhere in the app.)

### 6. Switching to Production (ONLY after Sandbox E2E testing passes)
```bash
npx wrangler secret put CASHFREE_APP_ID --env production
npx wrangler secret put CASHFREE_SECRET_KEY --env production
npx wrangler secret put FIREBASE_CLIENT_EMAIL --env production
npx wrangler secret put FIREBASE_PRIVATE_KEY --env production
npm run deploy:production
```
Then configure the Production webhook URL in Cashfree's **Live Mode** Dashboard and switch Admin Payment Settings to **PRODUCTION**.
Cloudflare automatic deployment setup.
