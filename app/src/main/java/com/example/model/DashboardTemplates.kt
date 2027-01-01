package com.example.model

import com.example.workers.AnalysisWorker
import com.example.workers.GraphWorker
import com.example.workers.MlLabReport
import com.example.workers.StatisticsWorker
import com.example.workers.ValueParsers
import java.util.Locale
import kotlin.math.abs

/**
 * Six executive BI dashboard templates modeled on modern analytics layouts,
 * including an interactive Microsoft Power BI Studio theme with live slicers.
 * Colors are stored as ARGB hex strings so both Jetpack Compose UI and Android
 * PdfDocument Canvas render identical, cohesive themes.
 */
enum class DashboardTemplate(
    val id: String,
    val titleEn: String,
    val titleUr: String,
    val subtitleEn: String,
    val subtitleUr: String,
    val bestForEn: String,
    val bestForUr: String,
    val isDark: Boolean,
    val canvasHex: String,
    val cardHex: String,
    val cardBorderHex: String,
    val headerBgHex: String,
    val headerFgHex: String,
    val heroCardBgHex: String,
    val heroCardFgHex: String,
    val primaryHex: String,
    val secondaryHex: String,
    val tertiaryHex: String,
    val textPrimaryHex: String,
    val textSecondaryHex: String,
    val positiveHex: String,
    val negativeHex: String,
    val chartPaletteHex: List<String>
) {
    POWER_BI(
        id = "POWER_BI",
        titleEn = "Power BI Studio",
        titleUr = "پاور بی آئی اسٹوڈیو",
        subtitleEn = "Slicers, Gold Hero KPI & Teal Visuals",
        subtitleUr = "سلائسرز، گولڈ KPI اور ٹیل چارٹس",
        bestForEn = "Interactive BI & Cross-Filtering",
        bestForUr = "انٹرایکٹو BI اور فلٹرنگ",
        isDark = false,
        canvasHex = "#F3F2F1",
        cardHex = "#FFFFFF",
        cardBorderHex = "#E1DFDD",
        headerBgHex = "#252423",
        headerFgHex = "#FFFFFF",
        heroCardBgHex = "#F2C811",
        heroCardFgHex = "#201F1E",
        primaryHex = "#01B8AA",
        secondaryHex = "#374649",
        tertiaryHex = "#FD625E",
        textPrimaryHex = "#201F1E",
        textSecondaryHex = "#605E5C",
        positiveHex = "#107C10",
        negativeHex = "#D13438",
        chartPaletteHex = listOf("#01B8AA", "#374649", "#FD625E", "#F2C811", "#5F6B6D", "#8AD4EB")
    ),
    EXECUTIVE_EMERALD(
        id = "EXECUTIVE_EMERALD",
        titleEn = "Executive Emerald",
        titleUr = "ایگزیکٹو ایمرلڈ",
        subtitleEn = "Lime Hero KPI, Green Bars & Gauge",
        subtitleUr = "لائم ہیرو KPI، سبز بارز اور گیج",
        bestForEn = "Sales, Retail & E-Commerce",
        bestForUr = "سیلز، ریٹیل اور ای کامرس",
        isDark = false,
        canvasHex = "#F0F9F4",
        cardHex = "#FFFFFF",
        cardBorderHex = "#D1FAE5",
        headerBgHex = "#065F46",
        headerFgHex = "#FFFFFF",
        heroCardBgHex = "#E4F95D",
        heroCardFgHex = "#111827",
        primaryHex = "#16A34A",
        secondaryHex = "#0F766E",
        tertiaryHex = "#84CC16",
        textPrimaryHex = "#0F172A",
        textSecondaryHex = "#475569",
        positiveHex = "#16A34A",
        negativeHex = "#DC2626",
        chartPaletteHex = listOf("#16A34A", "#0EA5E9", "#84CC16", "#F59E0B", "#0F766E", "#64748B")
    ),
    MIDNIGHT_ANALYTICS(
        id = "MIDNIGHT_ANALYTICS",
        titleEn = "Midnight Analytics",
        titleUr = "مڈ نائٹ ڈارک BI",
        subtitleEn = "Dark Canvas, Glowing Curves & Rings",
        subtitleUr = "ڈارک تھیم، چمکدار گراف اور رنگز",
        bestForEn = "Finance, Growth & Presentations",
        bestForUr = "فنانس، گروتھ اور پریزنٹیشن",
        isDark = true,
        canvasHex = "#0B1120",
        cardHex = "#162032",
        cardBorderHex = "#24324B",
        headerBgHex = "#0F172A",
        headerFgHex = "#F8FAFC",
        heroCardBgHex = "#1E3A5F",
        heroCardFgHex = "#F8FAFC",
        primaryHex = "#22D3EE",
        secondaryHex = "#F59E0B",
        tertiaryHex = "#FB7185",
        textPrimaryHex = "#F1F5F9",
        textSecondaryHex = "#94A3B8",
        positiveHex = "#34D399",
        negativeHex = "#FB7185",
        chartPaletteHex = listOf("#22D3EE", "#F59E0B", "#FB7185", "#A78BFA", "#34D399", "#38BDF8")
    ),
    CLINICAL_AZURE(
        id = "CLINICAL_AZURE",
        titleEn = "Clinical Azure",
        titleUr = "کلینیکل ایژر",
        subtitleEn = "Clean Blue Cards, Ring KPIs & Bars",
        subtitleUr = "صاف نیلے کارڈز، رنگ KPIs اور بارز",
        bestForEn = "HR, Operations & Healthcare",
        bestForUr = "ایچ آر، آپریشنز اور ہیلتھ",
        isDark = false,
        canvasHex = "#EFF6FF",
        cardHex = "#FFFFFF",
        cardBorderHex = "#DBEAFE",
        headerBgHex = "#1D4ED8",
        headerFgHex = "#FFFFFF",
        heroCardBgHex = "#2563EB",
        heroCardFgHex = "#FFFFFF",
        primaryHex = "#2563EB",
        secondaryHex = "#F59E0B",
        tertiaryHex = "#06B6D4",
        textPrimaryHex = "#0F172A",
        textSecondaryHex = "#64748B",
        positiveHex = "#059669",
        negativeHex = "#E11D48",
        chartPaletteHex = listOf("#2563EB", "#F59E0B", "#06B6D4", "#8B5CF6", "#10B981", "#F43F5E")
    ),
    CORPORATE_NAVY(
        id = "CORPORATE_NAVY",
        titleEn = "Corporate Navy",
        titleUr = "کارپوریٹ نیوی",
        subtitleEn = "Boardroom Summary, Bars & Table",
        subtitleUr = "بورڈ روم خلاصہ، بارز اور ٹیبل",
        bestForEn = "Executive, Accounting & Audits",
        bestForUr = "اکاؤنٹنگ، آڈٹ اور ایگزیکٹو",
        isDark = false,
        canvasHex = "#F1F5F9",
        cardHex = "#FFFFFF",
        cardBorderHex = "#CBD5E1",
        headerBgHex = "#1E293B",
        headerFgHex = "#FFFFFF",
        heroCardBgHex = "#1E293B",
        heroCardFgHex = "#FFFFFF",
        primaryHex = "#1E3A5F",
        secondaryHex = "#D97706",
        tertiaryHex = "#0D9488",
        textPrimaryHex = "#0F172A",
        textSecondaryHex = "#475569",
        positiveHex = "#047857",
        negativeHex = "#B91C1C",
        chartPaletteHex = listOf("#1E3A5F", "#D97706", "#0D9488", "#475569", "#2563EB", "#94A3B8")
    ),
    GRADIENT_VIOLET(
        id = "GRADIENT_VIOLET",
        titleEn = "Modern Violet",
        titleUr = "ماڈرن وائلٹ",
        subtitleEn = "Gradient KPIs, Curves & Donut",
        subtitleUr = "گریڈیئنٹ KPIs، کروز اور ڈونٹ",
        bestForEn = "CRM, Marketing & Subscriptions",
        bestForUr = "CRM، مارکیٹنگ اور کسٹمر ڈیٹا",
        isDark = false,
        canvasHex = "#F5F3FF",
        cardHex = "#FFFFFF",
        cardBorderHex = "#E9D5FF",
        headerBgHex = "#4F46E5",
        headerFgHex = "#FFFFFF",
        heroCardBgHex = "#5B21B6",
        heroCardFgHex = "#FFFFFF",
        primaryHex = "#4F46E5",
        secondaryHex = "#0D9488",
        tertiaryHex = "#EC4899",
        textPrimaryHex = "#1E1B4B",
        textSecondaryHex = "#64748B",
        positiveHex = "#059669",
        negativeHex = "#DB2777",
        chartPaletteHex = listOf("#4F46E5", "#0D9488", "#EC4899", "#F59E0B", "#8B5CF6", "#06B6D4")
    ),
    DASHKIT_BLUE_GOLD(
        id = "DASHKIT_BLUE_GOLD",
        titleEn = "Dashkit Blue & Gold",
        titleUr = "ڈیش کٹ بلیو گولڈ",
        subtitleEn = "Crisp White Cards, Blue & Amber Bars",
        subtitleUr = "صاف سفید کارڈز، نیلے اور زرد بارز",
        bestForEn = "Invoices, Billing & Revenue",
        bestForUr = "انوائس، بلنگ اور آمدن",
        isDark = false,
        canvasHex = "#F4F7FB",
        cardHex = "#FFFFFF",
        cardBorderHex = "#E2E8F0",
        headerBgHex = "#2563EB",
        headerFgHex = "#FFFFFF",
        heroCardBgHex = "#EFF6FF",
        heroCardFgHex = "#1E3A8A",
        primaryHex = "#2563EB",
        secondaryHex = "#F59E0B",
        tertiaryHex = "#0EA5E9",
        textPrimaryHex = "#0F172A",
        textSecondaryHex = "#64748B",
        positiveHex = "#16A34A",
        negativeHex = "#DC2626",
        chartPaletteHex = listOf("#2563EB", "#F59E0B", "#0EA5E9", "#10B981", "#6366F1", "#F43F5E")
    ),
    TRADE_DESK_SLATE(
        id = "TRADE_DESK_SLATE",
        titleEn = "Trade Desk Slate",
        titleUr = "ٹریڈ ڈیسک سلیٹ",
        subtitleEn = "Steel Headers, Rings & Delta KPIs",
        subtitleUr = "اسٹیل ہیڈر اور پرفارمنس رنگز",
        bestForEn = "Team Goals, Ops & KPIs",
        bestForUr = "ٹیم اہداف اور کارکردگی",
        isDark = false,
        canvasHex = "#E8EDF2",
        cardHex = "#FFFFFF",
        cardBorderHex = "#CBD5E1",
        headerBgHex = "#516B84",
        headerFgHex = "#FFFFFF",
        heroCardBgHex = "#516B84",
        heroCardFgHex = "#FFFFFF",
        primaryHex = "#3B82C4",
        secondaryHex = "#22C55E",
        tertiaryHex = "#EF4444",
        textPrimaryHex = "#1E293B",
        textSecondaryHex = "#64748B",
        positiveHex = "#16A34A",
        negativeHex = "#DC2626",
        chartPaletteHex = listOf("#3B82C4", "#22C55E", "#64748B", "#F59E0B", "#EF4444", "#06B6D4")
    ),
    DARK_SALES_ORANGE(
        id = "DARK_SALES_ORANGE",
        titleEn = "Executive Dark Orange",
        titleUr = "ڈارک سیلز اورنج",
        subtitleEn = "Obsidian Canvas, Orange & Sky Charts",
        subtitleUr = "ڈارک کینوس، اورنج اور اسکائی چارٹس",
        bestForEn = "Global Sales & Regional Growth",
        bestForUr = "عالمی سیلز اور ریجنل گروتھ",
        isDark = true,
        canvasHex = "#0D1117",
        cardHex = "#161B22",
        cardBorderHex = "#30363D",
        headerBgHex = "#161B22",
        headerFgHex = "#F0F6FC",
        heroCardBgHex = "#FF7A00",
        heroCardFgHex = "#111827",
        primaryHex = "#FF7A00",
        secondaryHex = "#38BDF8",
        tertiaryHex = "#22C55E",
        textPrimaryHex = "#F0F6FC",
        textSecondaryHex = "#8B949E",
        positiveHex = "#3FB950",
        negativeHex = "#F85149",
        chartPaletteHex = listOf("#FF7A00", "#38BDF8", "#22C55E", "#A78BFA", "#FACC15", "#FB7185")
    ),
    HYBRID_ADS_DARK(
        id = "HYBRID_ADS_DARK",
        titleEn = "Ads Campaign Dark",
        titleUr = "ایڈز کیمپین ڈارک",
        subtitleEn = "Dark Carbon, Neon Green & Cobalt",
        subtitleUr = "کاربن ڈارک، سبز اور نیلے گراف",
        bestForEn = "Meta Ads, CTR, CPC & ROAS",
        bestForUr = "ڈیجیٹل ایڈز، CTR اور ROAS",
        isDark = true,
        canvasHex = "#131920",
        cardHex = "#1C242E",
        cardBorderHex = "#2D3947",
        headerBgHex = "#0F141A",
        headerFgHex = "#F8FAFC",
        heroCardBgHex = "#1F2937",
        heroCardFgHex = "#38BDF8",
        primaryHex = "#22C55E",
        secondaryHex = "#3B82F6",
        tertiaryHex = "#F59E0B",
        textPrimaryHex = "#F1F5F9",
        textSecondaryHex = "#94A3B8",
        positiveHex = "#22C55E",
        negativeHex = "#EF4444",
        chartPaletteHex = listOf("#22C55E", "#3B82F6", "#F59E0B", "#06B6D4", "#A78BFA", "#F43F5E")
    ),
    FINANCE_GOLD_DARK(
        id = "FINANCE_GOLD_DARK",
        titleEn = "Private Banking Gold",
        titleUr = "بینکنگ گولڈ ڈارک",
        subtitleEn = "Matte Charcoal & Bullion Gold KPIs",
        subtitleUr = "چارکول ڈارک اور گولڈن KPIs",
        bestForEn = "Banking, Crypto & Wealth",
        bestForUr = "بینکنگ، فنانس اور انویسٹمنٹ",
        isDark = true,
        canvasHex = "#121316",
        cardHex = "#1B1D22",
        cardBorderHex = "#2D3038",
        headerBgHex = "#1A1812",
        headerFgHex = "#FDE68A",
        heroCardBgHex = "#D4AF37",
        heroCardFgHex = "#111827",
        primaryHex = "#D4AF37",
        secondaryHex = "#10B981",
        tertiaryHex = "#94A3B8",
        textPrimaryHex = "#F9FAFB",
        textSecondaryHex = "#9CA3AF",
        positiveHex = "#34D399",
        negativeHex = "#F87171",
        chartPaletteHex = listOf("#D4AF37", "#10B981", "#60A5FA", "#F59E0B", "#A78BFA", "#94A3B8")
    ),
    ECOMMERCE_CORAL(
        id = "ECOMMERCE_CORAL",
        titleEn = "Retail Coral Studio",
        titleUr = "ریٹیل کورل اسٹوڈیو",
        subtitleEn = "Warm Blush Canvas & Coral Bars",
        subtitleUr = "وارم کورل اور اورنج چارٹس",
        bestForEn = "E-Commerce, Shopify & Orders",
        bestForUr = "ای کامرس، شاپنگ اور آرڈرز",
        isDark = false,
        canvasHex = "#FFF7F5",
        cardHex = "#FFFFFF",
        cardBorderHex = "#FECDD3",
        headerBgHex = "#BE123C",
        headerFgHex = "#FFFFFF",
        heroCardBgHex = "#FFE4E6",
        heroCardFgHex = "#881337",
        primaryHex = "#E11D48",
        secondaryHex = "#FB923C",
        tertiaryHex = "#0EA5E9",
        textPrimaryHex = "#1F2937",
        textSecondaryHex = "#6B7280",
        positiveHex = "#059669",
        negativeHex = "#DC2626",
        chartPaletteHex = listOf("#E11D48", "#FB923C", "#F59E0B", "#0EA5E9", "#8B5CF6", "#10B981")
    ),
    HEALTHCARE_MINT(
        id = "HEALTHCARE_MINT",
        titleEn = "Healthcare Mint BI",
        titleUr = "ہیلتھ کیئر منٹ BI",
        subtitleEn = "Calm Mint Surface & Deep Teal Charts",
        subtitleUr = "پرسکون منٹ اور گہرے ٹیل چارٹس",
        bestForEn = "Hospitals, Labs & Clinics",
        bestForUr = "ہسپتال، لیب اور کلینک ڈیٹا",
        isDark = false,
        canvasHex = "#F0FDFA",
        cardHex = "#FFFFFF",
        cardBorderHex = "#CCFBF1",
        headerBgHex = "#0F766E",
        headerFgHex = "#FFFFFF",
        heroCardBgHex = "#14B8A6",
        heroCardFgHex = "#FFFFFF",
        primaryHex = "#0D9488",
        secondaryHex = "#0284C7",
        tertiaryHex = "#6366F1",
        textPrimaryHex = "#134E4A",
        textSecondaryHex = "#5F7A77",
        positiveHex = "#059669",
        negativeHex = "#E11D48",
        chartPaletteHex = listOf("#0D9488", "#0284C7", "#14B8A6", "#F59E0B", "#6366F1", "#EC4899")
    ),
    LOGISTICS_AMBER(
        id = "LOGISTICS_AMBER",
        titleEn = "Logistics & Supply Amber",
        titleUr = "لاجسٹکس ایمبر",
        subtitleEn = "Warm Amber Accents & Fleet KPIs",
        subtitleUr = "سپلائی چین اور ایمبر KPIs",
        bestForEn = "Inventory, Fleet & Shipping",
        bestForUr = "انوینٹری، شپنگ اور سپلائی چین",
        isDark = false,
        canvasHex = "#FFFBEB",
        cardHex = "#FFFFFF",
        cardBorderHex = "#FDE68A",
        headerBgHex = "#92400E",
        headerFgHex = "#FFFFFF",
        heroCardBgHex = "#F59E0B",
        heroCardFgHex = "#1F2937",
        primaryHex = "#D97706",
        secondaryHex = "#0F766E",
        tertiaryHex = "#1D4ED8",
        textPrimaryHex = "#1F2937",
        textSecondaryHex = "#6B7280",
        positiveHex = "#047857",
        negativeHex = "#B91C1C",
        chartPaletteHex = listOf("#D97706", "#0F766E", "#1D4ED8", "#78350F", "#0EA5E9", "#EF4444")
    ),
    SAAS_INDIGO_DARK(
        id = "SAAS_INDIGO_DARK",
        titleEn = "SaaS Indigo Dark",
        titleUr = "ساس انڈیگو ڈارک",
        subtitleEn = "Deep Night Indigo & Mint Curves",
        subtitleUr = "نائٹ انڈیگو اور منٹ کروز",
        bestForEn = "MRR, Churn & App Growth",
        bestForUr = "ایپ گروتھ، صارفین اور MRR",
        isDark = true,
        canvasHex = "#111022",
        cardHex = "#1B1A33",
        cardBorderHex = "#2E2C54",
        headerBgHex = "#1E1B4B",
        headerFgHex = "#FFFFFF",
        heroCardBgHex = "#4F46E5",
        heroCardFgHex = "#FFFFFF",
        primaryHex = "#818CF8",
        secondaryHex = "#34D399",
        tertiaryHex = "#F472B6",
        textPrimaryHex = "#F1F5F9",
        textSecondaryHex = "#A5B4FC",
        positiveHex = "#34D399",
        negativeHex = "#FB7185",
        chartPaletteHex = listOf("#818CF8", "#34D399", "#F472B6", "#38BDF8", "#FBBF24", "#A78BFA")
    ),
    HR_STEEL_LIGHT(
        id = "HR_STEEL_LIGHT",
        titleEn = "Workforce Steel BI",
        titleUr = "ایچ آر اسٹیل BI",
        subtitleEn = "Executive Grey, Sky & Clear Tables",
        subtitleUr = "سلیٹ گرے اور صاف ٹیبلز",
        bestForEn = "HR, Payroll & Attendance",
        bestForUr = "ایچ آر، تنخواہیں اور حاضری",
        isDark = false,
        canvasHex = "#F4F6F8",
        cardHex = "#FFFFFF",
        cardBorderHex = "#D8DEE6",
        headerBgHex = "#334155",
        headerFgHex = "#FFFFFF",
        heroCardBgHex = "#0284C7",
        heroCardFgHex = "#FFFFFF",
        primaryHex = "#0284C7",
        secondaryHex = "#475569",
        tertiaryHex = "#0D9488",
        textPrimaryHex = "#0F172A",
        textSecondaryHex = "#64748B",
        positiveHex = "#059669",
        negativeHex = "#DC2626",
        chartPaletteHex = listOf("#0284C7", "#475569", "#0D9488", "#F59E0B", "#6366F1", "#EC4899")
    ),
    MARKETING_ROSE(
        id = "MARKETING_ROSE",
        titleEn = "Growth Marketing Rose",
        titleUr = "مارکیٹنگ روز",
        subtitleEn = "Bold Rose KPIs & Plum Curves",
        subtitleUr = "روز KPIs اور پلم کروز",
        bestForEn = "Social Media, Leads & Funnels",
        bestForUr = "سوشل میڈیا، لیڈز اور فنلز",
        isDark = false,
        canvasHex = "#FFF1F2",
        cardHex = "#FFFFFF",
        cardBorderHex = "#FECDD3",
        headerBgHex = "#9F1239",
        headerFgHex = "#FFFFFF",
        heroCardBgHex = "#E11D48",
        heroCardFgHex = "#FFFFFF",
        primaryHex = "#E11D48",
        secondaryHex = "#7C3AED",
        tertiaryHex = "#F59E0B",
        textPrimaryHex = "#1F2937",
        textSecondaryHex = "#6B7280",
        positiveHex = "#059669",
        negativeHex = "#BE123C",
        chartPaletteHex = listOf("#E11D48", "#7C3AED", "#F59E0B", "#0EA5E9", "#10B981", "#FB7185")
    ),
    EDUCATION_SKY(
        id = "EDUCATION_SKY",
        titleEn = "Academic Sky Report",
        titleUr = "تعلیمی اسکائی رپورٹ",
        subtitleEn = "Clean Ocean Blue & Warm Gold",
        subtitleUr = "اوشن بلیو اور گولڈ چارٹس",
        bestForEn = "Schools, Exams & Surveys",
        bestForUr = "اسکول، امتحانات اور سروے",
        isDark = false,
        canvasHex = "#F0F9FF",
        cardHex = "#FFFFFF",
        cardBorderHex = "#BAE6FD",
        headerBgHex = "#0369A1",
        headerFgHex = "#FFFFFF",
        heroCardBgHex = "#0284C7",
        heroCardFgHex = "#FFFFFF",
        primaryHex = "#0284C7",
        secondaryHex = "#F59E0B",
        tertiaryHex = "#10B981",
        textPrimaryHex = "#0C4A6E",
        textSecondaryHex = "#64748B",
        positiveHex = "#059669",
        negativeHex = "#DC2626",
        chartPaletteHex = listOf("#0284C7", "#F59E0B", "#10B981", "#6366F1", "#EC4899", "#0EA5E9")
    ),
    ENERGY_FOREST_DARK(
        id = "ENERGY_FOREST_DARK",
        titleEn = "Energy Forest Dark",
        titleUr = "انرجی فارسٹ ڈارک",
        subtitleEn = "Deep Forest & Electric Lime",
        subtitleUr = "گہرا سبز اور الیکٹرک لائم",
        bestForEn = "Energy, Agriculture & ESG",
        bestForUr = "توانائی، زراعت اور ESG",
        isDark = true,
        canvasHex = "#0B1A14",
        cardHex = "#122920",
        cardBorderHex = "#1F4234",
        headerBgHex = "#064E3B",
        headerFgHex = "#ECFDF5",
        heroCardBgHex = "#22C55E",
        heroCardFgHex = "#052E16",
        primaryHex = "#22C55E",
        secondaryHex = "#A3E635",
        tertiaryHex = "#38BDF8",
        textPrimaryHex = "#ECFDF5",
        textSecondaryHex = "#86EFAC",
        positiveHex = "#4ADE80",
        negativeHex = "#FB7185",
        chartPaletteHex = listOf("#22C55E", "#A3E635", "#38BDF8", "#FBBF24", "#10B981", "#2DD4BF")
    ),
    MINIMAL_PAPER(
        id = "MINIMAL_PAPER",
        titleEn = "Minimal Print White",
        titleUr = "منیمل پرنٹ وائٹ",
        subtitleEn = "Ultra-Clean Crisp Ink & Single Accent",
        subtitleUr = "نہایت صاف پرنٹ فرینڈلی ڈیزائن",
        bestForEn = "Formal PDFs & Board Packs",
        bestForUr = "رسمی PDFs اور بورڈ رپورٹس",
        isDark = false,
        canvasHex = "#FFFFFF",
        cardHex = "#FAFAFA",
        cardBorderHex = "#E5E7EB",
        headerBgHex = "#111827",
        headerFgHex = "#FFFFFF",
        heroCardBgHex = "#F3F4F6",
        heroCardFgHex = "#111827",
        primaryHex = "#2563EB",
        secondaryHex = "#374151",
        tertiaryHex = "#059669",
        textPrimaryHex = "#111827",
        textSecondaryHex = "#6B7280",
        positiveHex = "#059669",
        negativeHex = "#DC2626",
        chartPaletteHex = listOf("#111827", "#2563EB", "#6B7280", "#059669", "#D97706", "#DC2626")
    );

    companion object {
        fun fromNameOrNull(name: String?): DashboardTemplate? {
            if (name.isNullOrBlank() || name.equals("AUTO", ignoreCase = true)) return null
            return entries.firstOrNull { it.name.equals(name, ignoreCase = true) || it.id.equals(name, ignoreCase = true) }
        }
    }
}

