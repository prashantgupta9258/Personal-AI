# Personal AI (Android Phone & Tablet + GitHub + Vercel)

**Personal AI (Seetal v1.4.2)** is a native Kotlin + Jetpack Compose Android assistant for **phones and tablets** powered by **`Gemma 4 E2B Instruct`** as the default auto-download on-device model (**Vision + Text**, **`LiteRT-LM 0.21.0`**) with **`Gemma 4 E4B Instruct`** as an optional higher-accuracy upgrade. It features **hybrid offline RAG** (vector + BM25 + bilingual concept clusters), **PDF (incl. scanned & mixed OCR), DOCX, XLSX, PPTX, TXT/MD/LOG, and CSV/TSV** parsing with SHA-256 duplicate detection, layout-aware offline OCR, complete code generation with auto-continuation and static syntax/security scanning, bilingual context resolution, rolling conversation memory, Writing Mail, 15 AI Tools, foreground-only online quick facts, and **7-day auto-delete storage optimization**.

## Latest APK Build (`v1.4.2`, `versionCode 7`)

- **Direct APK Download (GitHub Releases):** [`personal-ai.apk` (Latest)](https://github.com/prashantgupta9258/Personal-AI/releases/latest/download/personal-ai.apk) · [All Releases](https://github.com/prashantgupta9258/Personal-AI/releases)
- **GitHub Pages Download Portal:** [`prashantgupta9258.github.io/Personal-AI/`](https://prashantgupta9258.github.io/Personal-AI/)
- **Size:** `~61 MB` (`63,566,087` bytes, pure Gradle AGP + `apksigner` build for `arm64-v8a` + `armeabi-v7a`, 16KB aligned + **v1 JAR + v2 + v3 signed** for all Android 7.0+ OEM installers, R8 + unused-dep optimized)
- **Chunks:** `apk-parts/personal-ai.apk.part00` .. `part06` (7 chunks, `< 9.5 MB` each, protected by `.gitattributes` binary rules)
- **SHA-256:** `1178709e99780e4a14611cb96d8e09abe61b37c64345de1e0279c39435288d9f`
- **Runtime:** `LiteRT-LM 0.21.0` (supports Gemma 4 `.litertlm` format `1.9.0` externalized `TFLiteWeights` with automatic cache cleanup and CPU/text-only fallbacks)
- **Master Upgrade (v1.4):** Attachment size/path hardening, OOXML ZIP entry-flood guards, SHA-256 duplicate document detection, `LocalVectorIndex` `maxGrams` fix + new bilingual concept clusters, bilingual follow-up language inheritance, fabricated confidence % scrubbing, multi-part completeness checks, Hinglish contradiction detection, and read-only code security warnings (incl. Go, Rust, SQL, HTML, PHP, Dart, Swift)
- **Default Auto-Download Model:** `Gemma 4 E2B Instruct` (`~2.3 GB` / `2.48 GB` decimal, Vision + Text, Apache 2.0, ungated)
- **Optional Upgrade Model:** `Gemma 4 E4B Instruct` (`~3.25 GB` / `3.49 GB` decimal, Vision + Text, Apache 2.0, ungated)

## Project Structure

- `app/` — Native Android phone & tablet application (`com.aistudio.personalai.vktqzm`, adaptive `PermanentNavigationDrawer` on `≥840 dp` tablets and 3-column grid on `≥600 dp`)
- `apk-parts/` — Signed `arm64-v8a` APK split into `< 9.5 MB` chunks (reassembled automatically on Vercel, GitHub Pages, and GitHub Releases)
- `web/` — Phone & tablet responsive static Download Portal with a slide-out **Menu → Download App (.apk)** option (works on **Vercel** and **GitHub Pages**)
- `vercel.json` — Ready-to-deploy Vercel configuration that assembles `apk-parts/` → `web/downloads/personal-ai.apk` with exact byte/SHA-256 verification and proper APK headers
- `.github/workflows/android-build.yml` — Immediately publishes & updates the `latest` GitHub Release APK (`personal-ai.apk`) from `apk-parts/`, runs unit tests, builds & verifies APK from source
- `.github/workflows/deploy-pages.yml` — Assembles & verifies APK from `apk-parts/` and deploys the Download Portal to **GitHub Pages**

---

## 1. Deploy on GitHub (Auto-Update Releases APK + GitHub Pages Portal)

1. Push this repository to GitHub (`prashantgupta9258/Personal-AI`) using the **GitHub** button in AI Studio.
2. Open your repo **Settings → Actions → General → Workflow permissions** and select **Read and write permissions**.
3. Every push to `main` automatically updates the **`latest` GitHub Release** (`https://github.com/prashantgupta9258/Personal-AI/releases/latest/download/personal-ai.apk`), and pushing a `v*` tag creates a versioned release:
   ```bash
   git tag v1.4.2
   git push origin v1.4.2
   ```
4. **GitHub Pages Portal:** Go to **Settings → Pages → Build and deployment → Source** and select **GitHub Actions** (not "Deploy from a branch") so `https://prashantgupta9258.github.io/Personal-AI/` updates automatically on every push.

*(Optional signed release build: add `RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, and `KEY_PASSWORD` in GitHub Repo Secrets.)*

---

## 2. Deploy on Vercel (Phone & Tablet Download Website)

Vercel hosts the fast **Personal AI Download Portal** (`web/`), and `vercel.json` automatically assembles and verifies `apk-parts/` into `web/downloads/personal-ai.apk` during build:

1. Push/sync this repo to GitHub (`prashantgupta9258/Personal-AI`).
2. Import the repository in **Vercel** (keep default build settings — do not override Build Command) and click **Deploy**.
3. Share your Vercel URL with users — they can open the **Menu (`☰`)** or tap **Download Android App (.apk)** from any Android phone or tablet.

---

## 3. Install / Build on Android Phone or Tablet

- **Users:** Download `personal-ai.apk` (~61 MB) from the Vercel/GitHub portal or GitHub Releases, allow **Install unknown apps**, and tap the APK to install. On first launch with Wi-Fi and sufficient storage, **`Gemma 4 E2B Instruct`** (~2.3 GB) downloads automatically. To upgrade later, open **AI Models** and download **`Gemma 4 E4B Instruct`** (~3.25 GB).
- **Developers (Android Studio):** Open the project root in Android Studio, sync Gradle, connect an Android phone or tablet with USB Debugging enabled, and click **Run** (or **Build → Build APK(s)**).

### Phone & Tablet Requirements

- **Devices:** Android phones & tablets (adaptive layout for portrait, landscape & wide screens)
- **OS & CPU:** Android 7.0 (API 24)+ · ARM (`arm64-v8a` + `armeabi-v7a`, 64-bit recommended for Gemma 4)
- **RAM:** 6 GB+ (**8 GB+ recommended**) for `Gemma 4 E2B Instruct` · 8 GB+ (**12 GB+ recommended**) for `Gemma 4 E4B Instruct`
- **Free Storage:** ~3.0 GB free for E2B (~61 MB APK + ~2.3 GB model + headroom) · ~4.0 GB for E4B
- **Supported Files:** PDF (incl. scanned & mixed OCR up to 40 pages), DOCX, XLSX, PPTX, TXT/MD/LOG, CSV/TSV · JPEG, PNG, WEBP (direct Vision + offline OCR)
- **Auto-Delete:** Chats, photos, and documents auto-delete after **7 days** by default (configurable in **Storage Management**)
- **Internet:** Zero background usage — first-time model download + optional foreground-only quick facts (~1–5 KB)
