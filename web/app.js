(function () {
  const cfg = window.PERSONAL_AI_CONFIG || {};
  const DEFAULT_REPO = "prashantgupta9258/Personal-AI";

  function resolveGitHubRepo() {
    const configured = (cfg.githubRepo || "").trim().replace(/^https?:\/\/github\.com\//i, "").replace(/\.git$/i, "").replace(/^\/+|\/+$/g, "");
    if (configured && !configured.includes("YOUR_GITHUB_USERNAME")) {
      return configured;
    }
    const host = window.location.hostname || "";
    if (host.endsWith(".github.io")) {
      const owner = host.replace(".github.io", "");
      const repoName = (window.location.pathname.split("/").filter(Boolean)[0] || "").trim();
      if (owner && repoName) {
        return owner + "/" + repoName;
      }
    }
    return DEFAULT_REPO;
  }

  const repo = resolveGitHubRepo();
  const apkFileName = cfg.apkFileName || "personal-ai.apk";
  const releasesPageUrl = "https://github.com/" + repo + "/releases";
  const apkUrl =
    (cfg.customApkDownloadUrl || "").trim() ||
    "https://github.com/" + repo + "/releases/latest/download/" + apkFileName;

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
      " · 64-bit ARM recommended · " +
      (cfg.minRam || "3–4 GB+ RAM") +
      " · " +
      (cfg.apkSizeLabel || "~124 MB APK");
  }

  // Bind every external GitHub Releases and APK link explicitly
  const drawerReleasesLink = document.getElementById("drawerReleasesLink");
  const sectionReleasesLink = document.getElementById("sectionReleasesLink");
  const sectionDownloadLink = document.getElementById("sectionDownloadLink");
  const modalReleasesLink = document.getElementById("modalReleasesLink");

  if (drawerReleasesLink) drawerReleasesLink.href = releasesPageUrl;
  if (sectionReleasesLink) sectionReleasesLink.href = releasesPageUrl;
  if (modalReleasesLink) modalReleasesLink.href = releasesPageUrl;
  if (sectionDownloadLink) {
    sectionDownloadLink.href = apkUrl;
    sectionDownloadLink.setAttribute("download", apkFileName);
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

  // Download modal & APK trigger
  const modal = document.getElementById("downloadModal");
  const modalBody = document.getElementById("downloadModalBody");
  const modalDirectLink = document.getElementById("modalDirectLink");
  const modalCloseBtn = document.getElementById("modalCloseBtn");

  function openDownloadModal() {
    setDrawerOpen(false);
    if (!modal || !modalBody || !modalDirectLink) return;

    modalBody.textContent =
      "Tap Download APK below to save " +
      apkFileName +
      " from GitHub Releases onto your Android phone. After downloading, open it and allow 'Install unknown apps' if prompted.";
    modalDirectLink.href = apkUrl;
    modalDirectLink.setAttribute("download", apkFileName);
    modalDirectLink.textContent = "Download APK (" + (cfg.version ? "v" + cfg.version : "Latest") + ")";
    modalDirectLink.hidden = false;
    modal.hidden = false;
  }

  function closeDownloadModal() {
    if (modal) modal.hidden = true;
  }

  document.querySelectorAll("[data-action='download-apk']").forEach(function (btn) {
    btn.addEventListener("click", openDownloadModal);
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