data class SmartKpiCard(
    val title: String,
    val value: String,
    val subtitle: String,
    val badgeText: String = "",
    val isPositive: Boolean = true,
    val isHero: Boolean = false,
    val sparkline: List<Double> = emptyList(),
    val ringPercent: Float? = null
)

data class TemplateRecommendation(
    val template: DashboardTemplate,
    val reasonEn: String,
    val reasonUr: String
)

data class MetricDashboardSection(
    val column: String,
    val label: String,
    val total: Double,
    val average: Double,
    val min: Double,
    val max: Double,
    val count: Int,
    val trendChart: ChartSpec?,
    val barChart: ChartSpec?
)

data class DashboardSnapshot(
    val template: DashboardTemplate,
    val recommendation: TemplateRecommendation,
    val qualityScore: Int,
    val completenessPercent: Float,
    val totalRecords: Int,
    val totalColumns: Int,
    val primaryMetricLabel: String,
    val kpis: List<SmartKpiCard>,
    val trendChart: ChartSpec?,
    val barChart: ChartSpec?,
    val donutChart: ChartSpec?,
    val scatterChart: ChartSpec?,
    val leaderboard: List<RankedItem>,
    val leaderboardTitle: String,
    val tableColumns: List<String>,
    val tableRows: List<List<String>>,
    val availableMetrics: List<String> = emptyList(),
    val activeMetricColumn: String? = null,
    val slicerColumn: String? = null,
    val slicerValues: List<String> = emptyList(),
    val activeSlicerValue: String? = null,
    val unfilteredTotalRecords: Int = totalRecords,
    val selectedMetricSections: List<MetricDashboardSection> = emptyList()
)

