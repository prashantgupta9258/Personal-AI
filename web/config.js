/**
 * Single configuration file for Vercel & GitHub Pages deployment.
 */
window.PERSONAL_AI_CONFIG = {
  appName: "Personal AI",
  version: "1.4.1",
  apkFileName: "personal-ai.apk",
  apkSizeLabel: "~72 MB APK (arm64-v8a) · +2.3 GB Gemma 4 E2B Instruct",
  expectedMinBytes: 60 * 1024 * 1024,
  apkSha256: "cd942c3a06b97ae2c9d9d921fd0f488360d3cfbcc605495e9089b5d387ce4d3f",
  defaultModel: "Gemma 4 E2B Instruct (~2.3 GB, Vision + Text, mobile mix 2/4/8-bit)",
  optionalModel: "Gemma 4 E4B Instruct (~3.25 GB, Vision + Text, optional upgrade)",
  supportedDevices: "Android Phones & Tablets",
  minAndroid: "Android 7.0+ (API 24)",
  minRam: "6 GB+ RAM (8 GB+ recommended for E2B · 12 GB+ for E4B)",
  freeStorage: "~3.0 GB free space (E2B) · ~4.0 GB (E4B)",
  githubRepo: "prashantgupta9258/Personal-AI",
  // Direct APK hosted inside web/downloads/personal-ai.apk (assembled from apk-parts/)
  // so downloads work immediately on Vercel & GitHub Pages even if the GitHub repo is private.
  customApkDownloadUrl: "./downloads/personal-ai.apk?v=1.4.1-r2",
  releaseApkUrl: "https://github.com/prashantgupta9258/Personal-AI/releases/latest/download/personal-ai.apk",
};
