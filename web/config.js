/**
 * Single configuration file for Vercel & GitHub Pages deployment.
 */
window.PERSONAL_AI_CONFIG = {
  appName: "Personal AI",
  version: "1.5.1",
  apkFileName: "personal-ai.apk",
  apkSizeLabel: "~60 MB APK (arm64-v8a + armeabi-v7a) · +2.3 GB Gemma 4 E2B Instruct",
  expectedMinBytes: 55 * 1024 * 1024,
  apkSha256: "b2a3a74aa7c117da9adf0067fb2f314bde627ba35f77ad8416df1c79e9f70ecc",
  defaultModel: "Gemma 4 E2B Instruct (~2.3 GB, Vision + Text, auto-download on install)",
  optionalModel: "Gemma 4 E4B Instruct (~3.25 GB, Vision + Text, optional switchable model)",
  supportedDevices: "Android Phones & Tablets (64-bit & 32-bit ARM)",
  minAndroid: "Android 7.0+ (API 24)",
  minRam: "6 GB+ RAM (Safe CPU mode on 6 GB · 8 GB+ for GPU/E2B · 12 GB+ for E4B)",
  freeStorage: "~3.0 GB free space (E2B) · ~4.0 GB (E4B)",
  githubRepo: "prashantgupta9258/Personal-AI",
  // Direct APK hosted inside web/downloads/personal-ai.apk (assembled from apk-parts/)
  // so downloads work immediately on Vercel & GitHub Pages even if the GitHub repo is private.
  customApkDownloadUrl: "./downloads/personal-ai.apk?v=1.5.1",
  releaseApkUrl: "https://github.com/prashantgupta9258/Personal-AI/releases/latest/download/personal-ai.apk",
};
