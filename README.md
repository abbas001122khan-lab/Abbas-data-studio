# Abbasi Data Studio | عباسی ڈیٹا اسٹوڈیو

A mobile-first, client-ready Android data analysis studio built with **Kotlin & Jetpack Compose** (single Gradle module `:app`, zero NDK/native code) for cleaning messy spreadsheets, fixing errors safely, generating verified summaries and BI dashboards, and exporting client-ready deliverables.

---

## English Guide

### Key Capabilities
- **7 Automatic Pipeline Steps:**
  1. **Upload File** (`CSV`, `XLSX`, `DOCX`, `PDF`) — your original file is locked and **never modified**.
  2. **Cleaning** — deduplicates rows, trims whitespace, standardizes spelling/casing variants, removes junk placeholders, and repairs common OCR digit typos (`1,2OO` → `1200`).
  3. **Formatting** — normalizes dates, currencies, prices, and inferred column types.
  4. **Analysis & Statistics** — **Statistics Worker is always required ON** (sums, means, medians, min/max, standard deviations, trends, and correlations). The over-claiming ML Lab stays **OFF by default** so reports remain honest.
  5. **Summary** — executive narrative grounded strictly in code-calculated figures (via built-in **Gemini AI** on Firebase AI Logic with zero API key required, plus an offline template fallback).
  6. **Dashboard** — automatically loads analyzed data into KPI cards and charts. Upload any dashboard screenshot via the zero-permission Photo Picker to match across **20 coded templates** locally first, with Gemini AI layout fallback when confidence is low.
  7. **Final Files** — export **PDF**, **Excel (`.xlsx`)**, **Word (`.docx`)**, and **CSV** with checkboxes (**Analyzed Data**, **Summary (by Gemini)**, **Dashboard**) and one-tap presets (**All 3**, **Only Data**, **Only Dashboard**, **Only Summary**).

- **Algorithmic Problem Fixer:**
  - Clears Excel/Sheets/LibreOffice formula errors (`#ERROR!`, `#REF!`, `#DIV/0!`, `#VALUE!`, `#NAME?`, `#N/A`, `#NUM!`, `#SPILL!`, `#CALC!`, `Err:5xx`, `NaN`, `Infinity`) **without inserting fake zeros**.
  - Derives missing blanks only from provable dataset formulas (`Total = Qty × Price`, `Profit = Revenue − Cost`, `Net = Gross − Tax/Discount`) or 100%-consistent lookups; uncertain gaps ask you via explicit **Fill Median**, **Fill Mode**, **Clear Errors**, or **Make Positive** buttons.
  - Runs an autonomous in-app **AI Data Scientist** and plain English/Urdu **Review / AI Assistant** commands with full per-change **Undo / Revert**.

- **Dual-Method Accuracy Audit Gate:**
  - Calculates every key numeric total independently using two methods (**exact `BigDecimal` forward sum** and **compensated Kahan reverse sum**) and reconciles against reported statistics.
  - Verifies source vs. result row counts and requires removed rows to be accounted for in the change log.
  - Verifies significant numbers in the executive summary and exported CSV row counts.
  - **Blocks marking a project as Final (`COMPLETED`)** whenever any accuracy check fails.

- **Built-in Guided Help & Polish:**
  - **1s blank + 5s animated logo** splash screen, single-accent Indigo Light & Dark themes, smooth chart animations, English + Urdu RTL typography, Fiverr Earnings tracker, and an expandable **Guided Help** section in **Settings**.

---

### How to Build the APK

#### Option 1: GitHub Actions (Automatic APK Build)
This repository includes a ready-to-run workflow at `.github/workflows/android-apk.yml`:
1. Push your code to the `main` or `master` branch (or open **Actions → Build Android APK → Run workflow**).
2. *(Optional, if `app/google-services.json` is not committed)* Add your `google-services.json` content as a GitHub Repository Secret named **`GOOGLE_SERVICES_JSON`**.
3. The workflow installs **JDK 21**, restores `debug.keystore` from `debug.keystore.base64`, runs all unit & Robolectric tests (`./gradlew :app:testDebugUnitTest`), builds the signed debug APK (`./gradlew :app:assembleDebug`), and uploads **`AbbasiDataStudio-APK`** (`app-debug.apk`) ready to download and install on Android.

