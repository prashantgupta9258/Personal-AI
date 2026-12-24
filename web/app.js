(function () {
  const cfg = window.PERSONAL_AI_CONFIG || {};
  const DEFAULT_REPO = "prashantgupta9258/Personal-AI";

  function resolveGitHubRepo() {
    const configured = (cfg.githubRepo || "")
      .trim()
      .replace(/^https?:\/\/github\.com\//i, "")
      .replace(/\.git$/i, "")
      .replace(/^\/+|\/+$/g, "");
    if (configured && !configured.includes("YOUR_GITHUB_USERNAME")) {
      return configured;
    }
    return DEFAULT_REPO;
  }

  function toAbsoluteUrl(rawUrl) {
    try {
      return new URL(rawUrl, window.location.href).href;
    } catch (_err) {
      return rawUrl;
    }
  }

  function formatMb(bytes) {
    const mb = bytes / (1024 * 1024);
    return mb >= 10 ? Math.round(mb) + " MB" : mb.toFixed(1) + " MB";
  }

  const repo = resolveGitHubRepo();
  const apkFileName = cfg.apkFileName || "personal-ai.apk";
  const releasesPageUrl = "https://github.com/" + repo + "/releases";
  const releaseApkUrl =
    (cfg.releaseApkUrl || "").trim() ||
    "https://github.com/" + repo + "/releases/latest/download/" + apkFileName;
  const rawApkUrl = (cfg.customApkDownloadUrl || "").trim() || "./downloads/" + apkFileName;
  const apkUrl = toAbsoluteUrl(rawApkUrl);

  // State of hosted APK verification: "unknown" | "ok" | "missing"
  let apkState = "unknown";
  let apkFailureReason = "";
  let detectedSizeLabel = "";

  // Populate dynamic labels
  const drawerVersion = document.getElementById("drawerVersionLabel");
  if (drawerVersion && cfg.version) {
    drawerVersion.textContent = "v" + cfg.version + " · Seetal · Phone & Tablet";
  }

  const drawerMeta = document.getElementById("drawerApkMeta");
  if (drawerMeta && cfg.apkSizeLabel) {
    drawerMeta.textContent = cfg.apkSizeLabel + " · " + (cfg.minAndroid || "Android 7.0+");
  }

  const heroMeta = document.getElementById("heroApkMeta");
  if (heroMeta) {
    heroMeta.textContent =
      (cfg.minAndroid || "Android 7.0+ (API 24)") +
      " · 64-bit ARM · " +
      (cfg.minRam || "5 GB min · 6 GB+ recommended RAM") +
      " · " +
      (cfg.apkSizeLabel || "~68 MB APK (+2.3 GB model)");
  }

  const footerText = document.querySelector(".footer p");
  if (footerText && cfg.version) {
    footerText.textContent =
      "Personal AI (Seetal v" +
      cfg.version +
      ") · Gemma 4 E2B / E4B Instruct · Updated for Mobile, Tablet, GitHub & Vercel";
  }

  const statusNote = document.getElementById("downloadStatusNote");

  function updateStatusNote(message, kind) {
    if (!statusNote) return;
    statusNote.textContent = message;
    statusNote.classList.remove("is-ok", "is-error");
    if (kind) statusNote.classList.add(kind);
    statusNote.hidden = !message;
  }

  // Bind every external GitHub Releases and direct APK link explicitly
  ["drawerReleasesLink", "sectionReleasesLink", "modalReleasesLink"].forEach(function (id) {
    const el = document.getElementById(id);
    if (el) el.href = releasesPageUrl;
  });

  document.querySelectorAll("[data-action='download-apk']").forEach(function (el) {
    if (el.tagName === "A") {
      el.setAttribute("href", apkUrl);
      el.setAttribute("download", apkFileName);
    }
  });

  // Non-blocking HEAD check on HTTP(S) hosts so users immediately see if a deployment
  // is missing downloads/personal-ai.apk or mistakenly returning HTML instead of an APK.
  function verifyHostedApk() {
    if (!/^https?:$/i.test(window.location.protocol)) return Promise.resolve();
    return fetch(apkUrl, { method: "HEAD", cache: "no-store" })
      .then(function (res) {
        if (!res.ok) {
          apkState = "missing";
          apkFailureReason = "Server returned HTTP " + res.status + " for " + apkFileName + ".";
          updateStatusNote(
            "APK file is not available on this deployment yet (" +
              "HTTP " +
              res.status +
              "). Push apk-parts/ to GitHub and redeploy Vercel (or open GitHub Releases).",
            "is-error"
          );
          return;
        }
        const contentType = (res.headers.get("content-type") || "").toLowerCase();
        if (contentType.includes("text/html")) {
          apkState = "missing";
          apkFailureReason = "The server returned a webpage instead of the APK file.";
          updateStatusNote(
            "Download misconfigured: server returned HTML instead of " +
              apkFileName +
              ". Ensure web/downloads/" +
              apkFileName +
              " is deployed.",
            "is-error"
          );
          return;
        }
        const contentLength = parseInt(res.headers.get("content-length") || "0", 10);
        const minExpectedBytes = cfg.expectedMinBytes || 50 * 1024 * 1024;
        if (contentLength > 0 && contentLength < minExpectedBytes) {
          apkState = "missing";
          apkFailureReason = "The hosted APK file looks incomplete (" + formatMb(contentLength) + " — expected ~68 MB).";
          updateStatusNote(
            "Hosted APK looks incomplete (" +
              formatMb(contentLength) +
              "). Re-upload web/downloads/" +
              apkFileName +
              " and redeploy.",
            "is-error"
          );
          return;
        }
        apkState = "ok";
        apkFailureReason = "";
        if (contentLength > 0) {
          detectedSizeLabel = formatMb(contentLength);
          const sectionBtn = document.getElementById("sectionDownloadLink");
          if (sectionBtn) {
            sectionBtn.textContent = "Download APK Now (" + detectedSizeLabel + ")";
          }
          if (drawerMeta) {
            drawerMeta.textContent =
              detectedSizeLabel +
              " APK (Phone & Tablet arm64-v8a) · +2.3 GB Gemma 4 E2B Instruct · " +
              (cfg.minAndroid || "Android 7.0+");
          }
        }
      })
      .catch(function () {
        // Ignore network/CORS errors during passive probe so normal <a> downloads still work.
      });
  }

  // Drawer menu handling
  const drawer = document.getElementById("navDrawer");
  const backdrop = document.getElementById("drawerBackdrop");
  const openBtn = document.getElementById("menuOpenBtn");
  const closeBtn = document.getElementById("menuCloseBtn");

  function setDrawerOpen(open) {
    if (!drawer || !backdrop || !openBtn) return;
    drawer.classList.toggle("open", open);
    drawer.setAttribute("aria-hidden", String(!open));
    openBtn.setAttribute("aria-expanded", String(open));
    backdrop.hidden = !open;
  }

  if (openBtn) openBtn.addEventListener("click", function () { setDrawerOpen(true); });
  if (closeBtn) closeBtn.addEventListener("click", function () { setDrawerOpen(false); });
  if (backdrop) backdrop.addEventListener("click", function () { setDrawerOpen(false); });

  document.querySelectorAll("[data-close-drawer]").forEach(function (el) {
    el.addEventListener("click", function () { setDrawerOpen(false); });
  });

  // Modal handling
  const modal = document.getElementById("downloadModal");
  const modalTitle = document.getElementById("downloadModalTitle");
  const modalBody = document.getElementById("downloadModalBody");
  const modalDirectLink = document.getElementById("modalDirectLink");
  const modalReleasesLink = document.getElementById("modalReleasesLink");
  const modalCloseBtn = document.getElementById("modalCloseBtn");

  function showDownloadModal(mode) {
    setDrawerOpen(false);
    if (!modal || !modalDirectLink) return;
    const sizeText = detectedSizeLabel || "~68 MB";

    if (mode === "missing") {
      if (modalTitle) modalTitle.textContent = "APK not found on this host";
      if (modalBody) {
        modalBody.textContent =
          (apkFailureReason ? apkFailureReason + " " : "") +
          "Push apk-parts/ to GitHub and redeploy Vercel (do not override Build Command in Vercel Settings), or try GitHub Releases below.";
      }
      modalDirectLink.setAttribute("href", releaseApkUrl);
      modalDirectLink.removeAttribute("download");
      modalDirectLink.setAttribute("target", "_blank");
      modalDirectLink.setAttribute("rel", "noopener noreferrer");
      modalDirectLink.textContent = "Try GitHub Release APK";
      if (modalReleasesLink) modalReleasesLink.href = releasesPageUrl;
    } else {
      if (modalTitle) modalTitle.textContent = "Downloading Personal AI (.apk)";
      if (modalBody) {
        modalBody.textContent =
          "Your download (" +
          sizeText +
          ' Android Phone & Tablet 64-bit APK) has started. After it finishes, tap personal-ai.apk and allow "Install unknown apps" if asked.';
      }
      modalDirectLink.setAttribute("href", apkUrl);
      modalDirectLink.setAttribute("download", apkFileName);
      modalDirectLink.removeAttribute("target");
      modalDirectLink.removeAttribute("rel");
      modalDirectLink.textContent = "Download Again";
      if (modalReleasesLink) modalReleasesLink.href = releasesPageUrl;
    }
    modal.hidden = false;
  }

  function closeDownloadModal() {
    if (modal) modal.hidden = true;
  }

  document.querySelectorAll("[data-action='download-apk']").forEach(function (el) {
    el.addEventListener("click", function (e) {
      if (apkState === "missing") {
        e.preventDefault();
        showDownloadModal("missing");
        return;
      }
      // Do NOT preventDefault — let the browser perform a native resumable download.
      setTimeout(function () {
        showDownloadModal(apkState === "missing" ? "missing" : "started");
      }, 150);
    });
  });

  if (modalCloseBtn) modalCloseBtn.addEventListener("click", closeDownloadModal);
  if (modal) {
    modal.addEventListener("click", function (e) {
      if (e.target === modal) closeDownloadModal();
    });
  }

  document.addEventListener("keydown", function (e) {
    if (e.key === "Escape") {
      setDrawerOpen(false);
      closeDownloadModal();
    }
  });

  verifyHostedApk();
})();
