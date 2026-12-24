# Personal AI (Android Phone & Tablet + GitHub + Vercel)

**Personal AI (Seetal v1.2)** is a native Kotlin + Jetpack Compose Android assistant for **phones and tablets** powered by **`Qwen2.5 1.5B Instruct`** as the single default on-device model (`LiteRT-LM`). It features **hybrid offline RAG** (vector + BM25 + bilingual concept clusters), **PDF (incl. scanned & mixed OCR), DOCX, XLSX, PPTX, TXT/MD/LOG, and CSV/TSV** parsing, layout-aware offline OCR with table reconstruction & diagram honesty warnings, complete code generation with auto-continuation and static syntax validation, rolling conversation memory, Writing Mail, 15 AI Tools, foreground-only online quick facts, and **7-day auto-delete storage optimization**.

## Latest APK Build (`v1.2`, `versionCode 2`)

- **Size:** `~66 MB` (`69,001,547` bytes, 64-bit `arm64-v8a`, clean repack + 16KB aligned + v1/v2/v3 signed)
- **Chunks:** `apk-parts/personal-ai.apk.part00` .. `part07` (8 chunks, `< 9.5 MB` each, protected by `.gitattributes` binary rules)
- **SHA-256:** `784f539fd3cbd447a9aaa1b13509cefcaea2af32d1ebe825715ded4414214bf9`
- **Default Local Model:** `Qwen2.5 1.5B Instruct` (`~1.5 GB` Q8, 4K context, text-only + offline OCR for images)

## Project Structure

- `app/` — Native Android phone & tablet application (`com.aistudio.personalai.vktqzm`, adaptive `PermanentNavigationDrawer` on `≥840 dp` tablets and 3-column grid on `≥600 dp`)
- `apk-parts/` — Signed `arm64-v8a` APK split into `< 9.5 MB` chunks (reassembled automatically on Vercel and GitHub Pages)
- `web/` — Phone & tablet responsive static Download Portal with a slide-out **Menu → Download App (.apk)** option (works on **Vercel** and **GitHub Pages**)
- `vercel.json` — Ready-to-deploy Vercel configuration that assembles `apk-parts/` → `web/downloads/personal-ai.apk` with proper APK headers
- `.github/workflows/android-build.yml` — Runs unit tests, builds `personal-ai.apk`, uploads artifact, prints SHA-256, and attaches APK to GitHub Releases on pushes / `v*` tags
- `.github/workflows/deploy-pages.yml` — Assembles APK from `apk-parts/`, prints SHA-256, and deploys the Download Portal to **GitHub Pages**

---

## 1. Deploy on GitHub (Auto-Build APK + Download Portal)

1. Push this repository to GitHub (`prashantgupta9258/Personal-AI`) using the **GitHub** button in AI Studio.
2. Open your repo **Settings → Actions → General → Workflow permissions** and select **Read and write permissions**.
3. To publish a downloadable APK for users, push a version tag:
   ```bash
   git tag v1.2
   git push origin v1.2
   ```
   GitHub Actions will test, build, and attach **`personal-ai.apk`** to **Releases** automatically.
4. Optional **GitHub Pages**: Go to **Settings → Pages → Source → GitHub Actions** to make the Download Portal live on `https://prashantgupta9258.github.io/Personal-AI/`.

*(Optional signed release build: add `RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, and `KEY_PASSWORD` in GitHub Repo Secrets.)*

---

## 2. Deploy on Vercel (Phone & Tablet Download Website)

Vercel hosts the fast **Personal AI Download Portal** (`web/`), and `vercel.json` automatically assembles `apk-parts/` into `web/downloads/personal-ai.apk` during build:

1. Push/sync this repo to GitHub (`prashantgupta9258/Personal-AI`).
2. Import the repository in **Vercel** (keep default build settings — do not override Build Command) and click **Deploy**.
3. Share your Vercel URL with users — they can open the **Menu (`☰`)** or tap **Download Android App (.apk)** from any Android phone or tablet.

---

## 3. Install / Build on Android Phone or Tablet

- **Users:** Download `personal-ai.apk` (~66 MB) from the Vercel/GitHub portal or GitHub Releases, allow **Install unknown apps**, and tap the APK to install. On first launch with Wi-Fi, open **Models** to download `Qwen2.5 1.5B Instruct` (~1.5 GB).
- **Developers (Android Studio):** Open the project root in Android Studio, sync Gradle, connect an Android phone or tablet with USB Debugging enabled, and click **Run** (or **Build → Build APK(s)**).

### Phone & Tablet Requirements

- **Devices:** Android phones & tablets (adaptive layout for portrait, landscape & wide screens)
- **OS & CPU:** Android 7.0 (API 24)+ · 64-bit ARM (`arm64-v8a`)
- **RAM:** 5 GB minimum · **6 GB+ recommended** for smooth `Qwen2.5 1.5B Instruct` inference
- **Free Storage:** ~2.0 GB free (~66 MB APK + ~1.5 GB `Qwen2.5 1.5B Instruct` model + headroom)
- **Supported Files:** PDF (incl. scanned & mixed OCR up to 40 pages), DOCX, XLSX, PPTX, TXT/MD/LOG, CSV/TSV · JPEG, PNG, WEBP (offline OCR; diagram/chart honest warning since Qwen2.5 1.5B Instruct is text-only)
- **Auto-Delete:** Chats, photos, and documents auto-delete after **7 days** by default (configurable in **Storage Management**)
- **Internet:** Zero background usage — first-time model download + optional foreground-only quick facts (~1–5 KB)