object DashboardTemplateEngine {

    /**
     * Recommends the most appropriate visual dashboard template from the actual dataset.
     */
    fun recommendTemplate(
        frame: DataFrame,
        analysis: AnalysisSummary?,
        mlReport: MlLabReport? = null
    ): TemplateRecommendation {
        val domainLower = (analysis?.domain ?: ValueParsers.detectDomain(frame.columns)).lowercase(Locale.ROOT)
        val hasDate = analysis?.primaryDateColumn != null
        val numericCount = frame.columnTypes.values.count { it == ColumnType.NUMBER || it == ColumnType.CURRENCY }
        val colsLower = frame.columns.joinToString(" ").lowercase(Locale.ROOT)

        return when {
            listOf("sale", "retail", "commerce", "order", "store", "shop", "product").any { it in domainLower || it in colsLower } ->
                TemplateRecommendation(
                    DashboardTemplate.EXECUTIVE_EMERALD,
                    "Matched to sales/order metrics with hero revenue KPI and top category bars.",
                    "سیلز اور آرڈر ڈیٹا کے لیے بہترین: نمایاں ٹوٹل KPI اور کیٹیگری بارز کے ساتھ۔"
                )
            listOf("health", "hospital", "clinic", "patient", "hr", "employee", "staff", "attendance", "survey").any { it in domainLower || it in colsLower } ->
                TemplateRecommendation(
                    DashboardTemplate.CLINICAL_AZURE,
                    "Ideal for operational, HR, or healthcare datasets with ring KPIs and clear splits.",
                    "ایچ آر، ہیلتھ اور آپریشنز ڈیٹا کے لیے بہترین: رنگ پروگریس KPIs اور صاف تقسیم۔"
                )
            listOf("crm", "customer", "marketing", "campaign", "lead", "click", "subscription", "ticket").any { it in domainLower || it in colsLower } ->
                TemplateRecommendation(
                    DashboardTemplate.GRADIENT_VIOLET,
                    "Tailored for customer/marketing funnels with smooth curves and share ring.",
                    "کسٹمر اور مارکیٹنگ ڈیٹا کے لیے بہترین: ہموار ٹرینڈ گراف اور شیئر ڈونٹ کے ساتھ۔"
                )
            listOf("finance", "profit", "expense", "budget", "bank", "invoice", "ledger", "accounting").any { it in domainLower || it in colsLower } && hasDate ->
                TemplateRecommendation(
                    DashboardTemplate.MIDNIGHT_ANALYTICS,
                    "Optimized for time-series financial metrics and presentation-grade trends.",
                    "مالیاتی ٹائم سیریز اور پریزنٹیشن کے لیے بہترین: ڈارک تھیم اور چمکدار ٹرینڈز کے ساتھ۔"
                )
            hasDate && numericCount >= 3 && (mlReport?.correlations?.isNotEmpty() == true) ->
                TemplateRecommendation(
                    DashboardTemplate.MIDNIGHT_ANALYTICS,
                    "Multi-metric time-series dataset fits dark multi-chart BI analytics.",
                    "زیادہ عددی کالمز اور تاریخ کے ساتھ ڈارک BI ڈیش بورڈ سب سے بہتر لگے گا۔"
                )
            numericCount >= 2 ->
                TemplateRecommendation(
                    DashboardTemplate.POWER_BI,
                    "Multi-metric dataset ideal for Power BI Studio with live slicers and metric switching.",
                    "متعدد عددی کالمز کے لیے پاور بی آئی ڈیش بورڈ بہترین ہے: لائیو سلائسرز اور میٹرک سوئچر کے ساتھ۔"
                )
            else ->
                TemplateRecommendation(
                    DashboardTemplate.CORPORATE_NAVY,
                    "Clean boardroom executive layout suited for structured client reports.",
                    "کسی بھی کلائنٹ رپورٹ کے لیے صاف اور پروفیشنل کارپوریٹ لے آؤٹ۔"
                )
        }
    }

