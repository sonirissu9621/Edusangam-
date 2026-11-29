# EduSangam Official Website

**Tagline:** Learn. Explore. Grow.  
**Target GitHub Pages URL:** `https://sonirissu9621.github.io/edusangam-website/`

This directory (`edusangam-website/`) contains the standalone, static official website for **EduSangam**. It is completely separated from the EduSangam Android application and requires **no paid hosting** and **no build step** to publish on GitHub Pages.

---

## Pages Included

1. `index.html` — Home (Hero, Study Materials, Subject Resources, Workflow, Why EduSangam, FAQ, Contact Preview)
2. `about.html` — About Us
3. `download.html` — Download Android App (Official GitHub APK release link & browser installation guide)
4. `study-materials.html` — Study Materials & Individual Paid PDF Access Guide
5. `privacy-policy.html` — Privacy Policy
6. `terms-and-conditions.html` — Terms and Conditions
7. `refund-policy.html` — Refund and Cancellation Policy
8. `contact.html` — Contact Us (Interactive email support form & student/payment/refund/privacy guidance)
9. `404.html` — GitHub Pages fallback page

---

## Required Owner Configuration Before Publishing

Open **`config.js`** and replace the explicit placeholders before publishing:

- `contactEmail`: Replace `"[REPLACE_WITH_OFFICIAL_CONTACT_EMAIL]"` with your real official support email address.
- `supportHours`: Replace `"[CONFIGURE_SUPPORT_HOURS_BEFORE_PUBLISHING]"` with your real support hours (or clear text such as `"Monday to Saturday, 10:00 AM – 6:00 PM IST"`).
- `policyLastUpdated`: Set the actual publication date (e.g., `"November 2026"`).

> **Security Rule:** Never put Firebase Admin SDK credentials, PhonePe Client Secret / Salt Keys, or any private API keys inside `config.js` or any frontend file.

---

## Deploy to Free GitHub Pages

Target URL: `https://sonirissu9621.github.io/edusangam-website/`

1. Create a new GitHub repository named **`edusangam-website`** under your GitHub account (`sonirissu9621`).
2. Upload all website files directly into that repository's root (`index.html`, `about.html`, `download.html`, `study-materials.html`, `privacy-policy.html`, `terms-and-conditions.html`, `refund-policy.html`, `contact.html`, `404.html`, `style.css`, `config.js`, `main.js`, `payment-integration.js`, `edusangam-logo.jpg`, `favicon.png`, `.nojekyll`):
   ```bash
   cd edusangam-website
   git init
   git add .
   git commit -m "Initial publish of EduSangam official website"
   git branch -M main
   git remote add origin https://github.com/sonirissu9621/edusangam-website.git
   git push -u origin main
   ```
3. On GitHub, open the `edusangam-website` repository → **Settings** → **Pages**.
4. Under **Build and deployment**:
   - **Recommended (Automatic Workflow):** Select **Source → GitHub Actions**. The included `.github/workflows/deploy-pages.yml` workflow will automatically deploy on every push to `main` (or manually via **Actions → Deploy EduSangam Website to GitHub Pages → Run workflow**).
   - **Alternative (Branch):** Select **Source → Deploy from a branch**, **Branch → `main`**, **Folder → `/ (root)`**, and click **Save**.
5. Within 1–3 minutes your live site will be available at:
   - `https://sonirissu9621.github.io/edusangam-website/`

---

## Local Preview

You can preview the website locally with any static HTTP server:

```bash
cd edusangam-website
python3 -m http.server 8080
```

Then open `http://localhost:8080` in your browser.

---

## Future PhonePe Payment Gateway Preparation

Online web payments are **not yet active** (pending PhonePe merchant approval). See `docs/PHONEPE_ARCHITECTURE.md` and `payment-integration.js` for the server-verified architecture blueprint compatible with the existing EduSangam Firebase project.
