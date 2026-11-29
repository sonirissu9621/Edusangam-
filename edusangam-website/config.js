/**
 * EduSangam Official Website — Central Public Configuration
 *
 * IMPORTANT SECURITY NOTICE:
 * - This file is loaded publicly in the browser.
 * - NEVER put Firebase Admin SDK credentials, Cashfree Secret Key, Cashfree App ID,
 *   or any private API keys in this file.
 * - Replace CONTACT_EMAIL below with your real official support email address
 *   before publishing the website to GitHub Pages.
 */

window.EDUSANGAM_CONFIG = {
  brandName: "EduSangam",
  tagline: "Learn. Explore. Grow.",
  siteUrl: "https://sonirissu9621.github.io/edusangam-website/",

  // Official Android APK GitHub Release URL
  androidApkUrl:
    "https://github.com/sonirissu9621/Edusangam-/releases/download/v1.0.0/app-debug.apk",
  androidReleaseVersion: "v1.0.0",
  androidMinSdkLabel: "Android 7.0 (API 24) and above",

  // REQUIRED BEFORE PUBLISHING:
  // Replace this placeholder with your real official EduSangam support email address.
  contactEmail: "[REPLACE_WITH_OFFICIAL_CONTACT_EMAIL]",

  // OPTIONAL: Update support hours if you wish to display them on Contact Us
  supportHours: "[CONFIGURE_SUPPORT_HOURS_BEFORE_PUBLISHING]",

  // Policy effective date — update whenever you revise legal policies
  policyLastUpdated: "Update before publishing",

  // FUTURE PAYMENT GATEWAY INTEGRATION (NOT YET ACTIVE — PENDING MERCHANT APPROVAL)
  // Once PhonePe Payment Gateway merchant approval and secure backend endpoints
  // are deployed, configure ONLY the public HTTPS backend base URL below.
  // Keep all PhonePe Client ID / Client Secret / Salt credentials strictly on the server.
  paymentGateway: {
    provider: "PhonePe Payment Gateway",
    enabled: false,
    statusLabel: "Preparation Stage — Pending Merchant Approval",
    backendApiBaseUrl: "",
  },
};