    /**
     * Resolves user's template choice (`AUTO` falls back to smart recommendation).
     */
    fun resolveTemplate(
        savedTemplateName: String?,
        frame: DataFrame,
        analysis: AnalysisSummary?,
        mlReport: MlLabReport? = null
    ): DashboardTemplate {
        return DashboardTemplate.fromNameOrNull(savedTemplateName)
            ?: recommendTemplate(frame, analysis, mlReport).template
    }

    /**
     * Builds a complete, accurate DashboardSnapshot strictly from the real processed dataset.
     * Supports optional Power BI-style live category cross-filtering and metric switching.
     * Never fabricates placeholder numbers or fake series.
     */
    fun buildSnapshot(
        frame: DataFrame,
        analysis: AnalysisSummary?,
        stats: List<ColumnStats>,
        charts: List<ChartSpec>,
        qualityScoreOverride: Int = 0,
        savedTemplateName: String? = null,
        mlReport: MlLabReport? = null,
        selectedMetricCol: String? = null,
        slicerFilterValue: String? = null,
        selectedMetrics: Set<String> = emptySet()
    ): DashboardSnapshot {
        val recommendation = recommendTemplate(frame, analysis, mlReport)
        val template = DashboardTemplate.fromNameOrNull(savedTemplateName) ?: recommendation.template

        val fullTypes = frame.columnTypes.ifEmpty { ValueParsers.inferColumnTypes(frame) }
        val availableMetrics = frame.columns.filter { col ->
            (fullTypes[col] == ColumnType.CURRENCY || fullTypes[col] == ColumnType.NUMBER) &&
                !ValueParsers.isIdentifierColumn(col)
        }

        // Find best categorical column for Power BI slicer pills (2..20 distinct non-blank values)
        val slicerColumn = pickSlicerColumn(frame, fullTypes, analysis?.primaryCategoryColumn)
        val slicerValues = slicerColumn?.let { extractDistinctSlicerValues(frame, it, 15) }.orEmpty()
        val effectiveSlicer = slicerFilterValue?.trim()?.takeIf { it.isNotEmpty() && slicerColumn != null }

        // Apply real cross-filter when a slicer pill is selected
        val activeFrame = if (effectiveSlicer != null && slicerColumn != null) {
            val sIdx = frame.columns.indexOf(slicerColumn)
            if (sIdx >= 0) {
                val filteredRows = frame.rows.filter { row ->
                    row.getOrNull(sIdx)?.trim().equals(effectiveSlicer, ignoreCase = true)
                }
                if (filteredRows.isNotEmpty()) {
                    frame.copy(rows = filteredRows)
                } else {
                    frame
                }
            } else {
                frame
            }
        } else {
            frame
        }
        val isFiltered = effectiveSlicer != null && activeFrame.rowCount != frame.rowCount
        val resolvedSlicerValue = if (isFiltered) effectiveSlicer else null

        val chosenMetric = selectedMetricCol
            ?.takeIf { it in availableMetrics }
            ?: analysis?.primaryNumericColumn?.takeIf { it in availableMetrics }
            ?: availableMetrics.firstOrNull()

        val metricSwitched = selectedMetricCol != null &&
            selectedMetricCol in availableMetrics &&
            selectedMetricCol != analysis?.primaryNumericColumn

        // Recompute real workers on the filtered slice so every KPI & chart matches accurately
        val activeAnalysis: AnalysisSummary?
        val activeStats: List<ColumnStats>
        val activeCharts: List<ChartSpec>
        if (isFiltered || activeFrame.rows.isNotEmpty() && (analysis == null || stats.isEmpty())) {
            val opts = WorkerOptions()
            activeAnalysis = AnalysisWorker.run(activeFrame, opts).analysis ?: analysis
            activeStats = StatisticsWorker.run(activeFrame, opts).stats.ifEmpty { stats }
            activeCharts = GraphWorker.run(activeFrame, opts).charts.ifEmpty { charts }
        } else {
            activeAnalysis = analysis
            activeStats = stats
            activeCharts = charts
        }

        val types = activeFrame.columnTypes.ifEmpty { fullTypes }
        val nonEmptyCells = activeFrame.rows.sumOf { row -> row.count { it.isNotBlank() } }
        val totalCells = (activeFrame.rowCount * activeFrame.colCount).coerceAtLeast(1)
        val completenessPct = ((nonEmptyCells.toFloat() / totalCells) * 100f).coerceIn(0f, 100f)
        val qualityScore = if (!isFiltered && qualityScoreOverride > 0) {
            qualityScoreOverride
        } else {
            ValueParsers.buildDataSummary(activeFrame).qualityScore
        }

        val primaryNum = chosenMetric
            ?: activeAnalysis?.primaryNumericColumn
            ?: activeFrame.columns.firstOrNull { types[it] == ColumnType.CURRENCY }
            ?: activeFrame.columns.firstOrNull { types[it] == ColumnType.NUMBER }
        val primaryStat = primaryNum?.let { col -> activeStats.firstOrNull { it.column == col } }
            ?: activeStats.firstOrNull()
        val primaryMetricLabel = primaryStat?.column?.let { ValueParsers.toTitleCase(it.replace('_', ' ')) }
            ?: primaryNum?.let { ValueParsers.toTitleCase(it.replace('_', ' ')) }
            ?: "Records"

        // Pick charts matching the chosen metric when possible; otherwise synthesize directly from real activeFrame rows
        val metricKey = primaryNum?.lowercase(Locale.ROOT)
        val trendChart = pickOrBuildTrendChart(activeFrame, activeAnalysis, activeCharts, primaryNum, metricKey, metricSwitched)
        val barChart = pickOrBuildBarChart(activeFrame, activeAnalysis, activeCharts, primaryNum, slicerColumn, resolvedSlicerValue, metricKey, metricSwitched)
        val donutChart = pickOrBuildDonutChart(activeCharts, barChart, metricKey, metricSwitched)
        val scatterChart = activeCharts.firstOrNull { it.type == ChartType.SCATTER && it.points.size >= 4 }

        val sparkPoints = trendChart?.points?.map { it.y }
            ?: primaryNum?.let { extractBucketedSparkline(activeFrame, it, 10) }
            ?: emptyList()

        val catCol = when {
            resolvedSlicerValue != null -> {
                // When filtering by e.g. Region=North, break down leaderboard by another category column if one exists
                activeFrame.columns.firstOrNull {
                    it != slicerColumn && types[it] == ColumnType.TEXT &&
                        activeFrame.rows.mapNotNull { r -> r.getOrNull(activeFrame.columns.indexOf(it))?.trim()?.takeIf(String::isNotEmpty) }
                            .distinct().size in 2..30
                } ?: activeAnalysis?.primaryCategoryColumn ?: slicerColumn
            }
            else -> activeAnalysis?.primaryCategoryColumn ?: slicerColumn
                ?: activeFrame.columns.firstOrNull { types[it] == ColumnType.TEXT }
        }

        val leaderboard: List<RankedItem> = if (catCol != null && primaryNum != null && (metricSwitched || resolvedSlicerValue != null)) {
            buildRealLeaderboard(activeFrame, catCol, primaryNum, 7)
        } else {
            catCol?.let { activeAnalysis?.topItemsByCategory?.get(it) }
                ?.take(7)
                ?: barChart?.let { ch ->
                    val total = ch.points.sumOf { it.y.coerceAtLeast(0.0) }.takeIf { it > 1e-9 } ?: 1.0
                    ch.points.take(7).map { RankedItem(it.label, it.y, (it.y / total) * 100.0) }
                }
                ?: emptyList()
        }

        val topItem = leaderboard.firstOrNull()
        val growthPct = primaryStat?.growthPercent
        val primaryIsNonSummable = primaryStat != null && ValueParsers.isNonSummableColumn(
            primaryStat.column,
            types[primaryStat.column] ?: ColumnType.NUMBER
        )

        val kpis = listOf(
            SmartKpiCard(
                title = when {
                    primaryStat == null -> "Total Records"
                    primaryIsNonSummable -> "Median $primaryMetricLabel".take(22)
                    else -> "Total $primaryMetricLabel".take(22)
                },
                value = when {
                    primaryStat == null -> activeFrame.rowCount.toString()
                    primaryIsNonSummable -> ValueParsers.formatCompact(primaryStat.median)
                    else -> ValueParsers.formatCompact(primaryStat.sum)
                },
                subtitle = if (primaryStat != null) "${primaryStat.count} valid values" else "${activeFrame.colCount} columns",
                badgeText = growthPct?.let { String.format(Locale.ROOT, "%+.1f%%", it) } ?: "",
                isPositive = (growthPct ?: 0.0) >= 0.0,
                isHero = true,
                sparkline = sparkPoints,
                ringPercent = if (primaryStat != null) completenessPct else 100f
            ),
            SmartKpiCard(
                title = if (primaryStat != null) "Average / Mean" else "Columns",
                value = primaryStat?.let { ValueParsers.formatCompact(it.mean) } ?: activeFrame.colCount.toString(),
                subtitle = primaryStat?.let { "Median ${ValueParsers.formatCompact(it.median)}" } ?: "Active fields",
                isPositive = true,
                sparkline = sparkPoints.drop(sparkPoints.size / 3),
                ringPercent = primaryStat?.let {
                    if (it.max > 0) ((it.mean / it.max) * 100.0).toFloat().coerceIn(5f, 100f) else null
                }
            ),
            SmartKpiCard(
                title = if (catCol != null) "Top ${ValueParsers.toTitleCase(catCol.replace('_', ' '))}".take(18) else "Top Entry",
                value = topItem?.label?.take(14) ?: "${activeFrame.rowCount}",
                subtitle = topItem?.let {
                    "${ValueParsers.formatCompact(it.value)} (${String.format(Locale.ROOT, "%.0f%%", it.sharePercent)})"
                } ?: "Dataset rows",
                isPositive = true,
                ringPercent = topItem?.sharePercent?.toFloat()?.coerceIn(2f, 100f)
            ),
            SmartKpiCard(
                title = "Data Quality",
                value = "$qualityScore/100",
                subtitle = "${String.format(Locale.ROOT, "%.0f%%", completenessPct)} filled",
                badgeText = when {
                    qualityScore >= 85 -> "Strong"
                    qualityScore >= 70 -> "Good"
                    else -> "Review"
                },
                isPositive = qualityScore >= 70,
                ringPercent = qualityScore.toFloat().coerceIn(0f, 100f)
            )
        )

        val tableCols: List<String>
        val tableRows: List<List<String>>
        if (leaderboard.isNotEmpty() && catCol != null) {
            tableCols = listOf(ValueParsers.toTitleCase(catCol.replace('_', ' ')), primaryMetricLabel, "Share")
            tableRows = leaderboard.take(8).map {
                listOf(
                    it.label.take(22),
                    ValueParsers.formatCompact(it.value),
                    String.format(Locale.ROOT, "%.1f%%", it.sharePercent)
                )
            }
        } else {
            val pickedCols = activeFrame.columns.take(4)
            tableCols = pickedCols.map { ValueParsers.toTitleCase(it.replace('_', ' ')).take(14) }
            tableRows = activeFrame.rows.take(8).map { r -> pickedCols.indices.map { idx -> r.getOrNull(idx).orEmpty().take(18) } }
        }

        val lbTitle = if (catCol != null) {
            "Top ${ValueParsers.toTitleCase(catCol.replace('_', ' '))}"
        } else "Top Breakdown"

        val multiCols = selectedMetrics
            .filter { it in availableMetrics }
            .ifEmpty { if (primaryNum != null && availableMetrics.size > 1) listOf(primaryNum) else emptyList() }
        val metricSections = if (multiCols.size >= 2) {
            multiCols.map { mCol ->
                val mIdx = activeFrame.columns.indexOf(mCol)
                var sum = 0.0
                var mn = Double.MAX_VALUE
                var mx = -Double.MAX_VALUE
                var cnt = 0
                if (mIdx >= 0) {
                    activeFrame.rows.forEach { row ->
                        val v = ValueParsers.parseNumber(row.getOrNull(mIdx).orEmpty())
                        if (v != null && v.isFinite()) {
                            sum += v
                            if (v < mn) mn = v
                            if (v > mx) mx = v
                            cnt++
                        }
                    }
                }
                val safeMin = if (cnt > 0) mn else 0.0
                val safeMax = if (cnt > 0) mx else 0.0
                val avg = if (cnt > 0) sum / cnt else 0.0
                val key = mCol.lowercase(Locale.ROOT)
                val mTrend = pickOrBuildTrendChart(activeFrame, activeAnalysis, activeCharts, mCol, key, true)
                val mBar = pickOrBuildBarChart(activeFrame, activeAnalysis, activeCharts, mCol, slicerColumn, resolvedSlicerValue, key, true)
                MetricDashboardSection(
                    column = mCol,
                    label = ValueParsers.toTitleCase(mCol.replace('_', ' ')),
                    total = sum,
                    average = avg,
                    min = safeMin,
                    max = safeMax,
                    count = cnt,
                    trendChart = mTrend,
                    barChart = mBar
                )
            }
        } else {
            emptyList()
        }

        return DashboardSnapshot(
            template = template,
            recommendation = recommendation,
            qualityScore = qualityScore,
            completenessPercent = completenessPct,
            totalRecords = activeFrame.rowCount,
            totalColumns = activeFrame.colCount,
            primaryMetricLabel = primaryMetricLabel,
            kpis = kpis,
            trendChart = trendChart,
            barChart = barChart,
            donutChart = donutChart,
            scatterChart = scatterChart,
            leaderboard = leaderboard,
            leaderboardTitle = lbTitle,
            tableColumns = tableCols,
            tableRows = tableRows,
            availableMetrics = availableMetrics,
            activeMetricColumn = primaryNum,
            slicerColumn = slicerColumn,
            slicerValues = slicerValues,
            activeSlicerValue = resolvedSlicerValue,
            unfilteredTotalRecords = frame.rowCount,
            selectedMetricSections = metricSections
        )
    }

