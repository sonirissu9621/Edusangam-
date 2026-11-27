#!/usr/bin/env node
/**
 * EDUSANGAM — Safe Legacy Purchase Migration CLI
 *
 * Scans users/{uid}/purchases/{materialId} in the named Firestore database
 * `ai-studio-android-edusanga-5cc4b3a1-abb3-463a-b66b-24f276e4d982` and safely
 * migrates legacy verified purchases (`status: "VERIFIED"`) to the canonical
 * entitlement field (`paymentStatus: "SUCCESS"`), removing the deprecated
 * `status` key so future Firestore rule validations remain 100% consistent.
 *
 * Usage:
 *   DRY RUN (default, makes NO writes):
 *     node scripts/migrateLegacyPurchases.js
 *
 *   APPLY MIGRATION (requires explicit flag + Google Application Default Credentials):
 *     node scripts/migrateLegacyPurchases.js --apply
 *
 * Authentication (before running):
 *   gcloud auth application-default login
 *   OR export GOOGLE_APPLICATION_CREDENTIALS="/path/to/service-account.json"
 */

const admin = require("firebase-admin");
const { getFirestore, FieldValue, Timestamp } = require("firebase-admin/firestore");
const { planLegacyPurchaseMigration } = require("../migrationLogic");
const { chunkArray } = require("../paymentLogic");

const PROJECT_ID = process.env.GCLOUD_PROJECT || "gen-lang-client-0346979795";
const DATABASE_ID =
  process.env.EDUSANGAM_FIRESTORE_DB ||
  "ai-studio-android-edusanga-5cc4b3a1-abb3-463a-b66b-24f276e4d982";

const APPLY = process.argv.includes("--apply");

async function main() {
  console.log("==============================================================");
  console.log("EDUSANGAM Legacy Purchase Migration Tool");
  console.log(`Project ID : ${PROJECT_ID}`);
  console.log(`Database ID: ${DATABASE_ID}`);
  console.log(`Mode       : ${APPLY ? "APPLY (WRITING TO FIRESTORE)" : "DRY-RUN (READ-ONLY)"}`);
  console.log("==============================================================");

  admin.initializeApp({ projectId: PROJECT_ID });
  const db = getFirestore(DATABASE_ID);

  // Iterate users -> purchases (requires zero composite/collectionGroup indexes)
  const usersSnap = await db.collection("users").select().get();
  console.log(`Scanning purchase subcollections across ${usersSnap.size} user document(s)...`);

  const stats = {
    totalScanned: 0,
    migratedVerified: 0,
    cleanedLegacyStatus: 0,
    migratedRevoked: 0,
    skippedAlreadyCanonical: 0,
    skippedAlreadyRevoked: 0,
    skippedUnverified: 0,
    skippedInvalid: 0,
  };

  const pendingWrites = [];
  const fallbackNow = Timestamp.now();

  for (const userDoc of usersSnap.docs) {
    const uid = userDoc.id;
    const purchasesSnap = await db.collection("users").doc(uid).collection("purchases").get();
    for (const purchaseDoc of purchasesSnap.docs) {
      stats.totalScanned += 1;
      const materialId = purchaseDoc.id;
      const data = purchaseDoc.data();
      const plan = planLegacyPurchaseMigration(
        uid,
        materialId,
        data,
        FieldValue.delete(),
        fallbackNow
      );

      switch (plan.action) {
        case "MIGRATE_VERIFIED_TO_SUCCESS":
          stats.migratedVerified += 1;
          pendingWrites.push({ ref: purchaseDoc.ref, path: purchaseDoc.ref.path, plan });
          break;
        case "CLEANUP_LEGACY_STATUS_FIELD":
          stats.cleanedLegacyStatus += 1;
          pendingWrites.push({ ref: purchaseDoc.ref, path: purchaseDoc.ref.path, plan });
          break;
        case "MIGRATE_REVOKED":
          stats.migratedRevoked += 1;
          pendingWrites.push({ ref: purchaseDoc.ref, path: purchaseDoc.ref.path, plan });
          break;
        case "SKIP_ALREADY_CANONICAL":
          stats.skippedAlreadyCanonical += 1;
          break;
        case "SKIP_ALREADY_REVOKED":
          stats.skippedAlreadyRevoked += 1;
          break;
        case "SKIP_UNVERIFIED":
          stats.skippedUnverified += 1;
          console.warn(`[MANUAL REVIEW] ${purchaseDoc.ref.path} -> ${plan.reason}`);
          break;
        default:
          stats.skippedInvalid += 1;
          console.warn(`[INVALID] ${purchaseDoc.ref.path} -> ${plan.reason}`);
          break;
      }
    }
  }

  console.log("\nMigration Plan Summary:");
  console.log(JSON.stringify(stats, null, 2));

  if (!pendingWrites.length) {
    console.log("\nNo documents require migration. All purchase entitlements are already canonical.");
    return;
  }

  console.log(`\nDocuments queued for update (${pendingWrites.length}):`);
  for (const item of pendingWrites) {
    console.log(`  - ${item.path} [${item.plan.action}: ${item.plan.reason}]`);
  }

  if (!APPLY) {
    console.log("\nDRY-RUN complete. No Firestore documents were modified.");
    console.log("Re-run with --apply to execute these updates safely in batches of 400.");
    return;
  }

  const batches = chunkArray(pendingWrites, 400);
  let committed = 0;
  for (let i = 0; i < batches.length; i += 1) {
    const batch = db.batch();
    for (const item of batches[i]) {
      batch.update(item.ref, item.plan.patch);
    }
    await batch.commit();
    committed += batches[i].length;
    console.log(`Committed batch ${i + 1}/${batches.length} (${committed}/${pendingWrites.length} docs).`);
  }

  console.log(`\nMigration COMPLETE. Updated ${committed} purchase document(s) safely.`);
}

main().catch((err) => {
  console.error("Migration failed:", err);
  process.exit(1);
});