#### Option 2: Build Locally (JDK 21 + Android SDK)
```bash
# Run all unit & Robolectric tests
./gradlew :app:testDebugUnitTest

# Build ready-to-install debug APK
./gradlew :app:assembleDebug
```
Output APK path:
```text
app/build/outputs/apk/debug/app-debug.apk
```

### How to Build the Windows `.exe` (Laptop & Desktop Edition)

Abbasi Data Studio includes a dedicated **`:desktop` Windows / JVM module** sharing the exact same verified cleaning, problem-fixer, BI dashboard, and dual-method Accuracy Audit engines, plus responsive **Laptop & Desktop layouts** (`NavigationRail` + two-pane split workbenches) across Android tablets/Chromebooks too.

#### Option 1: GitHub Actions (Automatic `.exe` Build)
This repository includes a ready-to-run workflow at **`.github/workflows/windows-exe.yml`**:
1. Push your code to `main` or `master` (or open **GitHub → Actions → Build Windows EXE → Run workflow**).
2. The `windows-latest` runner compiles & tests `:desktop`, bundles the runtime JARs, generates `app_icon.ico`, and packages **two ready-to-download artifacts** using **JDK 21 `jpackage`**:
   - **`AbbasiDataStudio-Windows-Installer-EXE`** (`AbbasiDataStudio-1.0.0.exe` — full Windows installer with Start Menu & Desktop shortcut)
   - **`AbbasiDataStudio-Windows-Portable-EXE`** (`AbbasiDataStudio-Windows-Portable.zip` — unzip and double-click `AbbasiDataStudio.exe`, no Java installation required)

#### Option 2: Build the `.exe` Locally on Windows (JDK 21)
```powershell
# 1. Run desktop tests & collect JAR dependencies
.\gradlew.bat :desktop:test :desktop:collectAppJars

# 2. Run directly during development
.\gradlew.bat :desktop:run

# 3. Package standalone Windows .exe (no WiX needed for app-image; add WiX v3 for --type exe installer)
jpackage --type app-image `
  --name AbbasiDataStudio `
  --app-version 1.0.0 `
  --input desktop/build/jpackage-input `
  --main-jar desktop-1.0.0.jar `
  --main-class com.abbas.desktop.DesktopMainKt `
  --dest desktop/build/jpackage-portable
```

### Project Configuration Notes
- **JDK:** Java 21 (Android `:app` AGP 9.1.1 / Gradle 9.3.1, Desktop `:desktop` Kotlin JVM + JDK 21 `jpackage`).
- **Desktop Screens:** Responsive `1340×860` desktop workbench (`Navigation` sidebar, Drag-and-Drop ingestion, split Review & Accuracy Audit tables, BI Chart Grid, Multi-format Exporter, and Light/Dark + English/Urdu toggle).
- **Signing (Android):** Debug builds automatically sign with `debug.keystore` (restored from `debug.keystore.base64` on CI).
- **Firebase AI Logic (Android):** Uses `Firebase.ai` and App Check via `app/google-services.json` (no hardcoded `GEMINI_API_KEY` needed). Optional third-party keys (OpenAI/Claude/DeepSeek) can be entered inside **Settings → Multi-AI API Keys**.

---

## اردو رہنما (Urdu Guide)

**عباسی ڈیٹا اسٹوڈیو** اب **اینڈرائیڈ** اور **ونڈوز ڈیسک ٹاپ (`.exe`)** دونوں کے لیے دستیاب ہے — بڑی لیپ ٹاپ/کمپیوٹر اسکرینز (`NavigationRail` اور دو حصوں والی ڈیسک ٹاپ اسکرینز) کے ساتھ۔

