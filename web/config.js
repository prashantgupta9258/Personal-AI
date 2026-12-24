/**
 * Single configuration file for Vercel & GitHub Pages deployment.
 */
window.PERSONAL_AI_CONFIG = {
  appName: "Personal AI",
  version: "1.2",
  apkFileName: "personal-ai.apk",
  apkSizeLabel: "~66 MB APK (arm64-v8a) · +1.5 GB Qwen2.5 1.5B Instruct",
  expectedMinBytes: 50 * 1024 * 1024,
  apkSha256: "784f539fd3cbd447a9aaa1b13509cefcaea2af32d1ebe825715ded4414214bf9",
  defaultModel: "Qwen2.5 1.5B Instruct (~1.5 GB Q8, 4K context, text-only + offline OCR)",
  supportedDevices: "Android Phones & Tablets",
  minAndroid: "Android 7.0+ (API 24)",
  minRam: "5 GB min · 6 GB+ recommended RAM",
  freeStorage: "~2.0 GB free space",
  githubRepo: "prashantgupta9258/Personal-AI",
  // Direct APK hosted inside web/downloads/personal-ai.apk (assembled from apk-parts/)
  // so downloads work immediately on Vercel & GitHub Pages even if the GitHub repo is private.
  customApkDownloadUrl: "./downloads/personal-ai.apk",
  releaseApkUrl: "https://github.com/prashantgupta9258/Personal-AI/releases/latest/download/personal-ai.apk",
};
