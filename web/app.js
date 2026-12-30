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

  function resolvePortalBasePrefix() {
    var manifestLink = document.querySelector("link[rel='manifest']");
    var href = manifestLink ? manifestLink.getAttribute("href") || "" : "";
    if (href.indexOf("../") === 0) return "../";
    return "./";
  }

  const basePrefix = resolvePortalBasePrefix();
  const repo = resolveGitHubRepo();
  const apkFileName = cfg.apkFileName || "personal-ai.apk";
  const releasesPageUrl = "https://github.com/" + repo + "/releases";
  const releaseApkUrl =
    (cfg.releaseApkUrl || "").trim() ||
    "https://github.com/" + repo + "/releases/latest/download/" + apkFileName;
  let configuredApkUrl = (cfg.customApkDownloadUrl || "").trim() || "./downloads/" + apkFileName;
  if (configuredApkUrl.indexOf("./") === 0) {
    configuredApkUrl = basePrefix + configuredApkUrl.slice(2);
  }
  const apkUrl = toAbsoluteUrl(configuredApkUrl);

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
      " · 64-bit ARM required for Gemma 4 · " +
      (cfg.minRam || "6 GB+ RAM") +
      " · " +
      (cfg.apkSizeLabel || "~60 MB APK (+2.3 GB model)");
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

  const PROBE_CACHE_KEY = "personal_ai_apk_probe_" + (cfg.version || "1.5.4");
  const PROBE_TTL_MS = 10 * 60 * 1000;

  function applyDetectedApkLabels(sizeLabel) {
    if (!sizeLabel) return;
    detectedSizeLabel = sizeLabel;
    const sectionBtn = document.getElementById("sectionDownloadLink");
    if (sectionBtn && sectionBtn.textContent.indexOf("~60 MB") !== -1) {
      sectionBtn.textContent = "Download APK Now (" + detectedSizeLabel + ")";
    }
    if (drawerMeta) {
      drawerMeta.textContent =
        detectedSizeLabel +
        " APK (arm64-v8a + armeabi-v7a) · +2.3 GB Gemma 4 E2B Instruct · " +
        (cfg.minAndroid || "Android 7.0+");
    }
  }

  function readCachedApkProbe() {
    try {
      const raw = window.sessionStorage.getItem(PROBE_CACHE_KEY);
      if (!raw) return null;
      const parsed = JSON.parse(raw);
      if (parsed && parsed.url === apkUrl && Date.now() - parsed.ts < PROBE_TTL_MS) {
        return parsed;
      }
    } catch (_err) {
      // Ignore storage restriction errors (e.g. private browsing).
    }
    return null;
  }

  function writeCachedApkProbe(sizeLabel) {
    try {
      window.sessionStorage.setItem(
        PROBE_CACHE_KEY,
        JSON.stringify({ url: apkUrl, sizeLabel: sizeLabel || "", ts: Date.now() })
      );
    } catch (_err) {
      // Ignore storage quota or private mode errors.
    }
  }

  // Non-blocking HEAD check on HTTP(S) hosts so users immediately see if a deployment
  // is missing downloads/personal-ai.apk or mistakenly returning HTML instead of an APK.
  function verifyHostedApk() {
    if (!/^https?:$/i.test(window.location.protocol)) return Promise.resolve();
    const cached = readCachedApkProbe();
    if (cached) {
      apkState = "ok";
      apkFailureReason = "";
      applyDetectedApkLabels(cached.sizeLabel);
      return Promise.resolve();
    }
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
          apkFailureReason = "The hosted APK file looks incomplete (" + formatMb(contentLength) + " — expected ~60 MB).";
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
        const label = contentLength > 0 ? formatMb(contentLength) : "";
        applyDetectedApkLabels(label);
        writeCachedApkProbe(label);
      })
      .catch(function () {
        // Ignore network/CORS errors during passive probe so normal <a> downloads still work.
      });
  }

  // Drawer menu handling
  const drawer = document.getElementById("navDrawer");
  const drawerScroll = document.getElementById("drawerScroll");
  const backdrop = document.getElementById("drawerBackdrop");
  const openBtn = document.getElementById("menuOpenBtn");
  const closeBtn = document.getElementById("menuCloseBtn");

  let lastTriggerEl = null;

  function focusSilently(el) {
    if (!el || typeof el.focus !== "function") return;
    try {
      el.focus({ preventScroll: true });
    } catch (_err) {
      el.focus();
    }
  }

  function modalOpen() {
    return Boolean(modal && !modal.hidden);
  }

  function syncScrollLock() {
    const locked = Boolean((drawer && drawer.classList.contains("open")) || modalOpen());
    document.documentElement.classList.toggle("scroll-locked", locked);
    if (document.body) {
      document.body.classList.toggle("scroll-locked", locked);
    }
  }

  function setDrawerOpen(open) {
    if (!drawer || !backdrop || !openBtn) return;
    if (open) {
      lastTriggerEl = document.activeElement instanceof HTMLElement ? document.activeElement : openBtn;
    }
    drawer.classList.toggle("open", open);
    drawer.setAttribute("aria-hidden", String(!open));
    drawer.inert = !open;
    openBtn.setAttribute("aria-expanded", String(open));
    backdrop.hidden = !open;
    syncScrollLock();
    if (open && closeBtn) {
      focusSilently(closeBtn);
    } else if (!open && lastTriggerEl && !modalOpen()) {
      focusSilently(lastTriggerEl);
      lastTriggerEl = null;
    }
  }

  if (openBtn) openBtn.addEventListener("click", function () { setDrawerOpen(true); });
  if (closeBtn) closeBtn.addEventListener("click", function () { setDrawerOpen(false); });
  if (backdrop) {
    backdrop.addEventListener("click", function () { setDrawerOpen(false); });
    backdrop.addEventListener("wheel", function (e) { e.preventDefault(); }, { passive: false });
  }

  if (drawer) {
    drawer.addEventListener(
      "wheel",
      function (e) {
        if (!drawer.classList.contains("open")) return;
        const scrollTarget = drawerScroll || drawer;
        const maxScroll = scrollTarget.scrollHeight - scrollTarget.clientHeight;
        if (maxScroll <= 0) {
          e.preventDefault();
          return;
        }
        const dy =
          e.deltaMode === 1
            ? e.deltaY * 32
            : e.deltaMode === 2
              ? e.deltaY * scrollTarget.clientHeight
              : e.deltaY;
        if (dy === 0) return;
        e.preventDefault();
        scrollTarget.scrollTop = Math.max(0, Math.min(maxScroll, scrollTarget.scrollTop + dy));
      },
      { passive: false }
    );
  }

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
    if (drawer && drawer.classList.contains("open")) {
      drawer.classList.remove("open");
      drawer.setAttribute("aria-hidden", "true");
      drawer.inert = true;
      if (openBtn) openBtn.setAttribute("aria-expanded", "false");
      if (backdrop) backdrop.hidden = true;
    }
    if (!modal || !modalDirectLink) {
      syncScrollLock();
      return;
    }
    lastTriggerEl = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    const sizeText = detectedSizeLabel || "~60 MB";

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
    modal.inert = false;
    syncScrollLock();
    if (modalCloseBtn) focusSilently(modalCloseBtn);
  }

  function closeDownloadModal() {
    if (!modal) return;
    modal.hidden = true;
    modal.inert = true;
    syncScrollLock();
    if (lastTriggerEl) {
      focusSilently(lastTriggerEl);
      lastTriggerEl = null;
    }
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

  function scheduleApkProbe() {
    if ("requestIdleCallback" in window) {
      window.requestIdleCallback(verifyHostedApk, { timeout: 2000 });
    } else {
      setTimeout(verifyHostedApk, 400);
    }
  }

  if (document.readyState === "complete") {
    scheduleApkProbe();
  } else {
    window.addEventListener("load", scheduleApkProbe, { once: true });
  }
})();