### اہم خصوصیات
- **7 خودکار مراحل:**
  1. **فائل اپ لوڈ** (`CSV`, `XLSX`, `DOCX`, `PDF`) — اصلی فائل کبھی تبدیل نہیں ہوتی۔
  2. **صفائی** — ڈپلیکیٹ قطاریں، ہجے کا فرق، خالی جگہیں، غلط نمبرز (`1,2OO` → `1200`) اور Excel فارمولا ایررز (`#ERROR!`, `#REF!`, `#DIV/0!`, `#VALUE!`, `#NAME?`, `#N/A`, `#SPILL!`, `#CALC!`, `Err:5xx`, `NaN`) صاف کیے جاتے ہیں (بغیر کوئی فرضی `0` ڈالے)۔
  3. **فارمیٹنگ** — تاریخیں، قیمتیں اور کالم ٹائپس درست کیے جاتے ہیں۔
  4. **تجزیہ اور شماریات** — **Statistics ورکر ہمیشہ لازمی آن** رہتا ہے، جبکہ غلط دعوے کرنے والا ML لیب بند رہتا ہے۔
  5. **سمری** — کوڈ سے حساب کیے گئے اصل اعداد پر مبنی خلاصہ (بلٹ اِن Gemini AI اور آف لائن بیک اپ کے ساتھ)۔
  6. **ڈیش بورڈ** — حقیقی ڈیٹا سے KPIs اور چارٹس خودکار بنتے ہیں۔ **Upload Template Image** سے کسی بھی ڈیش بورڈ کی تصویر اپ لوڈ کر کے 20 کوڈ شدہ ٹیمپلیٹس یا Gemini AI سے میچ کیا جا سکتا ہے۔
  7. **فائنل فائلیں** — **Analyzed Data**، **Summary (by Gemini)** اور **Dashboard** کے 3 چیک باکس اور **All 3 / Only Data / Only Dashboard / Only Summary** پری سیٹس کے ساتھ **PDF، Excel، Word، CSV اور HTML** ایکسپورٹ۔

- **Accuracy Audit Gate:** تمام جمع دو طریقوں (**BigDecimal** اور **Kahan**) سے چیک ہوتے ہیں، قطاروں اور سمری کے اعداد کا موازنہ ہوتا ہے، اور کسی بھی غلطی پر فائل **Final مارک نہیں** کی جاتی۔
- **Guided Help (سیٹنگز میں مکمل گائیڈ):** سیٹنگز کے اندر اردو اور انگریزی میں تفصیلی رہنما حصے موجود ہیں۔

### GitHub پر Windows `.exe` ڈاؤن لوڈ کرنے کا طریقہ (اب Push پر صرف `.exe` بنے گا)
- اب کوڈ GitHub پر پش کرنے پر **APK خودکار نہیں بنتا**؛ صرف **Build Windows EXE** ورک فلو خودکار چلتا ہے (Android APK صرف تب بنے گا جب آپ خود *Manual* چلائیں)۔
- **GitHub → Actions → Build Windows EXE** کھولیں اور مکمل ہونے پر ڈاؤن لوڈ کریں:
  1. **`AbbasiDataStudio-Windows-Installer-EXE`** — ڈاؤن لوڈ زپ کو ان زپ کریں، اندر براہِ راست **`AbbasiDataStudio-1.0.0.exe`** ونڈوز انسٹالر ملے گا۔
  2. **`AbbasiDataStudio-Windows-Portable-EXE`** — ان زپ کر کے فوراً **`AbbasiDataStudio.exe`** چلائیں (بغیر Java انسٹال کیے)۔
- **Android APK (اختیاری):** صرف ضرورت پڑنے پر **GitHub → Actions → Build Android APK (Manual Only) → Run workflow** خود چلائیں۔
- لوکل کمپیوٹر پر ٹیسٹ اور بلڈ کرنے کے لیے:
```bash
./gradlew :app:testDebugUnitTest :desktop:test
./gradlew :app:assembleDebug :desktop:collectAppJars
```

