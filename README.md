# Personal AI (Android + GitHub + Vercel)

**Personal AI (Seetal)** is a native Kotlin + Jetpack Compose Android assistant that runs local on-device AI models (`LiteRT-LM`) with smart question-focused replies, fresh per-question context, repetition-loop protection, foreground-only online quick facts, Writing Mail from documents & conditions, 15 AI Tools, PDF/DOCX/TXT/CSV Q&A, offline OCR, and **7-day auto-delete storage optimization**.

## Project Structure

- `app/` — Native Android application (`com.aistudio.personalai.vktqzm`)
- `apk-parts/` — Signed `arm64-v8a` phone APK split into `< 9.5 MB` chunks (reassembled automatically on Vercel and GitHub Pages)
- `web/` — Mobile-first static Download Portal with a slide-out **Menu → Download App (.apk)** option (works on **Vercel** and **GitHub Pages**)
- `vercel.json` — Ready-to-deploy Vercel configuration that assembles `apk-parts/` → `web/downloads/personal-ai.apk` with proper APK headers
- `.github/workflows/android-build.yml` — Runs unit tests, builds `personal-ai.apk`, uploads artifact, and attaches APK to GitHub Releases on `v*` tags
- `.github/workflows/deploy-pages.yml` — Assembles APK from `apk-parts/` and deploys the Download Portal to **GitHub Pages**

---

## 1. Deploy on GitHub (Auto-Build APK + Download Portal)

1. Push this repository to GitHub (`prashantgupta9258/Personal-AI`) using the **GitHub** button in AI Studio.
2. Open your repo **Settings → Actions → General → Workflow permissions** and select **Read and write permissions**.
3. To publish a downloadable APK for users, push a version tag:
   ```bash
   git tag v1.1
   git push origin v1.1
   ```
   GitHub Actions will test, build, and attach **`personal-ai.apk`** to **Releases** automatically.
4. Optional **GitHub Pages**: Go to **Settings → Pages → Source → GitHub Actions** to make the Download Portal live on `https://prashantgupta9258.github.io/Personal-AI/`.

*(Optional signed release build: add `RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, and `KEY_PASSWORD` in GitHub Repo Secrets.)*

---

## 2. Deploy on Vercel (Mobile Download Website)

Vercel hosts the fast **Personal AI Download Portal** (`web/`), and `vercel.json` automatically assembles `apk-parts/` into `web/downloads/personal-ai.apk` during build:

1. Push/sync this repo to GitHub (`prashantgupta9258/Personal-AI`).
2. Import the repository in **Vercel** (keep default build settings — do not override Build Command) and click **Deploy**.
3. Share your Vercel URL with users — they can open the **Menu (`☰`)** or tap **Download Android App (.apk)** to install on Android.

---

## 3. Install / Build on Android Phone

- **Users:** Download `personal-ai.apk` (~69 MB) from the Vercel/GitHub portal or GitHub Releases, allow **Install unknown apps**, and tap the APK to install.
- **Developers (Android Studio):** Open the project root in Android Studio, sync Gradle, connect an Android phone with USB Debugging enabled, and click **Run** (or **Build → Build APK(s)**).

### Mobile Requirements
- Android 7.0 (API 24)+ · 64-bit ARM (`arm64-v8a`)
- 3–4 GB RAM minimum (`Qwen3 0.6B Fast`), 6 GB+ recommended for `Qwen2.5 1.5B`
- ~550 MB free space (~69 MB APK + 331 MB starter model + headroom)
- Chats, photos, and PDFs auto-delete after **7 days** by default (configurable in **Storage Management**)