    private fun pickSlicerColumn(
        frame: DataFrame,
        types: Map<String, ColumnType>,
        preferredCategory: String?
    ): String? {
        if (frame.rows.size < 2) return null
        fun distinctCount(col: String): Int {
            val idx = frame.columns.indexOf(col)
            if (idx < 0) return 0
            return frame.rows.asSequence()
                .mapNotNull { it.getOrNull(idx)?.trim()?.takeIf(String::isNotEmpty) }
                .distinct()
                .take(35)
                .count()
        }
        if (preferredCategory != null && preferredCategory in frame.columns) {
            val cnt = distinctCount(preferredCategory)
            if (cnt in 2..24) return preferredCategory
        }
        return frame.columns.firstOrNull { col ->
            val t = types[col]
            (t == ColumnType.TEXT || t == null) && distinctCount(col) in 2..20
        }
    }

    private fun extractDistinctSlicerValues(frame: DataFrame, col: String, limit: Int): List<String> {
        val idx = frame.columns.indexOf(col)
        if (idx < 0) return emptyList()
        val counts = LinkedHashMap<String, Int>()
        frame.rows.forEach { row ->
            val v = row.getOrNull(idx)?.trim().orEmpty()
            if (v.isNotEmpty() && v.length <= 28) {
                counts[v] = (counts[v] ?: 0) + 1
            }
        }
        return counts.entries
            .sortedByDescending { it.value }
            .take(limit)
            .map { it.key }
    }

