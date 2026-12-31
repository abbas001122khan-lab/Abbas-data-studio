package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.TextSnippet
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.ErrorLogEntity
import com.example.data.PromptEntity
import com.example.model.ActiveAiProvider
import com.example.model.AiProviderMode
import com.example.model.AppSettings
import com.example.ui.components.DeveloperFooter
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioHeroCard
import com.example.ui.theme.StudioTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    testingProvider: ActiveAiProvider?,
    testMessages: Map<ActiveAiProvider, String>,
    prompts: List<PromptEntity>,
    errorLogs: List<ErrorLogEntity>,
    memoryCount: Int,
    onSetDarkMode: (Boolean) -> Unit,
    onSetLanguage: (String) -> Unit,
    onSetFontScale: (Float) -> Unit = {},
    onSetAiMode: (AiProviderMode) -> Unit,
    onSetAutoFallback: (Boolean) -> Unit,
    onUpdateKey: (ActiveAiProvider, String) -> Unit,
    onTestConnection: (ActiveAiProvider) -> Unit,
    onOpenAiAssistant: () -> Unit,
    onUpdateMyName: (String) -> Unit,
    onUpdateLogoUri: (String) -> Unit,
    onUpdatePictureUri: (String) -> Unit,
    onResetMemory: () -> Unit,
    onSavePrompt: (String, String, String, String) -> Unit,
    onDeletePrompt: (String) -> Unit,
    onClearErrorLogs: () -> Unit
) {
    val strings = StudioTheme.strings
    val isUrdu = strings.language.code == "ur"
    val context = LocalContext.current

    var showPromptsDialog by remember { mutableStateOf(false) }
    var showErrorLogsDialog by remember { mutableStateOf(false) }
    var expandAdvancedKeys by remember { mutableStateOf(false) }
    var expandedGuideId by remember { mutableStateOf<String?>(null) }

    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            onUpdateLogoUri(uri.toString())
        }
    }
    val picturePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            onUpdatePictureUri(uri.toString())
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(text = strings.settingsTitle, style = MaterialTheme.typography.headlineMedium)
        }

        // HERO: Built-in Gemini AI (Unified Hero Card)
        item {
            StudioHeroCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            if (isUrdu) "بلٹ اِن Gemini AI" else "Built-in Gemini AI",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = StudioTheme.colors.successContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = StudioTheme.colors.success,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                if (isUrdu) "مفت اور فعال" else "FREE • READY",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = StudioTheme.colors.success
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (isUrdu) {
                        "یہ AI بالکل مفت ہے — نہ API Key، نہ کریڈٹ کارڈ، نہ جی میل پاسورڈ چاہیے! انٹرنیٹ نہ ہو تب بھی تمام 9 ڈیٹا ورکرز اور مشین لرننگ لیب (Correlations، Regression، K-Means) 100% مفت اور آف لائن کام کرتے ہیں۔"
                    } else {
                        "100% free built-in mode — no API key, no credit card, and no Gmail password needed. Even offline, all 9 data workers and the ML Lab (Correlations, Regression, K-Means) run free inside the app."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onOpenAiAssistant,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isUrdu) "AI کھولیں" else "Open AI", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onTestConnection(ActiveAiProvider.GEMINI) },
                        enabled = testingProvider != ActiveAiProvider.GEMINI,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.primary
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        if (testingProvider == ActiveAiProvider.GEMINI) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(if (isUrdu) "چیک کریں" else "Test AI", maxLines = 1, fontWeight = FontWeight.SemiBold)
                    }
                }
                testMessages[ActiveAiProvider.GEMINI]?.let { msg ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (settings.geminiConnected) StudioTheme.colors.success else MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        // Autonomous In-App AI Data Scientist Capabilities (everything runs inside the app!)
        item {
            StudioCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        if (isUrdu) "اندرونی AI ڈیٹا سائنٹسٹ (خودکار مرمت)" else "In-App AI Data Scientist",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (isUrdu) {
                        "یہ ایپ آپ کو کسی دوسری ویب سائٹ پر نہیں بھیجتا۔ ہر فائل ایپ کے اندر ہی مکمل پڑھی، سمجھی اور درست کی جاتی ہے:"
                    } else {
                        "Everything happens automatically right inside this app — never sending you out to another website:"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                val features = if (isUrdu) {
                    listOf(
                        "ہجے اور ناموں کا فرق خود درست کرتا ہے (مثلاً lhr سے Lahore)",
                        "خالی سیلز اور غلط نمبرز (جیسے 1,2OO) خود پہچان کر ٹھیک کرتا ہے",
                        "ڈپلیکیٹ قطاریں، خالی کالم اور غیر معمولی منفی قدریں صاف کرتا ہے",
                        "آؤٹ لائیر قدروں کی نشاندہی اور درستگی کرتا ہے",
                        "ریویو اسکرین پر اردو/انگریزی حکم لکھ کر پوری فائل فوری تبدیل کر سکتے ہیں"
                    )
                } else {
                    listOf(
                        "Merges spelling & abbreviation variants automatically (e.g. lhr to Lahore)",
                        "Repairs malformed/typo numbers and imputes missing cells smartly",
                        "Removes duplicate rows, blank columns & impossible negative values",
                        "Detects statistical outliers and recalculates all charts & KPIs live",
                        "Accepts Urdu/English fix commands directly inside Review & Assistant"
                    )
                }
                features.forEach { line ->
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(vertical = 3.dp)
                    ) {
                        Icon(
                            Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = StudioTheme.colors.success,
                            modifier = Modifier.size(16.dp).padding(top = 2.dp)
                        )
                        Text(line, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        // Guided Section: Complete Step-by-Step App Guide & Troubleshooting (English & Urdu)
        item {
            val guideTopics = remember(isUrdu) {
                if (isUrdu) {
                    listOf(
                        Triple(
                            "guide_steps",
                            "1. ایپ کیسے چلتا ہے؟ (7 خودکار مراحل)",
                            "Home اسکرین پر 'New Project' دبائیں اور فائل (CSV/Excel/Word/PDF) اپ لوڈ کریں۔ ایپ خودکار 7 مراحل چلاتا ہے:\n• 1. فائل اپ لوڈ (اصلی فائل محفوظ رہتی ہے، کبھی تبدیل نہیں ہوتی)\n• 2. صفائی (ڈپلیکیٹ، خالی جگہ، فارمولا ایررز، ہجے)\n• 3. فارمیٹنگ (تاریخیں، قیمتیں اور کالم ٹائپس)\n• 4. تجزیہ اور شماریات (Statistics ورکر لازمی آن رہتا ہے)\n• 5. سمری (صرف درست اعداد پر مبنی خلاصہ)\n• 6. ڈیش بورڈ (KPIs اور چارٹس)\n• 7. فائنل فائلیں (PDF / Excel / Word / CSV)"
                        ),
                        Triple(
                            "guide_scientist",
                            "2. AI ڈیٹا سائنٹسٹ اور اسسٹنٹ سے کام کیسے لیں؟",
                            "• ڈیٹا سائنٹسٹ ایپ کے اندر موجود ہے اور خودکار صفائی، ہجے درستگی، ڈپلیکیٹس اور غلط نمبروں کی اصلاح کرتا ہے۔\n• Review اسکرین یا AI Assistant میں سادہ اردو یا انگریزی حکم لکھیں، مثلاً: \"lhr کو Lahore کر دیں\" یا \"خالی سیلز چیک کریں\"۔\n• ہر تبدیلی کا Undo / Revert بٹن موجود ہے۔\n• نوٹ: فرضی ML ماڈل بند (OFF) رکھا گیا ہے تاکہ رپورٹ میں کوئی غلط دعویٰ شامل نہ ہو۔"
                        ),
                        Triple(
                            "guide_errors",
                            "3. Excel فارمولا ایررز اور خالی سیلز کیسے ٹھیک ہوتے ہیں؟",
                            "• #ERROR!، #REF!، #DIV/0!، #VALUE!، #NAME?، #N/A، #SPILL!، #CALC!، Err:5xx اور NaN کو صاف کر کے خالی رکھا جاتا ہے — کبھی فرضی 0 نہیں ڈالا جاتا۔\n• صرف وہی خالی سیلز پُر ہوتے ہیں جن کا پکا حساب ڈیٹا میں موجود ہو (مثلاً Total = Qty × Price، Profit = Revenue − Cost)۔\n• اگر شک ہو تو ایپ اندازہ نہیں لگاتا بلکہ آپ سے پوچھتا ہے (Fill Median / Fill Mode / Clear Errors بٹن)۔"
                        ),
                        Triple(
                            "guide_dashboard",
                            "4. ڈیش بورڈ اور ٹیمپلیٹ امیج اپ لوڈ",
                            "• ڈیش بورڈ خودکار تجزیہ شدہ حقیقی ڈیٹا لوڈ کرتا ہے۔\n• 'Upload Template Image' دبائیں اور اپنی پسند کا ڈیش بورڈ اسکرین شاٹ منتخب کریں۔\n• ایپ پہلے لوکل طور پر 20 کوڈ شدہ ٹیمپلیٹس سے میچ کرتا ہے۔ اگر میچ کمزور ہو تو Gemini AI بہتر لے آؤٹ منتخب کر کے حقیقی ڈیٹا بھرتا ہے۔"
                        ),
                        Triple(
                            "guide_export",
                            "5. فائنل فائلیں کیسے بنائیں؟ (PDF / Excel / Word / CSV)",
                            "• Final Files اسکرین پر 3 چیک باکس موجود ہیں: Analyzed Data، Summary، Dashboard۔\n• ایک کلک پری سیٹس: All 3 (تینوں)، Only Data (صرف ڈیٹا)، Only Dashboard (صرف ڈیش بورڈ)، Only Summary (صرف سمری)۔\n• فارمیٹ منتخب کریں (PDF، Excel، Word، CSV) اور Generate دبائیں۔\n• نوٹ: CSV ہمیشہ ڈیٹا ٹیبل محفوظ کرتا ہے۔ صرف ڈیش بورڈ یا سمری کے لیے PDF/Excel/Word منتخب کریں۔"
                        ),
                        Triple(
                            "guide_accuracy",
                            "6. Accuracy Audit Gate (فائل 'Not Final' کیوں دکھاتی ہے؟)",
                            "• ایپ تمام نمبرز کوڈ سے دو مختلف طریقوں (BigDecimal + Kahan) سے چیک کرتا ہے۔\n• شروع کی قطاریں، آخری قطاریں، حذف شدہ قطاریں اور سمری کا ہر عدد میچ کیا جاتا ہے۔\n• اگر کوئی عدد یا CSV قطار میچ نہ ہو تو ایپ حفاظت کے لیے فائل کو Final مارک نہیں کرتا۔ کارڈ میں لکھا مسئلہ دیکھ کر درست کریں۔"
                        ),
                        Triple(
                            "guide_fiverr",
                            "7. Fiverr آرڈر ($20–$50) ڈیلیوری چیک لسٹ",
                            "• White-Label Clean آن رکھیں تاکہ ایپ یا AI کا کوئی نام نہ آئے۔\n• Excel میں Cleaned Data + Pivot Summary + Statistics شامل کریں۔\n• PDF میں صاف ڈیش بورڈ + تصدیق شدہ سمری بھیجیں۔\n• ہمیشہ Verify کریں کہ Accuracy کارڈ 'Accuracy Verified — Final' (سبز) دکھا رہا ہو۔\n• کلائنٹ کی اصلی فائل الگ بیک اپ رکھیں (Original File کارڈ سے)۔"
                        ),
                        Triple(
                            "guide_faq",
                            "8. عام مسائل اور حل (Troubleshooting)",
                            "• انٹرنیٹ بند ہو؟ فکر نہ کریں: صفائی، فارمیٹنگ، شماریات، چارٹس، پرابلم فکسر اور PDF/Excel ایکسپورٹ سب آف لائن چلتے ہیں۔\n• بڑی فائل (10,000+ قطاریں)؟ ایپ اسٹریمنگ PDF اور تیز CSV/Excel استعمال کرتا ہے تاکہ ایک بھی قطار ضائع نہ ہو۔\n• کیا API Key لازمی ہے؟ نہیں! بلٹ اِن Gemini اور تمام لوکل انجن بغیر کسی کی کے کام کرتے ہیں۔\n• کوئی تبدیلی پسند نہ آئے؟ Review اسکرین پر اس تبدیلی کا ٹِک ہٹا دیں۔"
                        )
                    )
                } else {
                    listOf(
                        Triple(
                            "guide_steps",
                            "1. How the App Works (7 Automatic Steps)",
                            "Tap 'New Project' on Home and upload your CSV, Excel, Word, or PDF file. The app runs 7 automatic steps:\n• 1. Upload file (your original file is locked and never edited)\n• 2. Cleaning (duplicates, blanks, formula errors, spelling)\n• 3. Formatting (dates, prices, and column types)\n• 4. Analysis & Statistics (Statistics worker is always required ON)\n• 5. Summary (narrative verified against code-calculated numbers)\n• 6. Dashboard (KPIs, charts, and template layout)\n• 7. Final Files (PDF / Excel / Word / CSV)"
                        ),
                        Triple(
                            "guide_scientist",
                            "2. Using the Data Scientist & AI Assistant",
                            "• The autonomous AI Data Scientist is built right into the app and inspects headers, typos, duplicates, outliers, and bad numbers.\n• Use Review or AI Assistant to run plain English or Urdu commands (e.g., \"Standardize lhr to Lahore\").\n• Every change can be undone/reverted individually.\n• Note: The over-claiming ML Lab stays OFF by default so reports stay accurate and honest."
                        ),
                        Triple(
                            "guide_errors",
                            "3. How Excel Formula Errors & Blanks Are Fixed",
                            "• #ERROR!, #REF!, #DIV/0!, #VALUE!, #NAME?, #N/A, #SPILL!, #CALC!, Err:5xx, and NaN are cleared without inserting fake zeros.\n• Blanks are filled automatically ONLY when provable from verified math (e.g., Total = Qty × Price, Profit = Revenue − Cost) or consistent lookups.\n• Uncertain blanks ask for your approval via Fill Median, Fill Mode, or Clear Errors."
                        ),
                        Triple(
                            "guide_dashboard",
                            "4. Dashboard & Template Image Matching",
                            "• The Dashboard automatically loads your analyzed real data.\n• Tap 'Upload Template Image' to pick any dashboard screenshot.\n• The app matches it locally across 20 coded templates first, and calls Gemini AI if confidence is low — filling only real analyzed results."
                        ),
                        Triple(
                            "guide_export",
                            "5. Exporting Final Files (PDF / Excel / Word / CSV)",
                            "• On Final Files, use the 3 checkboxes: Analyzed Data, Summary (by Gemini), and Dashboard.\n• One-tap presets: All 3, Only Data, Only Dashboard, and Only Summary.\n• Pick PDF, Excel, Word, or CSV and tap Generate Selected Files.\n• Note: CSV always exports tabular rows — pick PDF, Excel, or Word for Dashboard-only or Summary-only files."
                        ),
                        Triple(
                            "guide_accuracy",
                            "6. Accuracy Audit Gate (Why 'Not Final' Appears)",
                            "• All numbers are calculated in code and checked by two independent methods (exact BigDecimal forward sum and Kahan reverse sum).\n• Source vs. result rows, removed rows, every number in the summary, and exported CSV rows are reconciled.\n• If any check fails, the project is NOT marked Final until the flagged issue is resolved."
                        ),
                        Triple(
                            "guide_fiverr",
                            "7. Fiverr Delivery Checklist ($20–$50 Gigs)",
                            "• Keep White-Label Clean ON so zero app or AI branding appears in client files.\n• Deliver Excel (Cleaned Data + Pivot Summary + Statistics) and PDF (Dashboard + verified Summary).\n• Confirm the green 'Accuracy Verified — Final' badge before sending.\n• Keep the untouched Original File backup handy from the Final Files screen."
                        ),
                        Triple(
                            "guide_faq",
                            "8. Troubleshooting & FAQ",
                            "• Offline? Cleaning, formatting, statistics, Problem Fixer, charts, and PDF/Excel/Word/CSV exports all work offline.\n• Large files (10,000+ rows)? Streaming PDF and optimized CSV/Excel writers preserve 100% of rows.\n• Need an API key? No — built-in Gemini and local algorithms work without keys.\n• Dislike a change? Untick or revert it directly inside Review."
                        )
                    )
                }
            }

            StudioCard(modifier = Modifier.testTag("settings_guide_section")) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Outlined.MenuBook,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (isUrdu) "مکمل گائیڈ — ایپ کیسے استعمال کریں" else "Guided Help — How to Use the App",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            if (isUrdu) "کسی بھی مرحلے پر پریشانی ہو تو نیچے دیے گئے عنوان کھولیں" else "Tap any topic below whenever you need step-by-step help",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    guideTopics.forEach { (id, title, body) ->
                        val isOpen = expandedGuideId == id
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isOpen) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            },
                            border = BorderStroke(
                                1.dp,
                                if (isOpen) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { expandedGuideId = if (isOpen) null else id }
                                .testTag(id)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.HelpOutline,
                                            contentDescription = null,
                                            tint = if (isOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            title,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Icon(
                                        if (isOpen) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                AnimatedVisibility(visible = isOpen) {
                                    Column {
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            body,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Default AI Mode & Auto-Fallback
        item {
            StudioCard {
                Text(if (isUrdu) "مفت AI موڈ منتخب کریں" else "Default Free AI Mode", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                listOf(AiProviderMode.AUTO, AiProviderMode.GEMINI, AiProviderMode.NONE).forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSetAiMode(mode) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = settings.aiProviderMode == mode, onClick = { onSetAiMode(mode) })
                        Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.autoFallbackToggle, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = settings.autoFallback, onCheckedChange = onSetAutoFallback)
                }
            }
        }

        // Collapsible Multi-Provider API Keys Hub (Ready for buyers: OpenAI / Claude / DeepSeek / Custom Gemini)
        item {
            StudioCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expandAdvancedKeys = !expandAdvancedKeys }
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.Key, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column {
                            Text(
                                if (isUrdu) "ملٹی AI API Keys (خریدنے والوں کے لیے تیار)" else "Multi-AI API Keys (BYO / Buyer Ready)",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                if (isUrdu) "OpenAI / ChatGPT • Claude • DeepSeek • Custom Gemini" else "OpenAI / ChatGPT • Claude • DeepSeek • Custom Gemini",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Icon(
                        if (expandAdvancedKeys) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = null
                    )
                }
                AnimatedVisibility(visible = expandAdvancedKeys) {
                    Column(
                        modifier = Modifier.padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = if (isUrdu) {
                                "اگر آپ یہ ایپ کسی کلائنٹ کو فروخت کرنا چاہیں تو تمام بڑے AI ماڈلز کی API Key سپورٹ پہلے سے موجود ہے۔ جب کوئی فیلڈ خالی ہو تو ایپ مفت بلٹ اِن Gemini AI استعمال کرتی ہے۔ اپنا جی میل یا اکاؤنٹ پاسورڈ کبھی یہاں نہ لکھیں۔"
                            } else {
                                "Commercial multi-AI ready: plug in official API keys for ChatGPT, Claude, DeepSeek, or a custom Gemini key anytime. Leave blank to keep using free built-in Gemini AI."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        // Active provider quick selector when using custom keys
                        Text(
                            if (isUrdu) "کسٹم پرووائیڈر منتخب کریں:" else "Select active BYO provider:",
                            style = MaterialTheme.typography.labelLarge
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                AiProviderMode.AUTO to "Auto",
                                AiProviderMode.OPENAI to "ChatGPT",
                                AiProviderMode.CLAUDE to "Claude",
                                AiProviderMode.DEEPSEEK to "DeepSeek",
                                AiProviderMode.GEMINI to "Gemini"
                            ).forEach { (mode, label) ->
                                AssistChip(
                                    onClick = { onSetAiMode(mode) },
                                    label = {
                                        Text(
                                            if (settings.aiProviderMode == mode) "$label (Active)" else label,
                                            fontWeight = if (settings.aiProviderMode == mode) FontWeight.Bold else FontWeight.Normal
                                        )
                                    }
                                )
                            }
                        }
                        AiOptionalKeyCard(
                            provider = ActiveAiProvider.OPENAI,
                            subtitle = "Official OpenAI API key (gpt-4o-mini). Ready for buyers.",
                            apiKey = settings.openaiKey,
                            connected = settings.openaiConnected,
                            testing = testingProvider == ActiveAiProvider.OPENAI,
                            statusMessage = testMessages[ActiveAiProvider.OPENAI],
                            onKeyChange = { onUpdateKey(ActiveAiProvider.OPENAI, it) },
                            onTest = { onTestConnection(ActiveAiProvider.OPENAI) }
                        )
                        AiOptionalKeyCard(
                            provider = ActiveAiProvider.CLAUDE,
                            subtitle = "Official Anthropic Claude API key (claude-3-5-sonnet).",
                            apiKey = settings.claudeKey,
                            connected = settings.claudeConnected,
                            testing = testingProvider == ActiveAiProvider.CLAUDE,
                            statusMessage = testMessages[ActiveAiProvider.CLAUDE],
                            onKeyChange = { onUpdateKey(ActiveAiProvider.CLAUDE, it) },
                            onTest = { onTestConnection(ActiveAiProvider.CLAUDE) }
                        )
                        AiOptionalKeyCard(
                            provider = ActiveAiProvider.DEEPSEEK,
                            subtitle = "Official DeepSeek API key (deepseek-chat).",
                            apiKey = settings.deepseekKey,
                            connected = settings.deepseekConnected,
                            testing = testingProvider == ActiveAiProvider.DEEPSEEK,
                            statusMessage = testMessages[ActiveAiProvider.DEEPSEEK],
                            onKeyChange = { onUpdateKey(ActiveAiProvider.DEEPSEEK, it) },
                            onTest = { onTestConnection(ActiveAiProvider.DEEPSEEK) }
                        )
                        AiOptionalKeyCard(
                            provider = ActiveAiProvider.GEMINI,
                            subtitle = "Optional custom Gemini API key (leave blank for free built-in mode).",
                            apiKey = settings.geminiKey,
                            connected = settings.geminiConnected,
                            testing = testingProvider == ActiveAiProvider.GEMINI,
                            statusMessage = testMessages[ActiveAiProvider.GEMINI],
                            onKeyChange = { onUpdateKey(ActiveAiProvider.GEMINI, it) },
                            onTest = { onTestConnection(ActiveAiProvider.GEMINI) }
                        )
                    }
                }
            }
        }

        // Language & Appearance
        item {
            StudioCard {
                Text(strings.appearanceSection, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.languageLabel, style = MaterialTheme.typography.bodyLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onSetLanguage("en") }) {
                            Text("English", fontWeight = if (settings.languageCode == "en") FontWeight.Bold else FontWeight.Normal)
                        }
                        OutlinedButton(onClick = { onSetLanguage("ur") }) {
                            Text("اردو", fontWeight = if (settings.languageCode == "ur") FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.themeLabel, style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = settings.darkMode, onCheckedChange = onSetDarkMode)
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                Text(
                    text = if (isUrdu) "فونٹ سائز (تحریر چھوٹی / بڑی کریں)" else "Font Size (Plus Jakarta Sans)",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                )
                Spacer(Modifier.height(6.dp))
                val scaleOptions = if (isUrdu) {
                    listOf(0.88f to "چھوٹا", 1.0f to "نارمل", 1.14f to "بڑا", 1.26f to "بہت بڑا")
                } else {
                    listOf(0.88f to "Small", 1.0f to "Normal", 1.14f to "Large", 1.26f to "XL")
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    scaleOptions.forEach { (scale, label) ->
                        val selected = kotlin.math.abs(settings.fontScale - scale) < 0.05f
                        FilterChip(
                            selected = selected,
                            onClick = { onSetFontScale(scale) },
                            label = { Text(label, maxLines = 1) },
                            modifier = Modifier.testTag("font_scale_${label.lowercase(Locale.ROOT)}")
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isUrdu) {
                            "نمونہ تحریر: عباسی ڈیٹا اسٹوڈیو میں خوش آمدید"
                        } else {
                            "Preview: Abbasi Data Studio — Clear & Crisp Typography"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }

        // Branding Profile (Name, Logo, Picture)
        item {
            var nameDraft by remember(settings.myName) { mutableStateOf(settings.myName) }
            StudioCard {
                Text(strings.brandingProfileSection, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = {
                        nameDraft = it
                        onUpdateMyName(it)
                    },
                    label = { Text(strings.myNameLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                        if (settings.myLogoUri.isNotBlank()) {
                            AsyncImage(
                                model = settings.myLogoUri,
                                contentDescription = strings.myLogoLabel,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = {
                                logoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                        ) { Text("${strings.myLogoLabel}: ${strings.uploadBtn}", maxLines = 1) }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                        if (settings.myPictureUri.isNotBlank()) {
                            AsyncImage(
                                model = settings.myPictureUri,
                                contentDescription = strings.myPictureLabel,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = {
                                picturePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                        ) { Text("${strings.myPictureLabel}: ${strings.uploadBtn}", maxLines = 1) }
                    }
                }
            }
        }

        // Smart Memory, Prompt Library, Error Logs
        item {
            StudioCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Memory, contentDescription = null)
                        Column {
                            Text(strings.smartMemorySection, style = MaterialTheme.typography.titleMedium)
                            Text("$memoryCount client profiles remembered", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    TextButton(onClick = onResetMemory) { Text(strings.resetMemoryBtn) }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.TextSnippet, contentDescription = null)
                        Column {
                            Text(strings.promptLibrarySection, style = MaterialTheme.typography.titleMedium)
                            Text("${prompts.size} saved prompts", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    TextButton(onClick = { showPromptsDialog = true }) { Text(strings.managePromptsBtn) }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.BugReport, contentDescription = null)
                        Column {
                            Text(strings.errorLogsSection, style = MaterialTheme.typography.titleMedium)
                            Text("${errorLogs.size} entries", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    TextButton(onClick = { showErrorLogsDialog = true }) { Text("View") }
                }
            }
        }

        // About Card
        item {
            StudioCard {
                Text(strings.aboutSection, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(strings.appName, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
                Text(strings.tagline, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                Text(strings.devCredit, style = MaterialTheme.typography.labelLarge)
                Text(strings.versionLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Text(
                    strings.offlineCapableNotice,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item { DeveloperFooter() }
    }

    if (showPromptsDialog) {
        PromptLibraryDialog(
            prompts = prompts,
            onSave = onSavePrompt,
            onDelete = onDeletePrompt,
            onDismiss = { showPromptsDialog = false }
        )
    }

    if (showErrorLogsDialog) {
        val fmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.ROOT) }
        AlertDialog(
            onDismissRequest = { showErrorLogsDialog = false },
            title = { Text(strings.errorLogsSection) },
            text = {
                if (errorLogs.isEmpty()) {
                    Text("No errors logged. Everything is healthy!")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        errorLogs.take(8).forEach { log ->
                            Column {
                                Text("${fmt.format(Date(log.timestamp))} • ${log.whereOccurred}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                Text(log.whatHappened, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showErrorLogsDialog = false }) { Text(strings.closeBtn) }
            },
            dismissButton = {
                if (errorLogs.isNotEmpty()) {
                    TextButton(onClick = onClearErrorLogs) { Text("Clear") }
                }
            }
        )
    }
}

@Composable
private fun AiOptionalKeyCard(
    provider: ActiveAiProvider,
    subtitle: String,
    apiKey: String,
    connected: Boolean,
    testing: Boolean,
    statusMessage: String?,
    onKeyChange: (String) -> Unit,
    onTest: () -> Unit
) {
    val strings = StudioTheme.strings
    var localKey by remember(apiKey) { mutableStateOf(apiKey) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(provider.displayName, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                Surface(shape = RoundedCornerShape(6.dp), color = StudioTheme.colors.warningContainer) {
                    Text(
                        text = provider.badge,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = StudioTheme.colors.warning,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("${strings.getKeyPrefix} ${provider.keyUrl}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = localKey,
                onValueChange = {
                    localKey = it
                    onKeyChange(it)
                },
                label = { Text(strings.apiKeyLabel) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("api_key_${provider.name.lowercase()}")
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (connected) StudioTheme.colors.success else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
                    )
                    Text(
                        text = if (connected) strings.connected else strings.notConnected,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (connected) StudioTheme.colors.success else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onTest,
                    enabled = !testing && localKey.isNotBlank()
                ) {
                    if (testing) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(strings.testConnection)
                }
            }
            if (!statusMessage.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (connected) StudioTheme.colors.success else MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun PromptLibraryDialog(
    prompts: List<PromptEntity>,
    onSave: (String, String, String, String) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(StudioTheme.strings.promptLibrarySection) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Prompt Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Instruction text") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        onSave(title, text, "en", "Custom")
                        title = ""
                        text = ""
                    },
                    enabled = title.isNotBlank() && text.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Add Prompt") }
                HorizontalDivider()
                prompts.take(5).forEach { p ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            Text(p.promptText, style = MaterialTheme.typography.labelSmall, maxLines = 1, color = Color.Gray)
                        }
                        IconButton(onClick = { onDelete(p.id) }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete prompt", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(StudioTheme.strings.doneBtn) }
        }
    )
}
