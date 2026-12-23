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

  const repo = resolveGitHubRepo();
  const apkFileName = cfg.apkFileName || "personal-ai.apk";
  const releasesPageUrl = "https://github.com/" + repo + "/releases";
  const apkUrl = (cfg.customApkDownloadUrl || "").trim() || "./downloads/" + apkFileName;

  // Populate dynamic labels
  const drawerVersion = document.getElementById("drawerVersionLabel");
  if (drawerVersion && cfg.version) {
    drawerVersion.textContent = "v" + cfg.version + " · Android";
  }

  const drawerMeta = document.getElementById("drawerApkMeta");
  if (drawerMeta && cfg.apkSizeLabel) {
    drawerMeta.textContent = cfg.apkSizeLabel + " · " + (cfg.minAndroid || "Android 7.0+");
  }

  const heroMeta = document.getElementById("heroApkMeta");
  if (heroMeta) {
    heroMeta.textContent =
      (cfg.minAndroid || "Android 7.0+") +
      " · 64-bit ARM · " +
      (cfg.minRam || "3–4 GB+ RAM") +
      " · " +
      (cfg.apkSizeLabel || "~70 MB APK");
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

  // Show non-blocking install guidance modal while the native <a> download runs
  const modal = document.getElementById("downloadModal");
  const modalDirectLink = document.getElementById("modalDirectLink");
  const modalCloseBtn = document.getElementById("modalCloseBtn");

  function showInstallGuide() {
    setDrawerOpen(false);
    if (!modal || !modalDirectLink) return;
    modalDirectLink.setAttribute("href", apkUrl);
    modalDirectLink.setAttribute("download", apkFileName);
    modal.hidden = false;
  }

  function closeDownloadModal() {
    if (modal) modal.hidden = true;
  }

  document.querySelectorAll("[data-action='download-apk']").forEach(function (el) {
    el.addEventListener("click", function () {
      // Do NOT preventDefault — let the browser start downloading personal-ai.apk immediately
      setTimeout(showInstallGuide, 120);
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
})();