    private fun buildRealLeaderboard(
        frame: DataFrame,
        catCol: String,
        numCol: String,
        limit: Int
    ): List<RankedItem> {
        val cIdx = frame.columns.indexOf(catCol)
        val nIdx = frame.columns.indexOf(numCol)
        if (cIdx < 0 || nIdx < 0) return emptyList()
        val sums = LinkedHashMap<String, Double>()
        frame.rows.forEach { row ->
            val cat = row.getOrNull(cIdx)?.trim().orEmpty().ifEmpty { "Other" }
            val num = ValueParsers.parseNumber(row.getOrNull(nIdx).orEmpty()) ?: 0.0
            sums[cat] = (sums[cat] ?: 0.0) + num
        }
        val total = sums.values.sumOf { it.coerceAtLeast(0.0) }.takeIf { it > 1e-9 } ?: 1.0
        return sums.entries
            .sortedByDescending { it.value }
            .take(limit)
            .map { RankedItem(it.key, it.value, (it.value.coerceAtLeast(0.0) / total) * 100.0) }
    }

    private fun pickOrBuildTrendChart(
        frame: DataFrame,
        analysis: AnalysisSummary?,
        charts: List<ChartSpec>,
        numCol: String?,
        metricKey: String?,
        metricSwitched: Boolean
    ): ChartSpec? {
        if (!metricSwitched) {
            charts.firstOrNull { it.type == ChartType.LINE && it.points.size >= 2 }?.let { return it }
        }
        if (metricKey != null) {
            charts.firstOrNull {
                it.type == ChartType.LINE && it.points.size >= 2 &&
                    (it.yLabel.lowercase(Locale.ROOT).contains(metricKey) || it.title.lowercase(Locale.ROOT).contains(metricKey))
            }?.let { return it }
        }
        val dateCol = analysis?.primaryDateColumn
        if (dateCol != null && numCol != null) {
            val dIdx = frame.columns.indexOf(dateCol)
            val nIdx = frame.columns.indexOf(numCol)
            if (dIdx >= 0 && nIdx >= 0) {
                val grouped = sortedMapOf<String, Double>()
                frame.rows.forEach { row ->
                    val d = row.getOrNull(dIdx)?.trim().orEmpty()
                    val v = ValueParsers.parseNumber(row.getOrNull(nIdx).orEmpty())
                    if (d.isNotEmpty() && v != null) {
                        grouped[d] = (grouped[d] ?: 0.0) + v
                    }
                }
                if (grouped.size >= 2) {
                    val niceMetric = ValueParsers.toTitleCase(numCol.replace('_', ' '))
                    val niceDate = ValueParsers.toTitleCase(dateCol.replace('_', ' '))
                    return ChartSpec(
                        id = "pbi_trend_${numCol}",
                        title = "$niceMetric Over Time",
                        type = ChartType.LINE,
                        xLabel = niceDate,
                        yLabel = niceMetric,
                        points = grouped.entries.take(18).mapIndexed { idx, entry ->
                            ChartPoint(label = entry.key, x = idx.toDouble(), y = entry.value)
                        }
                    )
                }
            }
        }
        return charts.firstOrNull { it.type == ChartType.LINE && it.points.size >= 2 }
    }

