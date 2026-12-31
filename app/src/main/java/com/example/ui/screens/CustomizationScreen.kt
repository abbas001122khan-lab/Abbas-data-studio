package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.model.AiProviderMode
import com.example.model.AiSuggestionItem
import com.example.model.BrandingOptions
import com.example.model.OutputFormat
import com.example.model.StudioProject
import com.example.model.WorkMode
import com.example.model.WorkerName
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.StudioCard
import com.example.ui.theme.StudioTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomizationScreen(
    project: StudioProject,
    suggestions: List<AiSuggestionItem>,
    onBack: () -> Unit,
    onSelectWorkMode: (WorkMode) -> Unit,
    onApplyQuickOrder: (String) -> Unit,
    onToggleSuggestion: (String) -> Unit,
    onToggleWorker: (WorkerName) -> Unit,
    onSelectAiProvider: (AiProviderMode) -> Unit,
    onSelectReportLanguage: (String) -> Unit,
    onUpdateBranding: (BrandingOptions) -> Unit,
    onToggleFormat: (OutputFormat) -> Unit,
    onSetIncludeMlLab: (Boolean) -> Unit,
    onSetIncludeAiAutoFix: (Boolean) -> Unit,
    onSetIncludeAiSummary: (Boolean) -> Unit,
    onSetIncludeDataPreviewInPdf: (Boolean) -> Unit,
    onStartWork: () -> Unit
) {
    val strings = StudioTheme.strings
    val isUrdu = strings.language.code == "ur"
    BackHandler(onBack = onBack)

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.backBtn)
            }
            Column {
                Text(strings.customizeTitle, style = MaterialTheme.typography.titleLarge)
                Text(project.clientName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Work Mode (3 big cards)
            item {
                Text(strings.workModeTitle, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ModeSelectCard(
                        title = strings.modeWorkersTitle,
                        subtitle = strings.modeWorkersSub,
                        icon = Icons.Outlined.Bolt,
                        selected = project.workMode == WorkMode.WORKERS,
                        onClick = { onSelectWorkMode(WorkMode.WORKERS) },
                        modifier = Modifier.weight(1f)
                    )
                    ModeSelectCard(
                        title = strings.modePremiumTitle,
                        subtitle = strings.modePremiumSub,
                        icon = Icons.Outlined.WorkspacePremium,
                        selected = project.workMode == WorkMode.PREMIUM,
                        onClick = { onSelectWorkMode(WorkMode.PREMIUM) },
                        modifier = Modifier.weight(1f)
                    )
                    ModeSelectCard(
                        title = strings.modeFullAiTitle,
                        subtitle = strings.modeFullAiSub,
                        icon = Icons.Outlined.AutoAwesome,
                        selected = project.workMode == WorkMode.FULL_AI,
                        onClick = { onSelectWorkMode(WorkMode.FULL_AI) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Optional Order-Aware Scope Presets (user controls every tool — never forces ML on small orders!)
            item {
                val amt = project.amountUsd
                if (amt > 0.0) {
                    val (suggestedPreset, suggestedLabelEn, suggestedLabelUr) = when {
                        amt < 20.0 -> Triple("basic", "Basic Clean Only (saves ML & Dashboard)", "صرف صفائی (ML اور ڈیش بورڈ بند رکھیں)")
                        amt < 45.0 -> Triple("standard", "Standard Excel + Stats + Charts", "اسٹینڈرڈ ایکسل + شماریات + چارٹس")
                        amt < 80.0 -> Triple("power_bi", "Power BI Dashboard + Forecast", "پاور بی آئی ڈیش بورڈ + پیشگوئی")
                        else -> Triple("premium", "Full Suite (All 7 Steps)", "مکمل پیکج (تمام 7 مراحل)")
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    if (isUrdu) "آرڈر رقم: $${amt.toInt()} کے مطابق تجویز" else "Suggested for $${amt.toInt()} Order",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    if (isUrdu) suggestedLabelUr else suggestedLabelEn,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            AssistChip(
                                onClick = { onApplyQuickOrder(suggestedPreset) },
                                label = { Text(if (isUrdu) "لاگو کریں" else "Match") },
                                modifier = Modifier.testTag("match_order_scope_button")
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                Text(
                    if (isUrdu) "آپ کی مرضی کے ٹول پیکیج (جب چاہیں آن/آف کریں)" else "Choose Order Scope (You Control Every Tool)",
                    style = MaterialTheme.typography.labelLarge
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AssistChip(
                        onClick = { onApplyQuickOrder("basic") },
                        label = { Text(if (isUrdu) "بیسک • صرف صفائی" else "Basic: Clean Only") },
                        modifier = Modifier.testTag("preset_basic")
                    )
                    AssistChip(
                        onClick = { onApplyQuickOrder("standard") },
                        label = { Text(if (isUrdu) "اسٹینڈرڈ • ایکسل و چارٹس" else "Standard: Excel & Charts") },
                        modifier = Modifier.testTag("preset_standard")
                    )
                    AssistChip(
                        onClick = { onApplyQuickOrder("power_bi") },
                        label = { Text(if (isUrdu) "پاور بی آئی ڈیش بورڈ" else "Power BI Dashboard") },
                        modifier = Modifier.testTag("preset_power_bi")
                    )
                    AssistChip(
                        onClick = { onApplyQuickOrder("premium") },
                        label = { Text(if (isUrdu) "پریمیم • مکمل + 10 ML" else "Premium: Full + 10 ML") },
                        modifier = Modifier.testTag("preset_premium")
                    )
                    AssistChip(
                        onClick = { onApplyQuickOrder("predict") },
                        label = { Text(if (isUrdu) "صرف پیشگوئی" else "Forecast Only") },
                        modifier = Modifier.testTag("preset_predict")
                    )
                }
            }

            // Full AI Mode Tick-and-Select Suggestion Card (Section 16)
            if (project.workMode == WorkMode.FULL_AI && suggestions.isNotEmpty()) {
                item {
                    StudioCard(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                    ) {
                        Text(strings.aiAnalyzedFile, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Text(
                            "Detected: ${project.domain}. Tick what you want:",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        suggestions.forEach { sug ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggleSuggestion(sug.id) }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = sug.selected, onCheckedChange = { onToggleSuggestion(sug.id) })
                                Text(if (isUrdu) sug.labelUr else sug.labelEn, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }

            // 2. Workers Checklist (9 workers — strictly obeyed!)
            item {
                StudioCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(strings.workersTitle, style = MaterialTheme.typography.titleMedium)
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                "${project.selectedWorkers.size}/9",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (isUrdu) {
                            "صرف ٹِک کیے گئے ورکرز ہی چلیں گے — ان ٹِک ورکرز (مثلاً ڈیش بورڈ، چارٹس، یا ML) بالکل نہیں چلیں گے تاکہ وقت بچے۔"
                        } else {
                            "Only ticked workers will run — unticked ones (e.g. Dashboard, Charts, or ML Lab) are completely skipped to save time."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        WorkerName.entries.forEach { w ->
                            val isRequired = w == WorkerName.STATISTICS
                            val baseLabel = if (isUrdu) w.labelUr else w.labelEn.removeSuffix(" Worker")
                            FilterChip(
                                selected = isRequired || w in project.selectedWorkers,
                                onClick = { onToggleWorker(w) },
                                label = {
                                    Text(
                                        if (isRequired) {
                                            if (isUrdu) "$baseLabel (لازمی)" else "$baseLabel (Required)"
                                        } else baseLabel
                                    )
                                }
                            )
                        }
                    }
                }
            }

            // 2b. Independent Advanced Features (user decides every single step!)
            item {
                StudioCard {
                    Text(
                        if (isUrdu) "اضافی ایڈوانسڈ فیچرز (صرف جو آپ چاہیں)" else "Advanced Feature Switches",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (isUrdu) {
                            "صرف وہی فیچر آن کریں جو اس فائل کے لیے ضروری ہے۔ باقی بند رکھیں تاکہ کام تیز اور صاف ہو۔"
                        } else {
                            "Enable only what this file actually needs — keep extra modules off for faster, cleaner execution."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    AddonSwitchRow(
                        title = if (isUrdu) "خودکار مرمت (Typo / خالی سیلز / Subtotals)" else "Deep Auto-Repair & Cleanup",
                        subtitle = if (isUrdu) "ہجے کا فرق، غلط نمبرز اور سب ٹوٹل قطاریں خود درست کرے" else "Fixes spelling variants, missing cells & subtotal rows",
                        checked = project.includeAiAutoFix,
                        onCheckedChange = onSetIncludeAiAutoFix
                    )
                    AddonSwitchRow(
                        title = if (isUrdu) "اضافی شماریاتی ماڈلنگ لیب (اختیاری — ڈیفالٹ بند)" else "Optional Statistical Lab (OFF by default)",
                        subtitle = if (isUrdu) "صرف پڑھنے کے لیے — آپ کے اصل ڈیٹا کو کبھی تبدیل نہیں کرتا" else "Read-only exploratory metrics — never modifies your real data or makes unsupported claims",
                        checked = project.includeMlLab,
                        onCheckedChange = onSetIncludeMlLab
                    )
                    AddonSwitchRow(
                        title = if (isUrdu) "ایگزیکٹو رپورٹ خلاصہ" else "Executive Written Summary",
                        subtitle = if (isUrdu) "کلائنٹ کے لیے تفصیلی تحریری خلاصہ (EN/UR)" else "Structured client-ready executive summary in EN/UR",
                        checked = project.includeAiSummary,
                        onCheckedChange = onSetIncludeAiSummary
                    )
                    AddonSwitchRow(
                        title = if (isUrdu) "PDF میں مکمل ڈیٹا ٹیبل صفحات" else "Full Dataset Table Pages in PDF",
                        subtitle = if (isUrdu) "تمام تجزیہ شدہ قطاریں اور کالم (2,000 تک مکمل، بڑے ڈیٹا پر CSV بھی ساتھ)" else "All analyzed rows & columns paginated (auto CSV paired for 100k+ big data)",
                        checked = project.includeDataPreviewInPdf,
                        onCheckedChange = onSetIncludeDataPreviewInPdf
                    )
                }
            }

            // 3. AI Provider
            item {
                StudioCard {
                    Text(strings.aiProviderTitle, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    val visibleModes = listOf(AiProviderMode.AUTO, AiProviderMode.GEMINI, AiProviderMode.NONE)
                    visibleModes.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectAiProvider(mode) }
                                .padding(vertical = 1.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = project.aiProviderMode == mode,
                                onClick = { onSelectAiProvider(mode) }
                            )
                            Text(mode.label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            // 4. Report Language
            item {
                StudioCard {
                    Text(strings.reportLanguageTitle, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilterChip(
                            selected = project.reportLanguage == "en",
                            onClick = { onSelectReportLanguage("en") },
                            label = { Text("English") }
                        )
                        FilterChip(
                            selected = project.reportLanguage == "ur",
                            onClick = { onSelectReportLanguage("ur") },
                            label = { Text("اردو (Urdu)") }
                        )
                    }
                }
            }

            // 5. Branding (optional)
            item {
                val b = project.branding
                StudioCard {
                    Text(strings.brandingTitle, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    BrandingCheckRow(strings.includeMyName, b.includeMyName) {
                        onUpdateBranding(b.copy(includeMyName = it))
                    }
                    BrandingCheckRow(strings.includeMyLogo, b.includeMyLogo) {
                        onUpdateBranding(b.copy(includeMyLogo = it))
                    }
                    BrandingCheckRow(strings.includeMyPicture, b.includeMyPicture) {
                        onUpdateBranding(b.copy(includeMyPicture = it))
                    }
                    BrandingCheckRow(strings.useClientCompany, b.useClientCompany) {
                        onUpdateBranding(b.copy(useClientCompany = it))
                    }
                    if (b.useClientCompany) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = b.clientCompanyName,
                            onValueChange = { onUpdateBranding(b.copy(clientCompanyName = it)) },
                            label = { Text(strings.clientCompanyPlaceholder) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // 6. Output Format (multi-select)
            item {
                StudioCard {
                    Text(strings.outputFormatTitle, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutputFormat.entries.forEach { fmt ->
                            FilterChip(
                                selected = fmt in project.outputFormats,
                                onClick = { onToggleFormat(fmt) },
                                label = { Text(fmt.displayName) }
                            )
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                PrimaryActionButton(
                    text = strings.startWorkBtn,
                    icon = Icons.Rounded.PlayArrow,
                    onClick = onStartWork,
                    testTag = "start_work_button"
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun ModeSelectCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clickable(onClick = onClick)
            .height(112.dp),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                textAlign = TextAlign.Center,
                maxLines = 2
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun BrandingCheckRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun AddonSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
