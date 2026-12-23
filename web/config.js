/**
 * Single configuration file for Vercel & GitHub Pages deployment.
 */
window.PERSONAL_AI_CONFIG = {
  appName: "Personal AI",
  version: "1.1",
  apkFileName: "personal-ai.apk",
  apkSizeLabel: "~69 MB APK (Android 64-bit) · +331 MB starter model",
  minAndroid: "Android 7.0+ (API 24)",
  minRam: "3–4 GB RAM (6 GB+ recommended for Qwen2.5 1.5B)",
  freeStorage: "~550 MB free space (starter model)",
  githubRepo: "prashantgupta9258/Personal-AI",
  // Direct APK hosted inside web/downloads/personal-ai.apk (assembled from apk-parts/)
  // so downloads work immediately on Vercel & GitHub Pages even if the GitHub repo is private.
  customApkDownloadUrl: "./downloads/personal-ai.apk",
  releaseApkUrl: "https://github.com/prashantgupta9258/Personal-AI/releases/latest/download/personal-ai.apk",
};