    private fun pickOrBuildBarChart(
        frame: DataFrame,
        analysis: AnalysisSummary?,
        charts: List<ChartSpec>,
        numCol: String?,
        slicerCol: String?,
        activeSlicerValue: String?,
        metricKey: String?,
        metricSwitched: Boolean
    ): ChartSpec? {
        if (!metricSwitched && activeSlicerValue == null) {
            charts.firstOrNull { it.type == ChartType.BAR && it.points.isNotEmpty() }?.let { return it }
        }
        if (metricKey != null && activeSlicerValue == null) {
            charts.firstOrNull {
                it.type == ChartType.BAR && it.points.isNotEmpty() &&
                    (it.yLabel.lowercase(Locale.ROOT).contains(metricKey) || it.title.lowercase(Locale.ROOT).contains(metricKey))
            }?.let { return it }
        }
        val catCol = when {
            activeSlicerValue != null -> frame.columns.firstOrNull {
                it != slicerCol && frame.columnTypes[it] == ColumnType.TEXT
            } ?: analysis?.primaryCategoryColumn ?: slicerCol
            else -> analysis?.primaryCategoryColumn ?: slicerCol
        }
        if (catCol != null && numCol != null) {
            val ranked = buildRealLeaderboard(frame, catCol, numCol, 8)
            if (ranked.isNotEmpty()) {
                val niceMetric = ValueParsers.toTitleCase(numCol.replace('_', ' '))
                val niceCat = ValueParsers.toTitleCase(catCol.replace('_', ' '))
                return ChartSpec(
                    id = "pbi_bar_${catCol}_${numCol}",
                    title = "$niceMetric by $niceCat",
                    type = ChartType.BAR,
                    xLabel = niceCat,
                    yLabel = niceMetric,
                    points = ranked.mapIndexed { idx, item ->
                        ChartPoint(label = item.label, x = idx.toDouble(), y = item.value)
                    }
                )
            }
        }
        return charts.firstOrNull { it.type == ChartType.BAR && it.points.isNotEmpty() }
    }

