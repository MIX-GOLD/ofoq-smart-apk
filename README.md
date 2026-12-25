# OfoqSmart Android (أفق الذكي) — v3.0.0

Independent Android project exported from **AIAuto** for building the **OfoqSmart** APK automatically using **GitHub Actions** (free).

## Identity & Baseline
- **App Name:** أفق للصور / OfoqSmart
- **Suggested GitHub Repo:** `ofoq-smart-apk`
- **Package ID / Namespace:** `com.ofoq.imagedownloader`
- **Version:** `3.0.0` (`versionCode = maxOf(3000, 2990 + GITHUB_RUN_NUMBER)`)
- **SDK:** `minSdk 24` / `targetSdk 34` / `compileSdk 34`
- **Toolchain:** JDK 17, Gradle 8.7, Android Gradle Plugin 8.5.2, Kotlin 1.9.24

## First-Time GitHub Actions Setup (Important)
GitHub Actions **does NOT read or register** `.github/workflows/build-apk.yml` while it remains compressed inside `OfoqSmart-Android.zip`.

Choose **one** of these two methods:

### Method A — Easiest from Phone Browser
1. Create a new GitHub repository named `ofoq-smart-apk`.
2. Upload `OfoqSmart-Android.zip` to the repository root and click **Commit changes**.
3. Click **Add file → Create new file**, enter the path `.github/workflows/build-apk.yml`, paste the workflow YAML from this project (or copy it from the app's APK tab), and click **Commit changes**.
4. Open the **Actions** tab → wait ~2 minutes for **Build OfoqSmart APK** to finish → download the **OfoqSmart-APK** artifact containing `OfoqSmart-v3.0.0.apk`.

### Method B — Upload Extracted Folders
1. Extract `OfoqSmart-Android.zip` on your computer or phone.
2. Push/upload all extracted files and folders — making sure `.github/workflows/build-apk.yml` is present at the repository root — to `ofoq-smart-apk`.
3. Open the **Actions** tab and download **OfoqSmart-APK** when finished.

## Signing Strategy (No Secrets in Source Code)
- By default, GitHub Actions caches `~/.android/debug.keystore` so future builds keep the same update signature.
- For a permanent custom signing keystore, add these **Repository Secrets** in GitHub (**Settings → Secrets and variables → Actions**):
  - `OFOQ_KEYSTORE_BASE64`
  - `OFOQ_KEYSTORE_PASSWORD`
  - `OFOQ_KEY_ALIAS`
  - `OFOQ_KEY_PASSWORD`

## Local Build Note
This export intentionally omits a binary `gradle-wrapper.jar` so it stays pure text templates. Open the extracted folder in **Android Studio** (JDK 17) or run `gradle assembleDebug` with Gradle 8.7 installed locally.
