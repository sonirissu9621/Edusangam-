const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const STUDENT_A_UID = "student_a_123";
const STUDENT_B_UID = "student_b_456";
const ADMIN_UID = "owner_admin_001";
const ADMIN_EMAIL = "rishabhsoni962@gmail.com";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msOffset = 2000) {
  return new Date(Date.now() - msOffset);
}

function adminContext() {
  return testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  });
}

function studentContext(uid, email) {
  return testEnv.authenticatedContext(uid, {
    email,
    email_verified: true,
  });
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("1. Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("universities").where("visible", "==", true).get());
  await assertFails(unauthDb.collection("study_materials").where("published", "==", true).get());
  await assertFails(unauthDb.collection("users").doc(STUDENT_A_UID).get());
  await assertFails(unauthDb.collection("pdf_vault").doc("mat_1").collection("chunks").doc("chunk_0").get());
  await assertFails(unauthDb.collection("transactions").doc("txn_1").get());
});

test("2. Email Spoofing Test: unverified admin email is strictly rejected", async () => {
  const spoofDb = testEnv
    .authenticatedContext("spoof_uid", {
      email: ADMIN_EMAIL,
      email_verified: false,
    })
    .firestore();
  const now = pastDate();
  await assertFails(
    spoofDb.collection("universities").doc("univ_allahabad").set({
      name: "University of Allahabad",
      location: "Prayagraj, Uttar Pradesh, India",
      active: true,
      comingSoon: false,
      visible: true,
      sortOrder: 1,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("3. User registration, PII isolation, and single-device immutability enforcement", async () => {
  const studentADb = studentContext(STUDENT_A_UID, "studenta@example.com").firestore();
  const studentBDb = studentContext(STUDENT_B_UID, "studentb@example.com").firestore();
  const adminDb = adminContext().firestore();
  const now = pastDate(5000);

  // Student A cannot self-assign super_admin role
  await assertFails(
    studentADb.collection("users").doc(STUDENT_A_UID).set({
      userId: STUDENT_A_UID,
      email: "studenta@example.com",
      fullName: "Aarav Sharma",
      role: "super_admin",
      accountStatus: "active",
      registeredDeviceId: "dev_hash_a12345678",
      registeredDeviceName: "Pixel 8",
      activeSessionId: "sess_1",
      deviceResetCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Student A registers as student with initial device binding
  await assertSucceeds(
    studentADb.collection("users").doc(STUDENT_A_UID).set({
      userId: STUDENT_A_UID,
      email: "studenta@example.com",
      fullName: "Aarav Sharma",
      programmePref: "Bachelor of Arts (BA)",
      role: "student",
      accountStatus: "active",
      registeredDeviceId: "dev_hash_a12345678",
      registeredDeviceName: "Pixel 8",
      activeSessionId: "sess_1",
      deviceResetCount: 0,
      createdAt: now,
      updatedAt: now,
      lastLoginAt: now,
    })
  );

  // Student B cannot read or list Student A's PII
  await assertFails(studentBDb.collection("users").doc(STUDENT_A_UID).get());
  await assertFails(studentBDb.collection("users").get());

  // Student A can update profile/session without changing registeredDeviceId
  await assertSucceeds(
    studentADb.collection("users").doc(STUDENT_A_UID).update({
      fullName: "Aarav K. Sharma",
      activeSessionId: "sess_2",
      updatedAt: pastDate(1000),
    })
  );

  // Student A CANNOT overwrite or clear registeredDeviceId (single-device enforcement!)
  await assertFails(
    studentADb.collection("users").doc(STUDENT_A_UID).update({
      registeredDeviceId: "dev_hash_other_999",
      registeredDeviceName: "Other Phone",
      updatedAt: pastDate(500),
    })
  );

  // Student A CANNOT shadow-inject ghost field
  await assertFails(
    studentADb.collection("users").doc(STUDENT_A_UID).update({
      isVerified: true,
      updatedAt: pastDate(500),
    })
  );

  // Super Admin authorizes device reset (clears registeredDeviceId & increments reset count)
  await assertSucceeds(
    adminDb.collection("users").doc(STUDENT_A_UID).update({
      registeredDeviceId: "",
      registeredDeviceName: "",
      deviceResetCount: 1,
      updatedAt: pastDate(400),
    })
  );

  // Now Student A can re-bind a new device once
  await assertSucceeds(
    studentADb.collection("users").doc(STUDENT_A_UID).update({
      registeredDeviceId: "dev_hash_new_987654",
      registeredDeviceName: "Samsung Galaxy S24",
      activeSessionId: "sess_3",
      lastLoginAt: pastDate(200),
      updatedAt: pastDate(200),
    })
  );
});

test("4. Super Admin academic CMS, individual PDF pricing & strict individual vault gating", async () => {
  const adminDb = adminContext().firestore();
  const studentADb = studentContext(STUDENT_A_UID, "studenta@example.com").firestore();
  const studentBDb = studentContext(STUDENT_B_UID, "studentb@example.com").firestore();
  const now = pastDate(8000);

  // Normal student CANNOT create university or upload PDFs
  await assertFails(
    studentADb.collection("universities").doc("univ_allahabad").set({
      name: "University of Allahabad",
      location: "Prayagraj, Uttar Pradesh, India",
      active: true,
      comingSoon: false,
      visible: true,
      sortOrder: 1,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Super Admin creates hierarchy: University -> Programme -> Year -> Semester -> Subject -> 2 Paid PDFs
  await assertSucceeds(
    adminDb.collection("universities").doc("univ_allahabad").set({
      name: "University of Allahabad",
      location: "Prayagraj, Uttar Pradesh, India",
      description: "First Release Active University",
      active: true,
      comingSoon: false,
      visible: true,
      sortOrder: 1,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    adminDb.collection("programmes").doc("prog_uoa_ba").set({
      universityId: "univ_allahabad",
      name: "Bachelor of Arts (BA)",
      shortCode: "BA",
      active: true,
      comingSoon: false,
      visible: true,
      sortOrder: 1,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    adminDb.collection("academic_years").doc("yr_ba_1").set({
      universityId: "univ_allahabad",
      programmeId: "prog_uoa_ba",
      name: "Year 1",
      yearNumber: 1,
      visible: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    adminDb.collection("semesters").doc("sem_ba_1").set({
      universityId: "univ_allahabad",
      programmeId: "prog_uoa_ba",
      academicYearId: "yr_ba_1",
      name: "Semester 1",
      semesterNumber: 1,
      visible: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    adminDb.collection("subjects").doc("sub_ba_1").set({
      universityId: "univ_allahabad",
      programmeId: "prog_uoa_ba",
      academicYearId: "yr_ba_1",
      semesterId: "sem_ba_1",
      name: "Ancient History Paper I",
      subjectCode: "AH-101",
      visible: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Two distinct paid PDFs with independent pricing
  await assertSucceeds(
    adminDb.collection("study_materials").doc("mat_1").set({
      universityId: "univ_allahabad",
      programmeId: "prog_uoa_ba",
      academicYearId: "yr_ba_1",
      semesterId: "sem_ba_1",
      subjectId: "sub_ba_1",
      title: "Unit 1 Complete Notes PDF",
      priceInr: 49,
      pageCount: 24,
      fileSizeBytes: 240000,
      chunkCount: 1,
      sha256Checksum: "abcdef0123456789abcdef0123456789",
      published: true,
      uploadedBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    adminDb.collection("study_materials").doc("mat_2").set({
      universityId: "univ_allahabad",
      programmeId: "prog_uoa_ba",
      academicYearId: "yr_ba_1",
      semesterId: "sem_ba_1",
      subjectId: "sub_ba_1",
      title: "Unit 2 Complete Notes PDF",
      priceInr: 79,
      pageCount: 36,
      fileSizeBytes: 380000,
      chunkCount: 1,
      sha256Checksum: "1234567890abcdef1234567890abcdef",
      published: true,
      uploadedBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Super Admin uploads encrypted/chunked private PDF payloads
  await assertSucceeds(
    adminDb.collection("pdf_vault").doc("mat_1").collection("chunks").doc("chunk_0").set({
      materialId: "mat_1",
      chunkIndex: 0,
      payloadBase64: "JVBERi0xLjQK",
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("pdf_vault").doc("mat_2").collection("chunks").doc("chunk_0").set({
      materialId: "mat_2",
      chunkIndex: 0,
      payloadBase64: "JVBERi0xLjQK",
      updatedAt: now,
    })
  );

  // Student A can browse published materials using aligned query
  await assertSucceeds(
    studentADb.collection("study_materials").where("published", "==", true).get()
  );
  // Student A CANNOT run unfiltered list query on study_materials
  await assertFails(studentADb.collection("study_materials").get());

  // Unpaid Student A is BLOCKED from reading either PDF chunk!
  await assertFails(
    studentADb.collection("pdf_vault").doc("mat_1").collection("chunks").doc("chunk_0").get()
  );
  await assertFails(
    studentADb.collection("pdf_vault").doc("mat_2").collection("chunks").doc("chunk_0").get()
  );

  // Student A CANNOT self-grant purchase entitlement!
  await assertFails(
    studentADb.collection("users").doc(STUDENT_A_UID).collection("purchases").doc("mat_1").set({
      userId: STUDENT_A_UID,
      materialId: "mat_1",
      materialTitle: "Unit 1 Complete Notes PDF",
      transactionId: "TXN_FAKE",
      amountInr: 49,
      paymentStatus: "SUCCESS",
      verifiedBy: STUDENT_A_UID,
      purchasedAt: now,
    })
  );

  // Student A CANNOT write admin permissions or upload PDFs
  await assertFails(
    studentADb.collection("admins").doc(STUDENT_A_UID).set({
      email: "studenta@example.com",
      displayName: "Hacker",
      grantedBy: STUDENT_A_UID,
      createdAt: now,
    })
  );
  await assertFails(
    studentADb.collection("pdf_vault").doc("mat_1").collection("chunks").doc("chunk_1").set({
      materialId: "mat_1",
      chunkIndex: 1,
      payloadBase64: "JVBERi0xLjQK",
      updatedAt: now,
    })
  );

  // Student A creates a PENDING payment transaction for mat_1
  await assertSucceeds(
    studentADb.collection("transactions").doc("TXN_001").set({
      userId: STUDENT_A_UID,
      userEmail: "studenta@example.com",
      materialId: "mat_1",
      materialTitle: "Unit 1 Complete Notes PDF",
      amountInr: 49,
      currency: "INR",
      gatewayProvider: "UPI & QR Scanner",
      status: "PENDING",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Student A CANNOT self-verify transaction
  await assertFails(
    studentADb.collection("transactions").doc("TXN_001").update({
      status: "SUCCESS",
      updatedAt: pastDate(1000),
    })
  );

  // Student A can submit 12-digit UPI UTR reference for verification
  await assertSucceeds(
    studentADb.collection("transactions").doc("TXN_001").update({
      status: "VERIFICATION_SUBMITTED",
      gatewayReference: "432189765432",
      updatedAt: pastDate(900),
    })
  );

  // Super Admin verifies transaction and unlocks ONLY mat_1 for Student A using canonical paymentStatus='SUCCESS'
  await assertSucceeds(
    adminDb.collection("transactions").doc("TXN_001").update({
      status: "SUCCESS",
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(
    adminDb.collection("users").doc(STUDENT_A_UID).collection("purchases").doc("mat_1").set({
      purchaseId: "PUR_TXN_001",
      userId: STUDENT_A_UID,
      studentUid: STUDENT_A_UID,
      productId: "PROD_MAT_1",
      materialId: "mat_1",
      pdfId: "mat_1",
      materialTitle: "Unit 1 Complete Notes PDF",
      subjectName: "Ancient History Paper I",
      programmeName: "Bachelor of Arts (BA)",
      transactionId: "TXN_001",
      amountInr: 49,
      amount: 49,
      currency: "INR",
      paymentStatus: "SUCCESS",
      verifiedBy: ADMIN_UID,
      createdAt: pastDate(500),
      verifiedAt: pastDate(500),
      purchasedAt: pastDate(500),
    })
  );

  // Student A can now read mat_1 chunk, STILL BLOCKED from mat_2!
  await assertSucceeds(
    studentADb.collection("pdf_vault").doc("mat_1").collection("chunks").doc("chunk_0").get()
  );
  await assertFails(
    studentADb.collection("pdf_vault").doc("mat_2").collection("chunks").doc("chunk_0").get()
  );

  // Student B CANNOT read Student A's purchases OR Student A's unlocked PDF!
  await assertFails(
    studentBDb.collection("users").doc(STUDENT_A_UID).collection("purchases").doc("mat_1").get()
  );
  await assertFails(
    studentBDb.collection("pdf_vault").doc("mat_1").collection("chunks").doc("chunk_0").get()
  );

  // Revoking Student A's purchase (paymentStatus = 'REVOKED') IMMEDIATELY revokes PDF access!
  await assertSucceeds(
    adminDb.collection("users").doc(STUDENT_A_UID).collection("purchases").doc("mat_1").update({
      paymentStatus: "REVOKED",
    })
  );
  await assertFails(
    studentADb.collection("pdf_vault").doc("mat_1").collection("chunks").doc("chunk_0").get()
  );

  // Student A's scoped transaction query succeeds; unfiltered query fails
  await assertSucceeds(
    studentADb.collection("transactions").where("userId", "==", STUDENT_A_UID).get()
  );
  await assertFails(studentADb.collection("transactions").get());
});

test("5. Immutable security logs & device reset requests", async () => {
  const studentADb = studentContext(STUDENT_A_UID, "studenta@example.com").firestore();
  const studentBDb = studentContext(STUDENT_B_UID, "studentb@example.com").firestore();
  const adminDb = adminContext().firestore();
  const now = pastDate(3000);

  await assertSucceeds(
    studentADb.collection("device_reset_requests").doc("req_1").set({
      userId: STUDENT_A_UID,
      userEmail: "studenta@example.com",
      currentDeviceId: "dev_old_1234",
      requestedDeviceId: "dev_new_5678",
      requestedDeviceName: "OnePlus 12",
      reason: "Replaced broken phone",
      status: "PENDING",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Student A cannot approve their own reset request
  await assertFails(
    studentADb.collection("device_reset_requests").doc("req_1").update({
      status: "APPROVED",
      updatedAt: pastDate(1000),
    })
  );

  // Super Admin can approve reset request
  await assertSucceeds(
    adminDb.collection("device_reset_requests").doc("req_1").update({
      status: "APPROVED",
      reviewedBy: ADMIN_UID,
      updatedAt: pastDate(500),
    })
  );

  // Security logs are append-only (cannot be updated or deleted even by admin)
  await assertSucceeds(
    studentADb.collection("security_logs").doc("log_1").set({
      userId: STUDENT_A_UID,
      userEmail: "studenta@example.com",
      eventType: "DEVICE_MISMATCH_DENIED",
      deviceId: "dev_new_5678",
      deviceName: "OnePlus 12",
      details: "Denied login from unregistered device",
      createdAt: now,
    })
  );
  await assertFails(studentBDb.collection("security_logs").doc("log_1").get());
  await assertFails(adminDb.collection("security_logs").doc("log_1").delete());
  await assertFails(
    adminDb.collection("security_logs").doc("log_1").update({ details: "tampered" })
  );
});

test("6. UPI & QR Scanner payment config is admin-write only and readable by signed-in students", async () => {
  const adminDb = adminContext().firestore();
  const studentADb = studentContext(STUDENT_A_UID, "studenta@example.com").firestore();
  const now = pastDate(2000);

  // Student CANNOT write UPI / QR payment configuration
  await assertFails(
    studentADb.collection("app_config").doc("payment_gateway").set({
      providerName: "UPI & QR Scanner",
      merchantName: "Spoof",
      upiMerchantHandle: "hacker@upi",
      qrImageBase64: "",
      paymentInstructions: "Pay here",
      currency: "INR",
      enabled: true,
      updatedAt: now,
    })
  );

  // Super Admin CAN save official UPI ID and custom QR scanner image
  await assertSucceeds(
    adminDb.collection("app_config").doc("payment_gateway").set({
      providerName: "UPI & QR Scanner",
      merchantName: "EDUSANGAM",
      upiMerchantHandle: "edusangam@upi",
      qrImageBase64: "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJ",
      paymentInstructions: "Scan QR or pay via UPI app and enter 12-digit UTR.",
      currency: "INR",
      enabled: true,
      updatedAt: now,
    })
  );

  // Signed-in Student CAN read official UPI / QR payment configuration
  await assertSucceeds(
    studentADb.collection("app_config").doc("payment_gateway").get()
  );
});

test("7. Automated Payment anti-tampering & webhook_events client lockout", async () => {
  const studentADb = studentContext(STUDENT_A_UID, "studenta@example.com").firestore();
  const adminDb = adminContext().firestore();
  const now = pastDate(3000);

  // Seed study_materials/mat_1 so the referential integrity check passes
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("study_materials").doc("mat_1").set({
      subjectId: "subj_hist",
      productId: "PROD_MAT_1",
      title: "BA Ancient History Notes",
      priceInr: 99,
      isFree: false,
      published: true,
      createdAt: now,
      updatedAt: now,
    });
  });

  // Student A creates PENDING transaction (manual UPI fallback only — never with Cashfree gateway IDs)
  await assertSucceeds(
    studentADb.collection("transactions").doc("TXN_CF_001").set({
      userId: STUDENT_A_UID,
      userEmail: "studenta@example.com",
      productId: "PROD_MAT_1",
      materialId: "mat_1",
      materialTitle: "BA Ancient History Notes",
      amountInr: 99,
      currency: "INR",
      gatewayProvider: "UPI & QR Scanner",
      status: "PENDING",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Student A CANNOT spoof Cashfree payment/order/session IDs or cfEnvironment on client-created transactions
  await assertFails(
    studentADb.collection("transactions").doc("TXN_CF_SPOOF").set({
      userId: STUDENT_A_UID,
      userEmail: "studenta@example.com",
      productId: "PROD_MAT_1",
      materialId: "mat_1",
      materialTitle: "BA Ancient History Notes",
      amountInr: 99,
      currency: "INR",
      gatewayProvider: "Cashfree PG",
      cfPaymentId: "cf_spoof_123",
      status: "PENDING",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    studentADb.collection("transactions").doc("TXN_CF_ENV_SPOOF").set({
      userId: STUDENT_A_UID,
      userEmail: "studenta@example.com",
      productId: "PROD_MAT_1",
      materialId: "mat_1",
      materialTitle: "BA Ancient History Notes",
      amountInr: 99,
      currency: "INR",
      gatewayProvider: "Cashfree PG",
      cfEnvironment: "PRODUCTION",
      status: "PENDING",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Student A CANNOT set status to SUCCESS or VERIFIED
  await assertFails(
    studentADb.collection("transactions").doc("TXN_CF_001").update({
      status: "SUCCESS",
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    studentADb.collection("transactions").doc("TXN_CF_001").update({
      status: "VERIFIED",
      updatedAt: pastDate(1000),
    })
  );

  // Admin can save Cashfree public Worker URL + environment, but Firestore rules reject storing secrets
  await assertSucceeds(
    adminDb.collection("app_config").doc("payment_gateway").set({
      providerName: "Cashfree PG",
      merchantName: "EDUSANGAM",
      cashfreeEnabled: true,
      cashfreeEnvironment: "SANDBOX",
      paymentWorkerBaseUrl: "https://edusangam-payment.example.workers.dev",
      currency: "INR",
      enabled: false,
      updatedAt: now,
    })
  );
  await assertFails(
    adminDb.collection("app_config").doc("payment_gateway").set({
      providerName: "Cashfree PG",
      merchantName: "EDUSANGAM",
      cashfreeEnabled: true,
      cashfreeSecretKey: "cfsk_should_never_be_stored",
      currency: "INR",
      enabled: false,
      updatedAt: now,
    })
  );

  // Neither Student nor Admin client SDK can access webhook_events (backend Service Account only)
  await assertFails(studentADb.collection("webhook_events").doc("evt_1").get());
  await assertFails(studentADb.collection("webhook_events").doc("evt_1").set({ eventId: "evt_1" }));
  await assertFails(adminDb.collection("webhook_events").doc("evt_1").set({ eventId: "evt_1" }));
});

test("8. Live Chat Support strict student isolation & anti-admin-impersonation", async () => {
  const studentADb = studentContext(STUDENT_A_UID, "studenta@example.com").firestore();
  const studentBDb = studentContext(STUDENT_B_UID, "studentb@example.com").firestore();
  const adminDb = adminContext().firestore();
  const now = pastDate(3000);

  // Student A creates their own chat thread
  await assertSucceeds(
    studentADb.collection("support_chats").doc(STUDENT_A_UID).set({
      studentUid: STUDENT_A_UID,
      studentName: "Aarav Sharma",
      studentEmail: "studenta@example.com",
      lastMessage: "Hello Admin, need help with BA notes.",
      lastMessageSenderRole: "student",
      lastMessageAt: now,
      unreadByAdmin: 1,
      unreadByStudent: 0,
      status: "OPEN",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Student A sends a valid student message
  await assertSucceeds(
    studentADb.collection("support_chats").doc(STUDENT_A_UID).collection("messages").doc("msg_1").set({
      conversationId: STUDENT_A_UID,
      studentUid: STUDENT_A_UID,
      senderUid: STUDENT_A_UID,
      senderName: "Aarav Sharma",
      senderRole: "student",
      text: "Hello Admin, need help with BA notes.",
      status: "SENT",
      createdAt: now,
    })
  );

  // Student A CANNOT impersonate Admin in chat messages!
  await assertFails(
    studentADb.collection("support_chats").doc(STUDENT_A_UID).collection("messages").doc("msg_spoof").set({
      conversationId: STUDENT_A_UID,
      studentUid: STUDENT_A_UID,
      senderUid: STUDENT_A_UID,
      senderName: "Fake Admin",
      senderRole: "admin",
      text: "I am admin",
      status: "SENT",
      createdAt: now,
    })
  );

  // Student B CANNOT read Student A's chat, read messages, or list support_chats!
  await assertFails(studentBDb.collection("support_chats").doc(STUDENT_A_UID).get());
  await assertFails(studentBDb.collection("support_chats").get());
  await assertFails(
    studentBDb.collection("support_chats").doc(STUDENT_A_UID).collection("messages").doc("msg_1").get()
  );

  // Admin CAN list all support chats, reply as admin, mark student msg READ, and update admin_presence
  await assertSucceeds(adminDb.collection("support_chats").get());
  await assertSucceeds(
    adminDb.collection("support_chats").doc(STUDENT_A_UID).collection("messages").doc("msg_1").update({
      status: "READ",
      readAt: pastDate(1200),
    })
  );
  await assertSucceeds(
    adminDb.collection("support_chats").doc(STUDENT_A_UID).collection("messages").doc("msg_2").set({
      conversationId: STUDENT_A_UID,
      studentUid: STUDENT_A_UID,
      senderUid: ADMIN_UID,
      senderName: "EDUSANGAM Admin",
      senderRole: "admin",
      text: "Hi Aarav! How can I help?",
      status: "DELIVERED",
      createdAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    adminDb.collection("support_chats").doc(STUDENT_A_UID).update({
      lastMessage: "Hi Aarav! How can I help?",
      lastMessageSenderRole: "admin",
      lastMessageAt: pastDate(1000),
      unreadByAdmin: 0,
      unreadByStudent: 1,
      updatedAt: pastDate(1000),
    })
  );
  // Student A CAN mark Admin's reply as READ and clear own unreadByStudent counter
  await assertSucceeds(
    studentADb.collection("support_chats").doc(STUDENT_A_UID).collection("messages").doc("msg_2").update({
      status: "READ",
      readAt: pastDate(700),
    })
  );
  await assertSucceeds(
    studentADb.collection("support_chats").doc(STUDENT_A_UID).update({
      unreadByStudent: 0,
      updatedAt: pastDate(700),
    })
  );
  await assertSucceeds(
    adminDb.collection("app_config").doc("admin_presence").set({
      online: true,
      statusText: "Online • Live Support Available",
      updatedBy: ADMIN_UID,
      updatedAt: pastDate(500),
    })
  );
  // Student CANNOT modify admin_presence, only read it
  await assertSucceeds(studentADb.collection("app_config").doc("admin_presence").get());
  await assertFails(
    studentADb.collection("app_config").doc("admin_presence").set({
      online: false,
      statusText: "Hacked",
      updatedAt: pastDate(500),
    })
  );
});

test("9. Admin Broadcast Notifications & Student Read-Only Inbox Enforcement", async () => {
  const studentADb = studentContext(STUDENT_A_UID, "studenta@example.com").firestore();
  const studentBDb = studentContext(STUDENT_B_UID, "studentb@example.com").firestore();
  const adminDb = adminContext().firestore();
  const now = pastDate(3000);

  // Student A CANNOT create master broadcast notifications or inject into user inboxes!
  await assertFails(
    studentADb.collection("notifications").doc("bcast_fake").set({
      title: "Fake Alert",
      message: "Hacked broadcast",
      audienceType: "ALL",
      sentBy: STUDENT_A_UID,
      createdAt: now,
    })
  );
  await assertFails(
    studentADb.collection("users").doc(STUDENT_A_UID).collection("notifications").doc("bcast_fake").set({
      notificationId: "bcast_fake",
      userId: STUDENT_A_UID,
      title: "Fake",
      message: "Fake",
      read: false,
      createdAt: now,
    })
  );

  // Admin CAN create master broadcast and deliver to Student A inbox
  await assertSucceeds(
    adminDb.collection("notifications").doc("bcast_1").set({
      title: "BA 3rd Year Notes Live",
      message: "New History notes are now available.",
      audienceType: "ALL",
      targetUids: [],
      targetGroup: "",
      destinationType: "COURSE",
      destinationId: "BA",
      destinationLabel: "Open BA Programme",
      sentBy: ADMIN_UID,
      sentByEmail: ADMIN_EMAIL,
      recipientCount: 1,
      pushSentCount: 0,
      pushFailedCount: 0,
      archived: false,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("users").doc(STUDENT_A_UID).collection("notifications").doc("bcast_1").set({
      notificationId: "bcast_1",
      userId: STUDENT_A_UID,
      title: "BA 3rd Year Notes Live",
      message: "New History notes are now available.",
      audienceType: "ALL",
      destinationType: "COURSE",
      destinationId: "BA",
      destinationLabel: "Open BA Programme",
      read: false,
      createdAt: now,
    })
  );

  // Student B CANNOT read Student A's notifications
  await assertFails(
    studentBDb.collection("users").doc(STUDENT_A_UID).collection("notifications").doc("bcast_1").get()
  );

  // Student A CAN read own notification and mark it read: true
  await assertSucceeds(
    studentADb.collection("users").doc(STUDENT_A_UID).collection("notifications").doc("bcast_1").get()
  );
  await assertSucceeds(
    studentADb.collection("users").doc(STUDENT_A_UID).collection("notifications").doc("bcast_1").update({
      read: true,
      readAt: pastDate(500),
    })
  );

  // Student A CANNOT tamper with notification title or message
  await assertFails(
    studentADb.collection("users").doc(STUDENT_A_UID).collection("notifications").doc("bcast_1").update({
      title: "Tampered Title",
    })
  );
});

test("10. FCM device tokens are strictly owner-scoped", async () => {
  const studentADb = studentContext(STUDENT_A_UID, "studenta@example.com").firestore();
  const studentBDb = studentContext(STUDENT_B_UID, "studentb@example.com").firestore();
  const now = pastDate(2000);

  await assertSucceeds(
    studentADb.collection("users").doc(STUDENT_A_UID).collection("fcm_tokens").doc("tok_abc").set({
      token: "fcm_live_token_sample_1234567890",
      deviceId: "dev_android_001",
      deviceName: "Pixel 8",
      platform: "android",
      updatedAt: now,
    })
  );
  await assertFails(
    studentBDb.collection("users").doc(STUDENT_A_UID).collection("fcm_tokens").doc("tok_abc").get()
  );
  await assertSucceeds(
    studentADb.collection("users").doc(STUDENT_A_UID).collection("fcm_tokens").doc("tok_abc").delete()
  );
});

test("11. Cashfree payment_gateway settings save (exact 15-field Kotlin payload & strict admin-only bounds)", async () => {
  const superAdminDb = adminContext().firestore();
  const mixedCaseSuperAdminDb = testEnv
    .authenticatedContext("owner_admin_mixed", {
      email: "RishabhSoni962@gmail.com",
      email_verified: true,
    })
    .firestore();
  const unverifiedSuperAdminDb = testEnv
    .authenticatedContext("owner_admin_unverified", {
      email: ADMIN_EMAIL,
      email_verified: false,
    })
    .firestore();
  const delegatedAdminUid = "delegated_admin_789";
  const delegatedAdminDb = studentContext(delegatedAdminUid, "delegated@example.com").firestore();
  const studentADb = studentContext(STUDENT_A_UID, "studenta@example.com").firestore();
  const now = pastDate(2000);

  // Exact 15-key payload generated by EduSangamRepository.savePaymentGatewayConfig(...)
  const exactKotlinPayload = {
    providerName: "Cashfree PG",
    merchantName: "EDUSANGAM",
    publicKeyId: "",
    orderCreationUrl: "",
    verificationApiUrl: "",
    upiMerchantHandle: "",
    qrImageBase64: "",
    paymentInstructions: "Pay securely via Cashfree Checkout (UPI / Cards / NetBanking).",
    cashfreeEnabled: true,
    cashfreeEnvironment: "PRODUCTION",
    paymentWorkerBaseUrl: "https://edusangam-payment.rishabhsoni9621.workers.dev",
    cloudFunctionsBaseUrl: "",
    currency: "INR",
    enabled: false,
    updatedAt: now,
  };

  // 1) Bootstrapped Super Admin (lowercase email, verified) succeeds on create & update
  await assertSucceeds(
    superAdminDb.collection("app_config").doc("payment_gateway").set(exactKotlinPayload)
  );
  await assertSucceeds(
    superAdminDb.collection("app_config").doc("payment_gateway").set({
      ...exactKotlinPayload,
      cashfreeEnvironment: "SANDBOX",
      updatedAt: pastDate(1000),
    })
  );

  // 2) Bootstrapped Super Admin with mixed-case email claim (verified) succeeds
  await assertSucceeds(
    mixedCaseSuperAdminDb.collection("app_config").doc("payment_gateway").set({
      ...exactKotlinPayload,
      cashfreeEnvironment: "PRODUCTION",
      updatedAt: pastDate(500),
    })
  );

  // 3) Delegated Admin present in /admins/{uid} succeeds
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("admins").doc(delegatedAdminUid).set({
      email: "delegated@example.com",
      displayName: "Delegated Admin",
      grantedBy: ADMIN_UID,
      createdAt: now,
    });
  });
  await assertSucceeds(
    delegatedAdminDb.collection("app_config").doc("payment_gateway").set(exactKotlinPayload)
  );

  // 4) Normal Student CANNOT write or update app_config/payment_gateway (only read)
  await assertSucceeds(studentADb.collection("app_config").doc("payment_gateway").get());
  await assertFails(
    studentADb.collection("app_config").doc("payment_gateway").set(exactKotlinPayload)
  );
  await assertFails(
    studentADb.collection("app_config").doc("payment_gateway").update({
      merchantName: "HACKED",
      updatedAt: pastDate(500),
    })
  );

  // 5) Unverified Super Admin email CANNOT write app_config/payment_gateway
  await assertFails(
    unverifiedSuperAdminDb.collection("app_config").doc("payment_gateway").set(exactKotlinPayload)
  );

  // 6) Unauthorized extra / secret fields or invalid environment values are rejected even for Super Admin
  await assertFails(
    superAdminDb.collection("app_config").doc("payment_gateway").set({
      ...exactKotlinPayload,
      cashfreeSecretKey: "cfsk_forbidden_secret",
    })
  );
  await assertFails(
    superAdminDb.collection("app_config").doc("payment_gateway").set({
      ...exactKotlinPayload,
      unexpectedField: "not_allowed",
    })
  );
  await assertFails(
    superAdminDb.collection("app_config").doc("payment_gateway").set({
      ...exactKotlinPayload,
      cashfreeEnvironment: "STAGING",
    })
  );
});

test("12. Single Active Session: lazy migration, device takeover, Admin Force Logout & zero purchase/PDF disruption", async () => {
  const studentADb = studentContext(STUDENT_A_UID, "studenta@example.com").firestore();
  const studentBDb = studentContext(STUDENT_B_UID, "studentb@example.com").firestore();
  const adminDb = adminContext().firestore();
  const now = pastDate(10000);

  // Seed a legacy existing user doc (no new session fields), a paid PDF, purchase entitlement & transaction
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(STUDENT_A_UID).set({
      userId: STUDENT_A_UID,
      email: "studenta@example.com",
      fullName: "Legacy Existing Student",
      phone: "9876543210",
      programmePref: "Bachelor of Arts (BA)",
      role: "student",
      accountStatus: "active",
      registeredDeviceId: "legacy_dev_hash_0001",
      registeredDeviceName: "Redmi Note 10",
      activeSessionId: "legacy_sess_01",
      deviceResetCount: 2,
      createdAt: now,
      updatedAt: now,
      lastLoginAt: now,
    });
    await db.collection("study_materials").doc("mat_legacy").set({
      universityId: "univ_allahabad",
      programmeId: "prog_uoa_ba",
      academicYearId: "yr_ba_1",
      semesterId: "sem_ba_1",
      subjectId: "sub_ba_1",
      title: "Legacy Purchased History PDF",
      priceInr: 99,
      pageCount: 20,
      fileSizeBytes: 120000,
      chunkCount: 1,
      sha256Checksum: "0123456789abcdef0123456789abcdef",
      published: true,
      uploadedBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("pdf_vault").doc("mat_legacy").collection("chunks").doc("chunk_0").set({
      materialId: "mat_legacy",
      chunkIndex: 0,
      payloadBase64: "JVBERi0xLjQK",
      updatedAt: now,
    });
    await db.collection("users").doc(STUDENT_A_UID).collection("purchases").doc("mat_legacy").set({
      userId: STUDENT_A_UID,
      materialId: "mat_legacy",
      materialTitle: "Legacy Purchased History PDF",
      transactionId: "TXN_LEGACY_01",
      amountInr: 99,
      paymentStatus: "SUCCESS",
      verifiedBy: ADMIN_UID,
      purchasedAt: now,
    });
    await db.collection("transactions").doc("TXN_LEGACY_01").set({
      userId: STUDENT_A_UID,
      userEmail: "studenta@example.com",
      materialId: "mat_legacy",
      materialTitle: "Legacy Purchased History PDF",
      amountInr: 99,
      currency: "INR",
      gatewayProvider: "Cashfree PG",
      status: "SUCCESS",
      createdAt: now,
      updatedAt: now,
    });
  });

  // 1) Existing legacy student logs in on a brand-new phone (lazy migration partial update)
  await assertSucceeds(
    studentADb.collection("users").doc(STUDENT_A_UID).update({
      activeSessionId: "sess_migrated_device_b_0001",
      activeDeviceId: "new_phone_hash_9999",
      activeDeviceName: "Samsung Galaxy S24",
      sessionStartedAt: pastDate(4000),
      sessionMode: "single_active_session",
      lastLoginAt: pastDate(4000),
      updatedAt: pastDate(4000),
    })
  );

  // Verify legacy fields, profile fields, purchases, transactions, and PDF access are 100% preserved!
  const migratedSnap = await assertSucceeds(studentADb.collection("users").doc(STUDENT_A_UID).get());
  const migratedData = migratedSnap.data();
  if (
    migratedData.registeredDeviceId !== "legacy_dev_hash_0001" ||
    migratedData.deviceResetCount !== 2 ||
    migratedData.fullName !== "Legacy Existing Student" ||
    migratedData.sessionMode !== "single_active_session"
  ) {
    throw new Error("Legacy profile fields were not preserved during lazy migration!");
  }
  await assertSucceeds(
    studentADb.collection("users").doc(STUDENT_A_UID).collection("purchases").doc("mat_legacy").get()
  );
  await assertSucceeds(
    studentADb.collection("pdf_vault").doc("mat_legacy").collection("chunks").doc("chunk_0").get()
  );
  await assertSucceeds(studentADb.collection("transactions").doc("TXN_LEGACY_01").get());

  // 2) Student logs in on a third device (session takeover partial update)
  await assertSucceeds(
    studentADb.collection("users").doc(STUDENT_A_UID).update({
      activeSessionId: "sess_takeover_device_c_0002",
      activeDeviceId: "third_phone_hash_7777",
      activeDeviceName: "OnePlus 13",
      sessionStartedAt: pastDate(3000),
      sessionMode: "single_active_session",
      lastLoginAt: pastDate(3000),
      updatedAt: pastDate(3000),
    })
  );

  // 3) Anti-tampering: Student CANNOT set sessionRevokedAt, clear activeSessionId, or alter registeredDeviceId/role
  await assertFails(
    studentADb.collection("users").doc(STUDENT_A_UID).update({
      activeSessionId: "sess_tamper_0003",
      sessionRevokedAt: pastDate(2000),
      updatedAt: pastDate(2000),
    })
  );
  await assertFails(
    studentADb.collection("users").doc(STUDENT_A_UID).update({
      activeSessionId: "",
      activeDeviceId: "",
      activeDeviceName: "",
      updatedAt: pastDate(2000),
    })
  );
  await assertFails(
    studentADb.collection("users").doc(STUDENT_A_UID).update({
      activeSessionId: "sess_tamper_0004",
      registeredDeviceId: "overwritten_legacy_id",
      updatedAt: pastDate(2000),
    })
  );
  await assertFails(
    studentBDb.collection("users").doc(STUDENT_A_UID).update({
      activeSessionId: "sess_hijack_by_b_0001",
      activeDeviceId: "attacker_device",
      activeDeviceName: "Attacker Phone",
      sessionStartedAt: pastDate(2000),
      sessionMode: "single_active_session",
      lastLoginAt: pastDate(2000),
      updatedAt: pastDate(2000),
    })
  );

  // 4) Super Admin executes Force Logout (clears activeSessionId & stamps sessionRevokedAt)
  await assertSucceeds(
    adminDb.collection("users").doc(STUDENT_A_UID).update({
      activeSessionId: "",
      activeDeviceId: "",
      activeDeviceName: "",
      sessionRevokedAt: pastDate(1500),
      updatedAt: pastDate(1500),
    })
  );

  // 5) Student signs back in after Force Logout and still has full access to purchased PDFs
  await assertSucceeds(
    studentADb.collection("users").doc(STUDENT_A_UID).update({
      activeSessionId: "sess_relogin_after_admin_0005",
      activeDeviceId: "third_phone_hash_7777",
      activeDeviceName: "OnePlus 13",
      sessionStartedAt: pastDate(500),
      sessionMode: "single_active_session",
      lastLoginAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(
    studentADb.collection("pdf_vault").doc("mat_legacy").collection("chunks").doc("chunk_0").get()
  );

  // 6) New Single Active Session security log event types are accepted and remain append-only
  for (const eventType of [
    "SESSION_MIGRATED",
    "SESSION_STARTED",
    "SESSION_TAKEN_OVER",
    "SESSION_REVOKED_BY_OTHER_DEVICE",
  ]) {
    await assertSucceeds(
      studentADb.collection("security_logs").doc(`log_${eventType}`).set({
        userId: STUDENT_A_UID,
        userEmail: "studenta@example.com",
        eventType,
        deviceId: "third_phone_hash_7777",
        deviceName: "OnePlus 13",
        details: `Audit check for ${eventType}`,
        createdAt: pastDate(400),
      })
    );
  }
  await assertSucceeds(
    adminDb.collection("security_logs").doc("log_SESSION_FORCE_LOGGED_OUT").set({
      userId: STUDENT_A_UID,
      userEmail: "studenta@example.com",
      eventType: "SESSION_FORCE_LOGGED_OUT",
      deviceId: "ADMIN_PANEL",
      deviceName: "Super Admin Force Logout",
      details: "Admin terminated active session",
      createdAt: pastDate(300),
    })
  );
});

test("13. PDF Highlights & Annotations: strict owner isolation, page-wise query, schema bounds & admin non-overwrite", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const studentADb = studentContext(STUDENT_A_UID, "studenta@example.com").firestore();
  const studentBDb = studentContext(STUDENT_B_UID, "studentb@example.com").firestore();
  const adminDb = adminContext().firestore();

  const pdfId = "mat_uoa_ba_hist_01";
  const annId = "ann_page0_line1";
  const created = pastDate(5000);
  const updated = pastDate(2000);

  const validAnnotation = {
    userId: STUDENT_A_UID,
    pdfId,
    pageNumber: 0,
    color: "YELLOW",
    left: 0.12,
    top: 0.24,
    right: 0.78,
    bottom: 0.275,
    selectedText: "Mughal administrative reforms under Akbar",
    clientHash: "p0_120_240_780_275_YELLOW",
    createdAt: created,
    updatedAt: created,
  };

  const studentAItems = studentADb
    .collection("users")
    .doc(STUDENT_A_UID)
    .collection("pdf_annotations")
    .doc(pdfId)
    .collection("items");

  // 1) Unauthenticated user CANNOT read or write annotations
  await assertFails(
    unauthDb
      .collection("users")
      .doc(STUDENT_A_UID)
      .collection("pdf_annotations")
      .doc(pdfId)
      .collection("items")
      .doc(annId)
      .set(validAnnotation)
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(STUDENT_A_UID)
      .collection("pdf_annotations")
      .doc(pdfId)
      .collection("items")
      .get()
  );

  // 2) Student A CAN create, get, page-wise list, update, and delete own annotations
  await assertSucceeds(studentAItems.doc(annId).set(validAnnotation));
  await assertSucceeds(studentAItems.doc(annId).get());
  await assertSucceeds(studentAItems.where("pageNumber", "==", 0).get());
  await assertSucceeds(studentAItems.where("pageNumber", "in", [0, 1]).get());
  await assertSucceeds(studentAItems.get());

  // Partial update on mutable fields succeeds (preserving userId, pdfId, pageNumber, createdAt)
  await assertSucceeds(
    studentAItems.doc(annId).update({
      color: "GREEN",
      selectedText: "Updated note on Akbar's revenue system",
      clientHash: "p0_120_240_780_275_GREEN",
      updatedAt: updated,
    })
  );

  // 3) Student B CANNOT read, list, create, update, or delete Student A's annotations
  const studentBViewOfA = studentBDb
    .collection("users")
    .doc(STUDENT_A_UID)
    .collection("pdf_annotations")
    .doc(pdfId)
    .collection("items");
  await assertFails(studentBViewOfA.doc(annId).get());
  await assertFails(studentBViewOfA.where("pageNumber", "==", 0).get());
  await assertFails(studentBViewOfA.doc("ann_inject").set({ ...validAnnotation, userId: STUDENT_B_UID }));
  await assertFails(studentBViewOfA.doc(annId).update({ color: "PINK", updatedAt: pastDate(1000) }));
  await assertFails(studentBViewOfA.doc(annId).delete());

  // 4) Super Admin CANNOT read, overwrite, or delete Student A's personal annotations!
  const adminViewOfA = adminDb
    .collection("users")
    .doc(STUDENT_A_UID)
    .collection("pdf_annotations")
    .doc(pdfId)
    .collection("items");
  await assertFails(adminViewOfA.doc(annId).get());
  await assertFails(adminViewOfA.where("pageNumber", "==", 0).get());
  await assertFails(adminViewOfA.doc(annId).update({ color: "BLUE", updatedAt: pastDate(1000) }));
  await assertFails(adminViewOfA.doc(annId).delete());

  // Super Admin CAN still create and manage their OWN personal annotations under their own UID
  await assertSucceeds(
    adminDb
      .collection("users")
      .doc(ADMIN_UID)
      .collection("pdf_annotations")
      .doc(pdfId)
      .collection("items")
      .doc("ann_admin_own")
      .set({
        ...validAnnotation,
        userId: ADMIN_UID,
      })
  );

  // 5) Schema, coordinate bounds, color enum, immutability & shadow-field hardening
  // Invalid color enum
  await assertFails(
    studentAItems.doc("ann_bad_color").set({
      ...validAnnotation,
      color: "PURPLE",
    })
  );
  // Out-of-bounds / inverted coordinates (right <= left)
  await assertFails(
    studentAItems.doc("ann_bad_coords").set({
      ...validAnnotation,
      left: 0.7,
      right: 0.5,
    })
  );
  // Shadow field injection
  await assertFails(
    studentAItems.doc("ann_shadow").set({
      ...validAnnotation,
      isVerified: true,
    })
  );
  // Immutable field tampering (createdAt / pageNumber / userId)
  await assertFails(
    studentAItems.doc(annId).update({
      pageNumber: 2,
      updatedAt: pastDate(800),
    })
  );
  await assertFails(
    studentAItems.doc(annId).update({
      createdAt: pastDate(800),
      updatedAt: pastDate(800),
    })
  );
  // Future timestamp tampering
  await assertFails(
    studentAItems.doc("ann_future_ts").set({
      ...validAnnotation,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // 6) Student A CAN delete own annotation (Eraser / Clear All)
  await assertSucceeds(studentAItems.doc(annId).delete());
});

test("14. BA Free Study Material Library: BA-only read access, disabled hiding, B.Sc. lockout, and Admin-only CRUD", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const baStudentDb = studentContext(STUDENT_A_UID, "bastudent@example.com").firestore();
  const bscStudentDb = studentContext(STUDENT_B_UID, "bscstudent@example.com").firestore();
  const adminDb = adminContext().firestore();

  const created = pastDate(5000);
  const updated = pastDate(2000);

  // Seed active BA student profile & active B.Sc. student profile
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(STUDENT_A_UID).set({
      userId: STUDENT_A_UID,
      email: "bastudent@example.com",
      fullName: "Ananya BA Student",
      programmePref: "Bachelor of Arts (BA)",
      role: "student",
      accountStatus: "active",
      registeredDeviceId: "dev_ba_01",
      registeredDeviceName: "Pixel 8",
      activeSessionId: "sess_ba_01",
      deviceResetCount: 0,
      createdAt: created,
      updatedAt: created,
    });
    await db.collection("users").doc(STUDENT_B_UID).set({
      userId: STUDENT_B_UID,
      email: "bscstudent@example.com",
      fullName: "Rohan BSc Student",
      programmePref: "Bachelor of Science (B.Sc.)",
      role: "student",
      accountStatus: "active",
      registeredDeviceId: "dev_bsc_01",
      registeredDeviceName: "Samsung S24",
      activeSessionId: "sess_bsc_01",
      deviceResetCount: 0,
      createdAt: created,
      updatedAt: created,
    });
  });

  const validSem1 = {
    name: "Semester 1",
    semesterNumber: 1,
    sortOrder: 1,
    enabled: true,
    createdAt: created,
    updatedAt: created,
  };
  const disabledSem = {
    name: "Semester 6",
    semesterNumber: 6,
    sortOrder: 6,
    enabled: false,
    createdAt: created,
    updatedAt: created,
  };
  const validSubject = {
    name: "Indian Economy",
    subtitle: "Study material • PDF / Online",
    description: "Core BA Indian Economy notes",
    medium: "English Medium",
    sortOrder: 1,
    enabled: true,
    createdAt: created,
    updatedAt: created,
  };
  const disabledSubject = {
    name: "Hidden Subject",
    subtitle: "Study material • PDF / Online",
    medium: "English Medium",
    sortOrder: 99,
    enabled: false,
    createdAt: created,
    updatedAt: created,
  };
  const validMaterial = {
    subjectId: "fl_subj_indian_economy",
    semesterId: "fl_sem_1",
    subjectName: "Indian Economy",
    semesterName: "Semester 1",
    title: "Unit 1 – Structure of Indian Economy",
    description: "Complete free revision notes for BA Semester 1",
    storagePath: "r2://edusangam-pdfs/pdfs/fl_mat_econ_u1.pdf",
    fileSizeBytes: 245000,
    pageCount: 18,
    sha256Checksum: "abcdef0123456789abcdef0123456789",
    enabled: true,
    uploadedBy: ADMIN_UID,
    createdAt: created,
    updatedAt: created,
  };
  const disabledMaterial = {
    ...validMaterial,
    title: "Draft Unit 2 – Disabled",
    storagePath: "r2://edusangam-pdfs/pdfs/fl_mat_econ_u2.pdf",
    enabled: false,
  };

  // 1) Students (BA or B.Sc.) and unauthenticated users CANNOT create semesters, subjects, or materials
  await assertFails(unauthDb.collection("free_library_semesters").doc("fl_sem_1").set(validSem1));
  await assertFails(baStudentDb.collection("free_library_semesters").doc("fl_sem_1").set(validSem1));
  await assertFails(baStudentDb.collection("free_library_subjects").doc("fl_subj_indian_economy").set(validSubject));
  await assertFails(bscStudentDb.collection("free_library_materials").doc("fl_mat_econ_u1").set(validMaterial));

  // 2) Admin cannot create material with dangling subjectId/semesterId (referential integrity!)
  await assertFails(
    adminDb.collection("free_library_materials").doc("fl_mat_orphan").set(validMaterial)
  );

  // 3) Admin CAN create semesters, subjects, and linked materials
  await assertSucceeds(adminDb.collection("free_library_semesters").doc("fl_sem_1").set(validSem1));
  await assertSucceeds(adminDb.collection("free_library_semesters").doc("fl_sem_6").set(disabledSem));
  await assertSucceeds(adminDb.collection("free_library_subjects").doc("fl_subj_indian_economy").set(validSubject));
  await assertSucceeds(adminDb.collection("free_library_subjects").doc("fl_subj_hidden").set(disabledSubject));
  await assertSucceeds(adminDb.collection("free_library_materials").doc("fl_mat_econ_u1").set(validMaterial));
  await assertSucceeds(adminDb.collection("free_library_materials").doc("fl_mat_econ_u2").set(disabledMaterial));

  // 4) BA student CAN read enabled items with aligned .where("enabled", "==", true) queries
  await assertSucceeds(baStudentDb.collection("free_library_semesters").doc("fl_sem_1").get());
  await assertSucceeds(baStudentDb.collection("free_library_semesters").where("enabled", "==", true).get());
  await assertSucceeds(baStudentDb.collection("free_library_subjects").doc("fl_subj_indian_economy").get());
  await assertSucceeds(baStudentDb.collection("free_library_subjects").where("enabled", "==", true).get());
  await assertSucceeds(baStudentDb.collection("free_library_materials").doc("fl_mat_econ_u1").get());
  await assertSucceeds(baStudentDb.collection("free_library_materials").where("enabled", "==", true).get());

  // 5) BA student CANNOT read disabled items or run unfiltered list queries
  await assertFails(baStudentDb.collection("free_library_semesters").doc("fl_sem_6").get());
  await assertFails(baStudentDb.collection("free_library_subjects").doc("fl_subj_hidden").get());
  await assertFails(baStudentDb.collection("free_library_materials").doc("fl_mat_econ_u2").get());
  await assertFails(baStudentDb.collection("free_library_materials").get());

  // 6) B.Sc. student is STRICTLY BLOCKED even from enabled BA free library items!
  await assertFails(bscStudentDb.collection("free_library_semesters").doc("fl_sem_1").get());
  await assertFails(bscStudentDb.collection("free_library_semesters").where("enabled", "==", true).get());
  await assertFails(bscStudentDb.collection("free_library_subjects").doc("fl_subj_indian_economy").get());
  await assertFails(bscStudentDb.collection("free_library_subjects").where("enabled", "==", true).get());
  await assertFails(bscStudentDb.collection("free_library_materials").doc("fl_mat_econ_u1").get());
  await assertFails(bscStudentDb.collection("free_library_materials").where("enabled", "==", true).get());

  // 7) Unauthenticated user is strictly blocked
  await assertFails(unauthDb.collection("free_library_subjects").where("enabled", "==", true).get());
  await assertFails(unauthDb.collection("free_library_materials").doc("fl_mat_econ_u1").get());

  // 8) Admin CAN read all (including disabled), update title/enabled, and delete; immutability & shadow-field checks hold
  await assertSucceeds(adminDb.collection("free_library_materials").get());
  await assertSucceeds(
    adminDb.collection("free_library_materials").doc("fl_mat_econ_u1").update({
      title: "Unit 1 – Indian Economy (Revised)",
      enabled: false,
      updatedAt: updated,
    })
  );
  // Shadow field rejected even for Admin
  await assertFails(
    adminDb.collection("free_library_subjects").doc("fl_subj_shadow").set({
      ...validSubject,
      priceInr: 99,
    })
  );
  // Mutating createdAt rejected
  await assertFails(
    adminDb.collection("free_library_materials").doc("fl_mat_econ_u1").update({
      createdAt: updated,
      updatedAt: updated,
    })
  );
  // Student cannot update or delete
  await assertFails(
    baStudentDb.collection("free_library_materials").doc("fl_mat_econ_u1").delete()
  );
  // Admin can delete cleanly
  await assertSucceeds(adminDb.collection("free_library_materials").doc("fl_mat_econ_u2").delete());
});

// =========================================================================
// TEST 15: PDF PEN STROKES (kind='PEN', strokePath, owner-only privacy)
// =========================================================================
test("15. PDF pen annotations persist strokePath under owner UID and enforce strict schema & isolation", async () => {
  const studentADb = studentContext(STUDENT_A_UID, "studenta@example.com").firestore();
  const studentBDb = studentContext(STUDENT_B_UID, "studentb@example.com").firestore();
  const adminDb = adminContext().firestore();

  const pdfId = "mat_ba_econ_pen_01";
  const penId = "ann_pen_stroke_01";
  const created = pastDate(5000);
  const updated = pastDate(2000);

  const validPenStroke = {
    userId: STUDENT_A_UID,
    pdfId,
    pageNumber: 2,
    color: "BLUE",
    kind: "PEN",
    strokePath: "0.1200,0.4500;0.3400,0.4520;0.6800,0.4510",
    left: 0.12,
    top: 0.445,
    right: 0.68,
    bottom: 0.457,
    clientHash: "pen_p2_120_445_680_457_BLUE_3",
    createdAt: created,
    updatedAt: created,
  };

  const studentAItems = studentADb
    .collection("users")
    .doc(STUDENT_A_UID)
    .collection("pdf_annotations")
    .doc(pdfId)
    .collection("items");

  // 1) Owner CAN create, read, update, and erase own pen stroke
  await assertSucceeds(studentAItems.doc(penId).set(validPenStroke));
  await assertSucceeds(studentAItems.doc(penId).get());
  await assertSucceeds(
    studentAItems.doc(penId).update({
      color: "PINK",
      kind: "PEN",
      strokePath: "0.1200,0.4500;0.4000,0.4550;0.7200,0.4510",
      right: 0.72,
      clientHash: "pen_p2_120_445_720_457_PINK_3",
      updatedAt: updated,
    })
  );

  // 2) Invalid kind enum is rejected
  await assertFails(
    studentAItems.doc("ann_pen_bad_kind").set({
      ...validPenStroke,
      kind: "ERASER",
    })
  );

  // 3) Overly huge strokePath (>8000 chars) is rejected
  await assertFails(
    studentAItems.doc("ann_pen_huge_path").set({
      ...validPenStroke,
      strokePath: "0.1,0.1;".repeat(1200),
    })
  );

  // 4) Student B and Super Admin CANNOT read or delete Student A's pen strokes
  const studentBView = studentBDb
    .collection("users")
    .doc(STUDENT_A_UID)
    .collection("pdf_annotations")
    .doc(pdfId)
    .collection("items");
  const adminView = adminDb
    .collection("users")
    .doc(STUDENT_A_UID)
    .collection("pdf_annotations")
    .doc(pdfId)
    .collection("items");
  await assertFails(studentBView.doc(penId).get());
  await assertFails(studentBView.doc(penId).delete());
  await assertFails(adminView.doc(penId).get());
  await assertFails(adminView.doc(penId).delete());

  // 5) Owner CAN erase (delete) their own pen stroke
  await assertSucceeds(studentAItems.doc(penId).delete());
});

// =========================================================================
// TEST 16: FLAT SEARCHABLE FREE LIBRARY (subjectId='open_free_library')
// =========================================================================
test("16. Flat Free Library allows Super Admin CRUD without subject hierarchy and student read-only access", async () => {
  const adminDb = adminContext().firestore();
  const studentDb = studentContext(STUDENT_A_UID, "studenta@example.com").firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  const created = pastDate(5000);
  const updated = pastDate(2000);
  const materialId = "open_free_const_india_01";

  const validOpenFreeMaterial = {
    universityId: "uoa",
    programmeId: "ba",
    academicYearId: "ba_y1",
    semesterId: "ba_y1_s1",
    subjectId: "open_free_library",
    productId: materialId,
    category: "OPEN_FREE_LIBRARY",
    storagePath: `r2://edusangam-pdfs/pdfs/${materialId}.pdf`,
    title: "Constitution of India Quick Guide",
    description: "",
    priceInr: 0,
    materialType: "NOTES",
    isFree: true,
    examYear: "",
    pageCount: 18,
    fileSizeBytes: 512000,
    chunkCount: 1,
    sha256Checksum: "abcdef0123456789abcdef0123456789",
    published: true,
    uploadedBy: ADMIN_UID,
    createdAt: created,
    updatedAt: created,
  };

  // 1) Student CANNOT create flat Free Library materials
  await assertFails(
    studentDb.collection("study_materials").doc(materialId).set(validOpenFreeMaterial)
  );

  // 2) Super Admin CAN create flat Free Library material without creating any subject doc
  await assertSucceeds(
    adminDb.collection("study_materials").doc(materialId).set(validOpenFreeMaterial)
  );

  // 3) Signed-in student CAN read published flat Free Library material; unauthenticated CANNOT
  await assertSucceeds(studentDb.collection("study_materials").doc(materialId).get());
  await assertFails(unauthDb.collection("study_materials").doc(materialId).get());

  // 4) Super Admin CAN rename PDF title; student CANNOT update or delete
  await assertSucceeds(
    adminDb.collection("study_materials").doc(materialId).update({
      title: "Indian Constitution Handbook (Updated)",
      updatedAt: updated,
    })
  );
  await assertFails(
    studentDb.collection("study_materials").doc(materialId).update({
      title: "Tampered Title",
      updatedAt: updated,
    })
  );
  await assertFails(studentDb.collection("study_materials").doc(materialId).delete());

  // 5) Super Admin CAN delete flat Free Library material
  await assertSucceeds(adminDb.collection("study_materials").doc(materialId).delete());
});