    private fun pickOrBuildDonutChart(
        charts: List<ChartSpec>,
        barChart: ChartSpec?,
        metricKey: String?,
        metricSwitched: Boolean
    ): ChartSpec? {
        if (!metricSwitched) {
            charts.firstOrNull { it.type == ChartType.PIE && it.points.size >= 2 }?.let { return it }
        }
        if (metricKey != null) {
            charts.firstOrNull {
                it.type == ChartType.PIE && it.points.size >= 2 &&
                    it.title.lowercase(Locale.ROOT).contains(metricKey)
            }?.let { return it }
        }
        return barChart?.takeIf { it.points.size >= 2 }?.copy(
            id = "pbi_donut_${barChart.id}",
            title = "${barChart.yLabel} Share",
            type = ChartType.PIE,
            points = barChart.points.take(6)
        ) ?: charts.firstOrNull { it.type == ChartType.PIE && it.points.size >= 2 }
    }

    private fun extractBucketedSparkline(frame: DataFrame, colName: String, maxBuckets: Int): List<Double> {
        val cIdx = frame.columns.indexOf(colName)
        if (cIdx < 0 || frame.rows.isEmpty()) return emptyList()
        val vals = frame.rows.mapNotNull { ValueParsers.parseNumber(it.getOrNull(cIdx).orEmpty()) }
        if (vals.size < 3) return vals
        if (vals.size <= maxBuckets) return vals
        val bucketSize = (vals.size.toDouble() / maxBuckets).coerceAtLeast(1.0)
        return (0 until maxBuckets).mapNotNull { b ->
            val start = (b * bucketSize).toInt().coerceIn(0, vals.lastIndex)
            val end = (((b + 1) * bucketSize).toInt()).coerceIn(start + 1, vals.size)
            val slice = vals.subList(start, end)
            if (slice.isEmpty()) null else slice.average()
        }
    }

    fun formatSignedDelta(value: Double): String {
        val safe = if (abs(value) < 0.05) 0.0 else value
        return String.format(Locale.ROOT, "%+.1f%%", safe)
    }
}
