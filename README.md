# Personal AI (Android + GitHub + Vercel)

**Personal AI** is a native Kotlin + Jetpack Compose Android assistant that runs local on-device AI models (`LiteRT-LM`) with offline chat, Writing Mail from documents & conditions, 15 AI Tools, PDF/DOCX/TXT/CSV Q&A, offline OCR, and **7-day auto-delete storage optimization**.

## Project Structure

- `app/` — Native Android application (`com.aistudio.personalai.vktqzm`)
- `web/` — Mobile-first static Download Portal with a slide-out **Menu → Download App (.apk)** option (works on **Vercel** and **GitHub Pages**)
- `vercel.json` — Ready-to-deploy Vercel configuration (`outputDirectory: "web"`)
- `.github/workflows/android-build.yml` — Runs unit tests, builds `personal-ai.apk`, uploads artifact, and attaches APK to GitHub Releases on `v*` tags
- `.github/workflows/deploy-pages.yml` — Deploys the same Download Portal to **GitHub Pages**

---

## 1. Deploy on GitHub (Auto-Build APK + Download Portal)

1. Push this repository to GitHub (you can use the **GitHub** button in AI Studio).
2. Open your repo **Settings → Actions → General → Workflow permissions** and select **Read and write permissions**.
3. To publish a downloadable APK for users, push a version tag:
   ```bash
   git tag v1.0
   git push origin v1.0
   ```
   GitHub Actions will test, build, and attach **`personal-ai.apk`** to **Releases** automatically (supports files up to 2 GB free — avoiding GitHub's 100 MB git push limit).
4. Optional **GitHub Pages**: Go to **Settings → Pages → Source → GitHub Actions** to make the Download Portal live on `https://<username>.github.io/<repo>/`. On GitHub Pages, `web/app.js` auto-detects your repo for the Menu **Download App** button.

*(Optional signed release build: add `RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, and `KEY_PASSWORD` in GitHub Repo Secrets.)*

---

## 2. Deploy on Vercel (Mobile Download Website)

Vercel cannot execute a native Android `.apk` directly, so it hosts the fast **Personal AI Download Portal** (`web/`) where mobile users open the **Menu (`☰`)** and tap **Download App (.apk)**:

1. Edit `web/config.js` and set your GitHub repo:
   ```js
   githubRepo: "YOUR_USERNAME/YOUR_REPO",
   ```
   *(Or set `customApkDownloadUrl` if you host the APK elsewhere.)*
2. Import this GitHub repository in **Vercel** and click **Deploy**.
   - `vercel.json` automatically configures `outputDirectory: "web"` with zero build step needed.
3. Share your Vercel URL with users — they can open the **Menu (`☰`)** or tap **Download Android App (.apk)** to install on Android.

---

## 3. Install / Build on Android Phone

- **Users:** Download `personal-ai.apk` from the Vercel/GitHub portal or GitHub Releases, allow **Install unknown apps**, and tap the APK to install.
- **Developers (Android Studio):** Open the project root in Android Studio, sync Gradle, connect an Android phone with USB Debugging enabled, and click **Run** (or **Build → Build APK(s)**).

### Mobile Requirements
- Android 7.0 (API 24)+ · 64-bit ARM (`arm64-v8a`) recommended
- 3–4 GB RAM minimum (`Qwen3 0.6B Fast`), 6 GB+ recommended for `Qwen2.5 1.5B`
- ~600 MB free space (124 MB APK + 331 MB starter model + headroom)
- Chats, photos, and PDFs auto-delete after **7 days** by default (configurable in **Storage Management**)
