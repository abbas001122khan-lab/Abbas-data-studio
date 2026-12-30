# Abbasi Data Studio

Offline-first Android data cleaning, formatting, analytics, visualization, forecasting, and white-label reporting studio with built-in Gemini AI step-by-step verification and automatic error repair.

## Build APK Automatically on GitHub

This repository includes a ready-to-run GitHub Actions workflow at `.github/workflows/android-apk.yml`.

### Steps (English)
1. Push this repository to GitHub (`main` or `master` branch).
2. Open your GitHub repository → click the **Actions** tab.
3. Select **Build Android APK** (it starts automatically on push, or click **Run workflow**).
4. Once green, scroll to **Artifacts** and download **`AbbasiDataStudio-APK`**.
5. Extract the ZIP and install `app-debug.apk` on your Android phone.

> **Firebase AI Logic (Built-in Gemini AI):** `app/google-services.json` is used during build. If you keep `google-services.json` private, add its full contents as a GitHub Repository Secret named `GOOGLE_SERVICES_JSON`.

### طریقہ کار (اردو)
1. یہ کوڈ GitHub پر پش کریں (`main` یا `master` برانچ)۔
2. GitHub میں **Actions** ٹیب کھولیں۔
3. **Build Android APK** خود بخود چل پڑے گا (یا **Run workflow** بٹن دبائیں)۔
4. سبز ٹِک لگنے کے بعد نیچے **Artifacts** سے **`AbbasiDataStudio-APK`** ڈاؤن لوڈ کریں۔
5. ZIP نکال کر `app-debug.apk` اپنے موبائل میں انسٹال کر لیں۔
