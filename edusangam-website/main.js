/**
 * EduSangam Official Website — Interactive UI & Safe Config Hydration
 * Uses textContent/safe DOM APIs only (never injects unsanitized HTML).
 */

(function () {
  "use strict";

  const config = window.EDUSANGAM_CONFIG || {};

  function isEmailConfigured(email) {
    if (!email || typeof email !== "string") return false;
    const trimmed = email.trim();
    if (
      trimmed.includes("REPLACE_WITH") ||
      trimmed.includes("[") ||
      trimmed.includes("]")
    ) {
      return false;
    }
    return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmed);
  }

  function hydrateContactConfig() {
    const email = config.contactEmail || "[REPLACE_WITH_OFFICIAL_CONTACT_EMAIL]";
    const configured = isEmailConfigured(email);

    document.querySelectorAll("[data-contact-email]").forEach(function (el) {
      el.textContent = email;
      if (el.tagName === "A") {
        if (configured) {
          el.setAttribute("href", "mailto:" + email);
          el.classList.remove("config-placeholder-badge");
        } else {
          el.setAttribute("href", "#contact-config-notice");
          el.classList.add("config-placeholder-badge");
        }
      } else if (!configured) {
        el.classList.add("config-placeholder-badge");
      }
    });

    document.querySelectorAll("[data-support-hours]").forEach(function (el) {
      const hours = config.supportHours || "[CONFIGURE_SUPPORT_HOURS_BEFORE_PUBLISHING]";
      el.textContent = hours;
      if (hours.includes("[") || hours.includes("CONFIGURE_")) {
        el.classList.add("config-placeholder-badge");
      }
    });

    document.querySelectorAll("[data-policy-updated]").forEach(function (el) {
      el.textContent = config.policyLastUpdated || "Update before publishing";
    });

    const fallbackApkUrl = isTrustedGitHubHttpsUrl(config.androidApkUrl)
      ? config.androidApkUrl
      : "https://github.com/sonirissu9621/Edusangam-/releases/latest";

    applyApkMetadata({
      apkUrl: fallbackApkUrl,
      versionLabel: config.androidReleaseVersion || "Latest",
      fileName: config.androidApkFileName || "latest EduSangam APK",
      sizeLabel: "",
    });

    document.querySelectorAll("[data-year]").forEach(function (el) {
      el.textContent = String(new Date().getFullYear());
    });
  }

  function isTrustedGitHubHttpsUrl(rawUrl) {
    if (!rawUrl || typeof rawUrl !== "string") return false;
    try {
      const parsed = new URL(rawUrl.trim());
      if (parsed.protocol !== "https:") return false;
      const host = parsed.hostname.toLowerCase();
      return (
        host === "github.com" ||
        host === "objects.githubusercontent.com" ||
        host === "release-assets.githubusercontent.com" ||
        host === "api.github.com"
      );
    } catch (_) {
      return false;
    }
  }

  function formatApkBytes(bytes) {
    const num = Number(bytes);
    if (!Number.isFinite(num) || num <= 0) return "";
    const mb = num / (1024 * 1024);
    if (mb >= 1) return mb.toFixed(1) + " MB";
    return Math.max(1, Math.round(num / 1024)) + " KB";
  }

  function pickPreferredApkAsset(assets) {
    if (!Array.isArray(assets)) return null;
    const apks = assets.filter(function (asset) {
      return (
        asset &&
        typeof asset.name === "string" &&
        /\.apk$/i.test(asset.name) &&
        isTrustedGitHubHttpsUrl(asset.browser_download_url)
      );
    });
    if (!apks.length) return null;
    const signedRelease = apks.find(function (a) {
      return /release/i.test(a.name) && !/unsigned/i.test(a.name);
    });
    if (signedRelease) return signedRelease;
    const anySigned = apks.find(function (a) {
      return !/unsigned/i.test(a.name);
    });
    return anySigned || apks[0];
  }

  function applyApkMetadata(meta) {
    if (!meta || !isTrustedGitHubHttpsUrl(meta.apkUrl)) return;
    document.querySelectorAll("[data-apk-link]").forEach(function (el) {
      el.setAttribute("href", meta.apkUrl);
      if (/\.apk(\?|$)/i.test(meta.apkUrl)) {
        el.setAttribute("download", meta.fileName || "EduSangam.apk");
      } else {
        el.removeAttribute("download");
      }
    });
    if (meta.versionLabel) {
      document.querySelectorAll("[data-apk-version]").forEach(function (el) {
        el.textContent = meta.versionLabel;
      });
    }
    if (meta.fileName) {
      document.querySelectorAll("[data-apk-filename]").forEach(function (el) {
        el.textContent = meta.fileName;
      });
    }
    if (meta.sizeLabel) {
      document.querySelectorAll("[data-apk-size]").forEach(function (el) {
        el.textContent = " • " + meta.sizeLabel;
      });
    }
  }

  function hydrateLatestAndroidRelease() {
    const apiUrl =
      config.githubLatestReleaseApiUrl ||
      "https://api.github.com/repos/sonirissu9621/Edusangam-/releases/latest";
    if (!isTrustedGitHubHttpsUrl(apiUrl) || typeof window.fetch !== "function") {
      return;
    }

    const cacheKey = "edusangam_latest_apk_release_v1";
    const cacheTtlMs = 10 * 60 * 1000;
    try {
      const cachedRaw = window.sessionStorage.getItem(cacheKey);
      if (cachedRaw) {
        const cached = JSON.parse(cachedRaw);
        if (
          cached &&
          typeof cached.ts === "number" &&
          Date.now() - cached.ts < cacheTtlMs &&
          isTrustedGitHubHttpsUrl(cached.apkUrl)
        ) {
          applyApkMetadata(cached);
          return;
        }
      }
    } catch (_) {}

    window
      .fetch(apiUrl, {
        method: "GET",
        headers: { Accept: "application/vnd.github+json" },
      })
      .then(function (resp) {
        if (!resp.ok) return null;
        return resp.json();
      })
      .then(function (release) {
        if (!release || release.draft === true) return;
        const asset = pickPreferredApkAsset(release.assets);
        const rawTag = String(release.tag_name || release.name || "Latest").trim();
        const versionLabel = rawTag ? rawTag.slice(0, 32) : "Latest";
        const apkUrl = asset
          ? asset.browser_download_url
          : isTrustedGitHubHttpsUrl(release.html_url)
            ? release.html_url
            : "https://github.com/sonirissu9621/Edusangam-/releases/latest";
        const meta = {
          apkUrl: apkUrl,
          versionLabel: versionLabel,
          fileName: asset ? String(asset.name).slice(0, 80) : "latest EduSangam APK",
          sizeLabel: asset ? formatApkBytes(asset.size) : "",
          ts: Date.now(),
        };
        applyApkMetadata(meta);
        try {
          window.sessionStorage.setItem(cacheKey, JSON.stringify(meta));
        } catch (_) {}
      })
      .catch(function () {
        // Silently keep /releases/latest fallback if offline or rate-limited
      });
  }

  function setupMobileMenu() {
    const toggleBtn = document.getElementById("mobile-menu-toggle");
    const mobileNav = document.getElementById("mobile-nav");
    if (!toggleBtn || !mobileNav) return;

    function setOpen(open) {
      mobileNav.classList.toggle("open", open);
      toggleBtn.setAttribute("aria-expanded", String(open));
      document.body.style.overflow = open ? "hidden" : "";
    }

    toggleBtn.addEventListener("click", function () {
      setOpen(!mobileNav.classList.contains("open"));
    });

    mobileNav.querySelectorAll("a").forEach(function (link) {
      link.addEventListener("click", function () {
        setOpen(false);
      });
    });

    document.addEventListener("keydown", function (event) {
      if (event.key === "Escape" && mobileNav.classList.contains("open")) {
        setOpen(false);
      }
    });
  }

  function setupFaqAccordion() {
    const items = document.querySelectorAll(".faq-item");
    items.forEach(function (item) {
      const btn = item.querySelector(".faq-question");
      if (!btn) return;
      btn.addEventListener("click", function () {
        const willOpen = !item.classList.contains("open");
        items.forEach(function (other) {
          other.classList.remove("open");
          const otherBtn = other.querySelector(".faq-question");
          if (otherBtn) otherBtn.setAttribute("aria-expanded", "false");
        });
        if (willOpen) {
          item.classList.add("open");
          btn.setAttribute("aria-expanded", "true");
        }
      });
    });
  }

  function setupScrollReveal() {
    const elements = document.querySelectorAll(".reveal");
    if (!elements.length) return;

    if (!("IntersectionObserver" in window)) {
      elements.forEach(function (el) {
        el.classList.add("visible");
      });
      return;
    }

    const observer = new IntersectionObserver(
      function (entries) {
        entries.forEach(function (entry) {
          if (entry.isIntersecting) {
            entry.target.classList.add("visible");
            observer.unobserve(entry.target);
          }
        });
      },
      { threshold: 0.1 }
    );

    elements.forEach(function (el) {
      observer.observe(el);
    });
  }

  function setupContactForm() {
    const form = document.getElementById("edusangam-contact-form");
    const statusBox = document.getElementById("contact-form-status");
    if (!form || !statusBox) return;

    function showStatus(type, message) {
      statusBox.className = "form-status show " + type;
      statusBox.textContent = message;
    }

    form.addEventListener("submit", function (event) {
      event.preventDefault();

      const name = String((form.elements.namedItem("name") || {}).value || "").trim();
      const email = String((form.elements.namedItem("email") || {}).value || "").trim();
      const subject = String((form.elements.namedItem("subject") || {}).value || "").trim();
      const message = String((form.elements.namedItem("message") || {}).value || "").trim();

      if (name.length < 2) {
        showStatus("error", "Please enter your full name (at least 2 characters).");
        return;
      }
      if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
        showStatus("error", "Please enter a valid email address so we can reply to you.");
        return;
      }
      if (subject.length < 2) {
        showStatus("error", "Please select or enter a subject for your inquiry.");
        return;
      }
      if (message.length < 10) {
        showStatus("error", "Please provide clear details in your message (at least 10 characters).");
        return;
      }

      const targetEmail = config.contactEmail || "";
      if (!isEmailConfigured(targetEmail)) {
        showStatus(
          "warning",
          "The official EduSangam support email address has not been configured in config.js yet. No email was sent. Site administrator: replace [REPLACE_WITH_OFFICIAL_CONTACT_EMAIL] in config.js before publishing."
        );
        return;
      }

      const mailSubject = "[EduSangam Support] " + subject;
      const mailBody =
        "Name: " +
        name +
        "\nReply-To Email: " +
        email +
        "\nTopic: " +
        subject +
        "\n\nMessage:\n" +
        message;

      const mailtoUrl =
        "mailto:" +
        encodeURIComponent(targetEmail.trim()) +
        "?subject=" +
        encodeURIComponent(mailSubject) +
        "&body=" +
        encodeURIComponent(mailBody);

      showStatus(
        "info",
        "Opening your default email app addressed to " +
          targetEmail.trim() +
          ". Please review and tap Send in your email client to submit your message."
      );
      window.location.href = mailtoUrl;
    });
  }

  document.addEventListener("DOMContentLoaded", function () {
    hydrateContactConfig();
    hydrateLatestAndroidRelease();
    setupMobileMenu();
    setupFaqAccordion();
    setupScrollReveal();
    setupContactForm();
  });
})();
