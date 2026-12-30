# Abbasi Data Studio | عباسی ڈیٹا اسٹوڈیو

An **offline-first**, client-side Android data analysis studio built with **Kotlin & Jetpack Compose** (single Gradle module `:app`, zero NDK/native code) for paid client work.

---

## English Guide

### Key Principles
- **Offline-First & Private:** All core importing, cleaning, formatting, analysis, dashboarding, template filling, script generation, and exports run locally on device. No internet is required for core work.
- **One Shared Dataset Per Project:** Your imported original file is stored separately and **never modified**.
- **Consistent Guided UX:** Every module uses `Step X of Y`, plain-language instructions, an example, and `Back / Next` navigation.
- **Safe Editing:** Every transformation follows **`preview → approve → apply → undo`** with an audit log and row-count / totals reconciliation after every step.
- **Deterministic Math (Zero AI Guessing):** All statistics, sums, means, medians, group-bys, correlations, and trends are calculated in Kotlin code. Blanks stay blank (`NaN`/`NA`) unless you explicitly ask to fill them. Non-summable columns (e.g., `Unit_Price`, `Age`, `Rating`, `ID`) are guarded against accidental summing.
- **Explicit Scope:** Contains **no insurance-claim ML models** and performs **no `.pbix` binary editing** (Power BI Kit generates clean CSV tables, DAX measures, JSON theme, and a build guide instead).
- **Gemini AI Only With Consent:** Module 9 (`Image/PDF to Excel`) uses **Firebase AI Logic** (no hardcoded API key required) and strictly blocks any upload until you grant explicit permission.

### All 11 Modules
1. **Data Entry** (`feature/entry`) — Create fields, set types/validation rules, enter in form or grid, check duplicates, save.
2. **Cleaning** (`feature/cleaning`) — Import XLSX/CSV, choose sheet/header, profile blanks/duplicates/spaces/wrong types/outliers, review change log, undo/save.
3. **Formatting** (`feature/formatting`) — Set date, number, currency (`Rs.`, `PKR`, `$`, `€`, `£`, `AED`), and text formats; split, merge, rename; save reusable templates.
4. **Analysis** (`feature/analysis`) — Descriptive stats, group-by, pivot, Pearson correlation, monthly trend, OLS linear forecast with formulas and rows-used notes.
5. **Dashboard** (`feature/dashboard`) — Multi-KPI & multi-chart builder, live category/date filters, preview, export `.xlsx` with **live Excel formulas**.
6. **Template Fill** (`feature/templatefill`) — Detect tables & `{{placeholders}}` in an existing `.xlsx` template, approve mapping, fill a copy while preserving formulas/styles, reconcile totals, and report anything unsupported.
7. **Power BI Kit** (`feature/powerbi`) — Export fixed-name CSVs (`fact_data.csv`, `dim_calendar.csv`, `dim_*.csv`), DAX measures (with non-summable guards), JSON theme, and step-by-step build guide.
8. **File Studio** (`feature/filestudio`) — Selectively include Data Table, KPIs, Statistics, and Chart Summaries; brand with template/logo label; export PDF, XLSX, DOCX (Urdu UTF-8 safe), and CSV.
9. **Image/PDF to Excel** (`feature/ocr`) — Pick image/PDF → explicit consent dialog → Gemini via Firebase AI Logic extracts structured JSON → review/edit flagged cells (`[?]`, ragged rows, faded ink) → export `.xlsx`.
10. **Python/R Scripts** (`feature/scripts`) — Generate reproducible `pandas`/`numpy` (`analysis_repro.py`) and Base R (`analysis_repro.R`) scripts plus `RUN_INSTRUCTIONS.md` and `cleaned_data.csv` in a ZIP.
11. **All-in-One** (`feature/allinone`) — End-to-end pipeline (`Import → Clean → Format → Analyze → Dashboard → Report → Delivery ZIP`) with `README_DELIVERY.md` reconciling row counts, blanks, and numeric totals at every stage.

### Known-Answer Verification
On the 7-row CSV (`ID,Date,Region,Amount`) with one exact duplicate (`ID=3`), one trailing-space lowercase region (`"south "`), and one blank amount (`ID=6`):
- **6 rows**, **5 valid amounts**, **1 blank kept**
- **Sum:** `2,000` · **Mean:** `400` · **Median:** `300`
- **Regions:** `North = 1,400`, `South = 600`
- **Months:** `Jan = 300`, `Feb = 700`, `Mar = 1,000`

### Running Tests & Building the APK
**Local (JDK 17 + Android SDK):**
```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```
The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

**GitHub Actions (`.github/workflows/android-apk.yml`):**
1. Add your `google-services.json` content as a GitHub repository secret named `GOOGLE_SERVICES_JSON`.
2. Push to `main`/`master` or trigger the **Build Android APK** workflow manually.
3. The workflow runs all unit tests (`:app:testDebugUnitTest`), builds the debug APK, and uploads artifact **`AbbasiDataStudio-APK`**.

### Firebase AI Logic Note
No `GEMINI_API_KEY` is needed in `.env.example` or source code. Module 9 uses Firebase AI Logic (`Firebase.ai`) backed by `app/google-services.json` and Firebase App Check. All other modules work completely offline.

---

## اردو رہنما (Urdu Guide)

