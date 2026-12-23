(function () {
  const cfg = window.PERSONAL_AI_CONFIG || {};

  function resolveGitHubRepo() {
    const configured = (cfg.githubRepo || "").trim().replace(/^\/+|\/+$/g, "");
    if (configured && !configured.includes("YOUR_GITHUB_USERNAME")) {
      return configured;
    }
    // Auto-detect when hosted on GitHub Pages (<user>.github.io/<repo>)
    const host = window.location.hostname || "";
    if (host.endsWith(".github.io")) {
      const owner = host.replace(".github.io", "");
      const repo = (window.location.pathname.split("/").filter(Boolean)[0] || "").trim();
      if (owner && repo) {
        return owner + "/" + repo;
      }
    }
    return "";
  }

  const repo = resolveGitHubRepo();
  const releasesPageUrl = repo ? "https://github.com/" + repo + "/releases/latest" : "";
  const apkUrl =
    (cfg.customApkDownloadUrl || "").trim() ||
    (repo ? "https://github.com/" + repo + "/releases/latest/download/" + (cfg.apkFileName || "personal-ai.apk") : "");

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

  const drawerReleasesLink = document.getElementById("drawerReleasesLink");
  const sectionReleasesLink = document.getElementById("sectionReleasesLink");
  if (releasesPageUrl) {
    if (drawerReleasesLink) drawerReleasesLink.href = releasesPageUrl;
    if (sectionReleasesLink) sectionReleasesLink.href = releasesPageUrl;
  } else {
    if (drawerReleasesLink) drawerReleasesLink.href = "#install";
    if (sectionReleasesLink) sectionReleasesLink.href = "#install";
  }

  // Theme handling
  const root = document.documentElement;
  const savedTheme = localStorage.getItem("personal_ai_theme");
  if (savedTheme === "dark" || savedTheme === "light") {
    root.setAttribute("data-theme", savedTheme);
  }
  const themeBtn = document.getElementById("themeToggleBtn");
  if (themeBtn) {
    themeBtn.addEventListener("click", function () {
      const next = root.getAttribute("data-theme") === "dark" ? "light" : "dark";
      root.setAttribute("data-theme", next);
      localStorage.setItem("personal_ai_theme", next);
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

  // Download modal & APK trigger
  const modal = document.getElementById("downloadModal");
  const modalBody = document.getElementById("downloadModalBody");
  const modalDirectLink = document.getElementById("modalDirectLink");
  const modalCloseBtn = document.getElementById("modalCloseBtn");

  function openDownloadModal() {
    setDrawerOpen(false);
    if (!modal || !modalBody || !modalDirectLink) return;

    if (apkUrl) {
      modalBody.textContent =
        "Tap Download APK below to save " +
        (cfg.apkFileName || "personal-ai.apk") +
        " on your Android phone. After downloading, open the file and allow 'Install unknown apps' if prompted.";
      modalDirectLink.href = apkUrl;
      modalDirectLink.setAttribute("download", cfg.apkFileName || "personal-ai.apk");
      modalDirectLink.textContent = "Download APK (" + (cfg.version ? "v" + cfg.version : "Latest") + ")";
      modalDirectLink.hidden = false;
    } else {
      modalBody.textContent =
        "To activate direct mobile downloads, set your GitHub repository in web/config.js (githubRepo: \"username/repo\") and publish a Release tag (e.g. v1.0) so GitHub Actions attaches personal-ai.apk.";
      modalDirectLink.hidden = true;
    }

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
