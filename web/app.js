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
      " · ARM64 + ARMv7 · " +
      (cfg.minRam || "5 GB min · 6 GB+ recommended RAM") +
      " · " +
      (cfg.apkSizeLabel || "~36.6 MB APK (+2.3 GB model)");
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
  ["drawerReleasesLink", "modalReleasesLink"].forEach(function (id) {
    const el = document.getElementById(id);
    if (el) el.href = releasesPageUrl;
  });
  const sectionReleasesLink = document.getElementById("sectionReleasesLink");
  if (sectionReleasesLink) {
    sectionReleasesLink.href = releaseApkUrl;
  }

  document.querySelectorAll("[data-action='download-apk']").forEach(function (el) {
    if (el.tagName === "A") {
      el.setAttribute("href", apkUrl);
      el.setAttribute("download", apkFileName);
    }
  });

  function fallbackToGitHubRelease(reason) {
    apkState = "missing";
    apkFailureReason = reason;
    document.querySelectorAll("[data-action='download-apk']").forEach(function (el) {
      if (el.tagName === "A") {
        el.setAttribute("href", releaseApkUrl);
        el.setAttribute("target", "_blank");
        el.setAttribute("rel", "noopener noreferrer");
        el.removeAttribute("download");
      }
    });
    updateStatusNote(
      "Direct host APK check failed (" + reason + ") — switched Download button to verified GitHub Release APK.",
      "is-error"
    );
  }

  // Non-blocking HEAD + byte-range PK header check on HTTP(S) hosts so users never
  // download an HTML error page or truncated file disguised as personal-ai.apk.
  function verifyHostedApk() {
    if (!/^https?:$/i.test(window.location.protocol)) return Promise.resolve();
    return fetch(apkUrl, { method: "HEAD", cache: "no-store" })
      .then(function (res) {
        if (!res.ok) {
          fallbackToGitHubRelease("Server returned HTTP " + res.status);
          return null;
        }
        const contentType = (res.headers.get("content-type") || "").toLowerCase();
        if (contentType.includes("text/html")) {
          fallbackToGitHubRelease("Server returned HTML instead of APK");
          return null;
        }
        const contentLength = parseInt(res.headers.get("content-length") || "0", 10);
        const minExpectedBytes = cfg.expectedMinBytes || 25 * 1024 * 1024;
        const exactExpectedBytes = cfg.expectedExactBytes || 0;
        if (contentLength > 0 && (contentLength < minExpectedBytes || (exactExpectedBytes > 0 && contentLength !== exactExpectedBytes))) {
          fallbackToGitHubRelease(
            contentLength < minExpectedBytes
              ? "Incomplete APK (" + formatMb(contentLength) + ")"
              : "Stale host APK (" + formatMb(contentLength) + " != expected " + formatMb(exactExpectedBytes) + ")"
          );
          return null;
        }
        if (contentLength > 0) {
          detectedSizeLabel = formatMb(contentLength);
          const sectionBtn = document.getElementById("sectionDownloadLink");
          if (sectionBtn) {
            sectionBtn.textContent = "Download APK Now (" + detectedSizeLabel + ")";
          }
          if (drawerMeta) {
            drawerMeta.textContent =
              detectedSizeLabel +
              " APK (arm64-v8a + armeabi-v7a) · +2.3 GB Gemma 4 E2B Instruct · " +
              (cfg.minAndroid || "Android 7.0+");
          }
        }
        return fetch(apkUrl, {
          method: "GET",
          headers: { Range: "bytes=0-3" },
          cache: "no-store",
        });
      })
      .then(function (rangeRes) {
        if (!rangeRes) return;
        if (!rangeRes.ok && rangeRes.status !== 206) {
          fallbackToGitHubRelease("Header probe returned HTTP " + rangeRes.status);
          return;
        }
        return rangeRes.arrayBuffer().then(function (buf) {
          const bytes = new Uint8Array(buf);
          if (bytes.length < 4 || bytes[0] !== 0x50 || bytes[1] !== 0x4b) {
            fallbackToGitHubRelease("Hosted file is not a valid APK/ZIP header");
            return;
          }
          apkState = "ok";
          apkFailureReason = "";
        });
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
    const sizeText = detectedSizeLabel || "~36.6 MB";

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
          ' Android Phone & Tablet APK) has started. After it finishes, tap personal-ai.apk and allow "Install unknown apps" if asked.';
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