**عباسی ڈیٹا اسٹوڈیو** ایک **آف لائن فرسٹ** اینڈرائیڈ ڈیٹا اینالسز ایپ ہے جو **Kotlin اور Jetpack Compose** میں کلائنٹ پروجیکٹس کے لیے بنائی گئی ہے (ایک Gradle ماڈیول `:app`، کوئی NDK یا native کوڈ نہیں)۔

### اہم اصول
- **آف لائن اور محفوظ:** ڈیٹا امپورٹ، کلیننگ، فارمیٹنگ، تجزیہ، ڈیش بورڈ، ٹیمپلیٹ فل، اسکرپٹس اور ایکسپورٹ سب ڈیوائس پر مقامی طور پر چلتے ہیں۔
- **اصل فائل کبھی تبدیل نہیں ہوتی:** ہر پروجیکٹ کا ایک مشترکہ ڈیٹا سیٹ ہوتا ہے، اور اصل امپورٹ شدہ فائل محفوظ رہتی ہے۔
- **آسان رہنمائی:** ہر اسکرین پر `Step X of Y`، سادہ ہدایات، مثال، اور `Back / Next` بٹن ہیں۔
- **محفوظ تبدیلی:** ہر عمل **`پریویو → منظوری → اپلائی → اَن ڈو`** کے ذریعے ہوتا ہے، اور ہر مرحلے پر قطاروں اور ٹوٹل کا حساب دکھایا جاتا ہے۔
- **درست حساب کتاب (کوئی AI اندازہ نہیں):** تمام جمع، اوسط، میڈین، گروپ بائی، کوریلیشن اور ٹرینڈ Kotlin کوڈ سے نکلتے ہیں۔ خالی سیلز کو خودکار طور پر `0` نہیں بنایا جاتا۔ `Unit_Price`، `Age`، `ID` اور `Rating` جیسے کالمز کو غلطی سے جمع نہیں کیا جاتا۔
- **واضح حدود:** اس ایپ میں **کوئی انشورنس کلیم ML ماڈل شامل نہیں** اور **`.pbix` فائل ایڈیٹنگ نہیں کی جاتی**۔
- **AI صرف اجازت کے بعد:** ماڈیول 9 (`Image/PDF to Excel`) **Firebase AI Logic** استعمال کرتا ہے (کوئی API key درکار نہیں) اور صارف کی واضح اجازت کے بغیر کوئی ڈیٹا نہیں بھیجتا۔

### تمام 11 ماڈیولز
1. **ڈیٹا انٹری:** فیلڈز اور اصول بنائیں، فارم یا گرڈ میں انٹری کریں، ڈپلیکیٹ چیک کریں اور محفوظ کریں۔
2. **ڈیٹا کلیننگ:** XLSX/CSV امپورٹ، شیٹ اور ہیڈر کا انتخاب، پروفائلنگ، خالی سیلز/ڈپلیکیٹ/اسپیس/آؤٹ لائرز کی صفائی اور لاگ۔
3. **فارمیٹنگ:** تاریخ، نمبر، کرنسی (`Rs.`, `PKR`, `$`, `€`, `£`, `AED`) اور ٹیکسٹ فارمیٹ؛ کالم split/merge/rename اور ٹیمپلیٹ۔
4. **تجزیہ:** اعدادوشمار، گروپ بائی، پیوٹ، کوریلیشن، ماہانہ ٹرینڈ اور فارمولے کے ساتھ پیش گوئی۔
5. **ڈیش بورڈ:** متعدد KPIs، الگ الگ گراف، فلٹرز اور **لائیو Excel فارمولوں** کے ساتھ `.xlsx` ایکسپورٹ۔
6. **ٹیمپلیٹ فل:** `.xlsx` ٹیمپلیٹ میں ٹیبل اور `{{placeholders}}` پہچان کر فارمولے اور اسٹائل برقرار رکھتے ہوئے کاپی بھریں۔
7. **پاور بی آئی کٹ:** مقررہ ناموں والی CSV فائلیں، DAX measures، JSON تھیم اور بلڈ گائیڈ۔
8. **فائل اسٹوڈیو:** ڈیٹا، KPIs، اسٹیٹس اور چارٹس کو ٹک/اَن ٹک کر کے PDF، XLSX، DOCX (اردو سپورٹ کے ساتھ) اور CSV ایکسپورٹ۔
9. **تصویر/PDF سے ایکسل:** اجازت لے کر Gemini کے ذریعے ٹیبل نکالیں، مشتبہ سیلز درست کریں اور `.xlsx` ایکسپورٹ کریں۔
10. **پائتھن/R اسکرپٹس:** کمپیوٹر پر دوبارہ چلانے کے لیے `pandas`/`numpy` اور Base R اسکرپٹس کا ZIP۔
11. **آل اِن وَن:** امپورٹ سے لے کر مکمل **ڈیلیوری ZIP** اور `README_DELIVERY.md` تک ایک مکمل پائپ لائن۔

### ٹیسٹ اور APK بلڈ کرنے کا طریقہ
لوکل کمپیوٹر پر:
```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```
**GitHub Actions** میں:
1. ریپوزیٹری سیٹنگز میں **`GOOGLE_SERVICES_JSON`** نامی Secret شامل کریں۔
2. `Build Android APK` ورک فلو چلائیں۔
3. تیار APK **`AbbasiDataStudio-APK`** نامی artifact کے طور پر ڈاؤن لوڈ کریں۔
