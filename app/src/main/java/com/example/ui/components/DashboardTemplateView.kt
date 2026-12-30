package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ChartSpec
import com.example.model.DashboardSnapshot
import com.example.model.DashboardTemplate
import com.example.model.RankedItem
import com.example.model.SmartKpiCard
import com.example.workers.ValueParsers
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

private fun parseHex(hex: String, fallback: Color = Color(0xFF4F46E5)): Color {
    return runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(fallback)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardTemplatePicker(
    selectedTemplateName: String,
    snapshot: DashboardSnapshot,
    isUrdu: Boolean,
    onSelectTemplate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val recommended = snapshot.recommendation.template
    val isAutoSelected = selectedTemplateName.isBlank() || selectedTemplateName.equals("AUTO", ignoreCase = true)
    val uriHandler = LocalUriHandler.current
    var showOnlineGallery by remember { mutableStateOf(false) }
    var customRefUrl by remember { mutableStateOf("") }
    val galleryLinks = remember {
        listOf(
            "Power BI Gallery" to "https://community.fabric.microsoft.com/t5/Data-Stories-Gallery/bd-p/DataStoriesGallery",
            "Tableau Public" to "https://public.tableau.com/app/discover",
            "Looker Studio" to "https://lookerstudio.google.com/gallery",
            "Dribbble Dashboards" to "https://dribbble.com/search/analytics-dashboard"
        )
    }

    StudioCard(
        modifier = modifier,
        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            if (isUrdu) "ڈیش بورڈ ٹیمپلیٹ منتخب کریں" else "Choose Dashboard Template",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                if (isUrdu) "${DashboardTemplate.entries.size} ٹیمپلیٹ" else "${DashboardTemplate.entries.size} Offline",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        if (isUrdu) snapshot.recommendation.reasonUr else snapshot.recommendation.reasonEn,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            DashboardTemplate.entries.forEach { tpl ->
                val isRecommended = tpl == recommended
                val isSelected = if (isAutoSelected) isRecommended else tpl.name.equals(selectedTemplateName, ignoreCase = true)
                TemplatePreviewChipCard(
                    template = tpl,
                    isSelected = isSelected,
                    isRecommended = isRecommended,
                    isUrdu = isUrdu,
                    onClick = { onSelectTemplate(tpl.name) }
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { showOnlineGallery = !showOnlineGallery }
                .testTag("online_template_gallery_toggle")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        Icons.Outlined.Public,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        if (isUrdu) "آن لائن ٹیمپلیٹ گیلری اور لنک" else "Online Template Gallery & Reference URL",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Icon(
                    if (showOnlineGallery) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (showOnlineGallery) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        AnimatedVisibility(visible = showOnlineGallery) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    if (isUrdu) {
                        "یہاں سے آن لائن ڈیش بورڈ ڈیزائن کھولیں یا اپنا ریفرنس لنک محفوظ کریں:"
                    } else {
                        "Browse live BI dashboard galleries or open your own reference URL:"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    galleryLinks.forEach { (label, url) ->
                        AssistChip(
                            onClick = { runCatching { uriHandler.openUri(url) } },
                            label = { Text(label) },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.OpenInBrowser,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.testTag("gallery_link_${label.lowercase(Locale.ROOT).replace(" ", "_")}")
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = customRefUrl,
                        onValueChange = { customRefUrl = it },
                        label = { Text(if (isUrdu) "اپنا ٹیمپلیٹ لنک (URL)" else "Custom Template URL") },
                        placeholder = { Text("https://...") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("custom_template_url_input")
                    )
                    OutlinedButton(
                        onClick = {
                            val trimmed = customRefUrl.trim()
                            val normalized = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "https://$trimmed"
                            if (trimmed.isNotBlank()) runCatching { uriHandler.openUri(normalized) }
                        },
                        enabled = customRefUrl.isNotBlank(),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("open_custom_template_url_button")
                    ) {
                        Text(if (isUrdu) "کھولیں" else "Open")
                    }
                }
            }
        }
    }
}

@Composable
private fun TemplatePreviewChipCard(
    template: DashboardTemplate,
    isSelected: Boolean,
    isRecommended: Boolean,
    isUrdu: Boolean,
    onClick: () -> Unit
) {
    val bg = parseHex(template.canvasHex)
    val cardBg = parseHex(template.cardHex)
    val heroBg = parseHex(template.heroCardBgHex)
    val primary = parseHex(template.primaryHex)
    val secondary = parseHex(template.secondaryHex)
    val textMain = parseHex(template.textPrimaryHex)
    val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else parseHex(template.cardBorderHex)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = BorderStroke(if (isSelected) 2.2.dp else 1.dp, borderColor),
        shadowElevation = if (isSelected) 4.dp else 1.dp,
        modifier = Modifier
            .width(142.dp)
            .clickable(onClick = onClick)
            .testTag("dashboard_template_${template.id.lowercase(Locale.ROOT)}")
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            // Mini dashboard wireframe preview
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(18.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(heroBg)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(18.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(cardBg)
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(cardBg)
                    .padding(horizontal = 5.dp, vertical = 4.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                val heights = listOf(0.45f, 0.72f, 0.58f, 0.95f, 0.68f, 0.82f)
                heights.forEachIndexed { idx, frac ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height((18f * frac).dp)
                            .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                            .background(if (idx % 2 == 0) primary else secondary)
                    )
                }
            }
            Spacer(Modifier.height(7.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (isUrdu) template.titleUr else template.titleEn,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = textMain,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isSelected) {
                    Icon(
                        Icons.Outlined.CheckCircle,
                        contentDescription = "Selected",
                        tint = primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Text(
                if (isRecommended) {
                    if (isUrdu) "تجویز کردہ" else "Recommended"
                } else {
                    if (isUrdu) template.bestForUr else template.bestForEn
                },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (isRecommended) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 10.sp
                ),
                color = if (isRecommended) primary else parseHex(template.textSecondaryHex),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Power BI-style interactive Slicer & Measure Switcher panel.
 * Tapping a metric pill switches which numeric column drives all KPIs, charts & table.
 * Tapping a category pill cross-filters the dataset rows live with an instant Clear option.
 */
@Composable
fun DashboardSlicerBar(
    snapshot: DashboardSnapshot,
    selectedMetricCol: String?,
    activeSlicerValue: String?,
    isUrdu: Boolean,
    onSelectMetric: (String) -> Unit,
    onSelectSlicerValue: (String?) -> Unit,
    onClearAll: () -> Unit = { onSelectSlicerValue(null) },
    selectedMetrics: Set<String> = emptySet(),
    onToggleMetric: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val hasMetrics = snapshot.availableMetrics.size >= 2
    val hasSlicers = snapshot.slicerColumn != null && snapshot.slicerValues.size >= 2
    if (!hasMetrics && !hasSlicers) return

    val tpl = snapshot.template
    val isPowerBi = tpl == DashboardTemplate.POWER_BI
    val accent = if (isPowerBi) parseHex("#01B8AA") else MaterialTheme.colorScheme.primary
    val goldAccent = parseHex("#F2C811")
    val isFiltered = snapshot.activeSlicerValue != null && snapshot.totalRecords < snapshot.unfilteredTotalRecords
    val effectiveSelectedSet = when {
        selectedMetrics.isNotEmpty() -> selectedMetrics
        selectedMetricCol != null -> setOf(selectedMetricCol)
        snapshot.activeMetricColumn != null -> setOf(snapshot.activeMetricColumn)
        else -> emptySet()
    }

    StudioCard(
        modifier = modifier,
        borderColor = if (isPowerBi) goldAccent.copy(alpha = 0.85f) else MaterialTheme.colorScheme.outlineVariant
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (isPowerBi) goldAccent else accent.copy(alpha = 0.14f)
                ) {
                    Icon(
                        Icons.Outlined.FilterAlt,
                        contentDescription = null,
                        tint = if (isPowerBi) parseHex("#201F1E") else accent,
                        modifier = Modifier
                            .padding(5.dp)
                            .size(16.dp)
                    )
                }
                Column {
                    Text(
                        if (isUrdu) "لائیو فلٹرز اور ملٹی میٹرکس" else "Interactive Slicers & Multi-Metrics",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        if (isFiltered) {
                            if (isUrdu) {
                                "فلٹر فعال: ${snapshot.activeSlicerValue} (${snapshot.totalRecords} / ${snapshot.unfilteredTotalRecords} قطاریں)"
                            } else {
                                "Filtered: ${snapshot.activeSlicerValue} (${snapshot.totalRecords} of ${snapshot.unfilteredTotalRecords} rows)"
                            }
                        } else {
                            if (isUrdu) {
                                "ایک سے زیادہ میٹرک چنیں — ہر ایک کا الگ گراف اور معلومات بنے گی"
                            } else {
                                "Pick multiple metrics — each gets its own chart & summary card"
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isFiltered) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2
                    )
                }
            }
            if (isFiltered || selectedMetricCol != null || selectedMetrics.size > 1) {
                TextButton(
                    onClick = onClearAll,
                    modifier = Modifier.testTag("dashboard_slicer_clear")
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(3.dp))
                    Text(if (isUrdu) "صاف کریں" else "Clear", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        if (hasMetrics) {
            Spacer(Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    Icons.Outlined.Tune,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    if (isUrdu) {
                        "میٹرکس منتخب کریں (${effectiveSelectedSet.size} منتخب — متعدد ٹیپ کریں)"
                    } else {
                        "Measures / Metrics (${effectiveSelectedSet.size} selected — tap multiple)"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                snapshot.availableMetrics.forEach { metricCol ->
                    val isSelected = metricCol in effectiveSelectedSet
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            if (onToggleMetric != null) onToggleMetric(metricCol) else onSelectMetric(metricCol)
                        },
                        leadingIcon = if (isSelected) {
                            {
                                Icon(
                                    Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        } else null,
                        label = {
                            Text(
                                ValueParsers.toTitleCase(metricCol.replace('_', ' ')),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = if (isPowerBi) {
                            FilterChipDefaults.filterChipColors(
                                selectedContainerColor = parseHex("#252423"),
                                selectedLabelColor = goldAccent,
                                selectedLeadingIconColor = goldAccent
                            )
                        } else {
                            FilterChipDefaults.filterChipColors()
                        },
                        modifier = Modifier.testTag("metric_chip_${metricCol.lowercase(Locale.ROOT)}")
                    )
                }
            }
        }

        if (hasSlicers && snapshot.slicerColumn != null) {
            Spacer(Modifier.height(8.dp))
            val niceCol = ValueParsers.toTitleCase(snapshot.slicerColumn.replace('_', ' '))
            Text(
                if (isUrdu) "سلائسر: $niceCol" else "Slicer: $niceCol",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = activeSlicerValue == null,
                    onClick = { onSelectSlicerValue(null) },
                    label = { Text(if (isUrdu) "تمام (${snapshot.unfilteredTotalRecords})" else "All (${snapshot.unfilteredTotalRecords})") },
                    colors = if (isPowerBi) {
                        FilterChipDefaults.filterChipColors(
                            selectedContainerColor = accent,
                            selectedLabelColor = Color.White
                        )
                    } else {
                        FilterChipDefaults.filterChipColors()
                    },
                    modifier = Modifier.testTag("slicer_chip_all")
                )
                snapshot.slicerValues.forEach { value ->
                    val isSelected = activeSlicerValue.equals(value, ignoreCase = true)
                    FilterChip(
                        selected = isSelected,
                        onClick = { onSelectSlicerValue(if (isSelected) null else value) },
                        label = { Text(value, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        colors = if (isPowerBi) {
                            FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accent,
                                selectedLabelColor = Color.White
                            )
                        } else {
                            FilterChipDefaults.filterChipColors()
                        },
                        modifier = Modifier.testTag("slicer_chip_${value.lowercase(Locale.ROOT).replace(' ', '_')}")
                    )
                }
            }
        }
    }
}

/**
 * Full executive BI dashboard canvas rendered strictly with the selected template's
 * palette, card geometry, hero KPIs, radial gauge, smooth bezier curve, rounded column
 * bars, donut ring, leaderboard, and styled summary table.
 */
@Composable
fun TemplatedDashboardCanvas(
    title: String,
    snapshot: DashboardSnapshot,
    isUrdu: Boolean,
    modifier: Modifier = Modifier
) {
    val tpl = snapshot.template
    val isPowerBi = tpl == DashboardTemplate.POWER_BI
    val canvasBg = parseHex(tpl.canvasHex)
    val cardBg = parseHex(tpl.cardHex)
    val cardBorder = parseHex(tpl.cardBorderHex)
    val headerBg = parseHex(tpl.headerBgHex)
    val headerFg = parseHex(tpl.headerFgHex)
    val heroBg = parseHex(tpl.heroCardBgHex)
    val primary = parseHex(tpl.primaryHex)
    val secondary = parseHex(tpl.secondaryHex)
    val textMain = parseHex(tpl.textPrimaryHex)
    val textSub = parseHex(tpl.textSecondaryHex)
    val posColor = parseHex(tpl.positiveHex)
    val negColor = parseHex(tpl.negativeHex)
    val chartColors = tpl.chartPaletteHex.map { parseHex(it, primary) }
    val cornerDp = if (isPowerBi) 8.dp else 14.dp

    val anim = remember(tpl.id, snapshot.totalRecords, snapshot.activeMetricColumn, snapshot.activeSlicerValue) { Animatable(0f) }
    LaunchedEffect(tpl.id, snapshot.totalRecords, snapshot.activeMetricColumn, snapshot.activeSlicerValue) {
        anim.snapTo(0f)
        anim.animateTo(1f, animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing))
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(if (isPowerBi) 12.dp else 20.dp),
        color = canvasBg,
        border = BorderStroke(1.dp, cardBorder),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Header Banner (with iconic gold strip for Power BI Studio)
            Surface(
                shape = RoundedCornerShape(cornerDp),
                color = Color.Transparent,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (isPowerBi) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .background(heroBg)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                brush = if (isPowerBi) {
                                    Brush.horizontalGradient(listOf(headerBg, parseHex("#323130")))
                                } else {
                                    Brush.horizontalGradient(
                                        colors = listOf(headerBg, primary.copy(alpha = if (tpl.isDark) 0.55f else 0.9f))
                                    )
                                }
                            )
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = title.ifBlank { if (isUrdu) "ایگزیکٹو ڈیش بورڈ" else "Executive Dashboard" },
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = headerFg,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val filterNote = if (snapshot.activeSlicerValue != null) {
                                    "  |  Filter: ${snapshot.activeSlicerValue}"
                                } else ""
                                Text(
                                    text = "${snapshot.totalRecords} rows  |  ${snapshot.totalColumns} cols  |  ${String.format(Locale.ROOT, "%.0f%%", snapshot.completenessPercent)} filled$filterNote",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = headerFg.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(if (isPowerBi) 4.dp else 999.dp),
                                color = if (isPowerBi) heroBg else headerFg.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = if (isUrdu) tpl.titleUr else tpl.titleEn,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
                                    color = if (isPowerBi) parseHex("#201F1E") else headerFg,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 2. 2x2 Smart KPI Cards with real sparklines / ring progress
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                snapshot.kpis.chunked(2).forEachIndexed { rowIdx, pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEachIndexed { colIdx, kpi ->
                            val isHeroCard = kpi.isHero && rowIdx == 0 && colIdx == 0
                            val bgColor = if (isHeroCard) heroBg else cardBg
                            val fgMain = if (isHeroCard) parseHex(tpl.heroCardFgHex) else textMain
                            val fgSub = if (isHeroCard) parseHex(tpl.heroCardFgHex).copy(alpha = 0.72f) else textSub
                            val accent = if (isHeroCard) {
                                if (tpl == DashboardTemplate.EXECUTIVE_EMERALD || isPowerBi) parseHex("#201F1E") else primary
                            } else {
                                chartColors[(rowIdx * 2 + colIdx) % chartColors.size]
                            }
                            TemplateKpiCard(
                                kpi = kpi,
                                bgColor = bgColor,
                                borderColor = if (isHeroCard) bgColor else cardBorder,
                                textMain = fgMain,
                                textSub = fgSub,
                                accentColor = accent,
                                positiveColor = if (isHeroCard && (tpl == DashboardTemplate.EXECUTIVE_EMERALD || isPowerBi)) parseHex("#14532D") else posColor,
                                negativeColor = negColor,
                                showRing = tpl == DashboardTemplate.CLINICAL_AZURE || tpl == DashboardTemplate.MIDNIGHT_ANALYTICS,
                                cornerDp = cornerDp,
                                animProgress = anim.value,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // 2b. Executive Spotlight Callout Bar (Power BI Narrative Strip)
            val topLeader = snapshot.leaderboard.firstOrNull()
            if (topLeader != null || isPowerBi) {
                Surface(
                    shape = RoundedCornerShape(cornerDp),
                    color = cardBg,
                    border = BorderStroke(1.dp, if (isPowerBi) primary.copy(alpha = 0.45f) else cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(4.dp)
                                .height(46.dp)
                                .background(if (isPowerBi) heroBg else primary)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    if (isUrdu) "اہم نکتہ (Executive Spotlight)" else "Executive Spotlight",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
                                    color = primary
                                )
                                val spotlightText = when {
                                    topLeader != null -> if (isUrdu) {
                                        "سرفہرست: ${topLeader.label} (${ValueParsers.formatCompact(topLeader.value)}، کل کا ${String.format(Locale.ROOT, "%.0f%%", topLeader.sharePercent)})"
                                    } else {
                                        "Top Driver: ${topLeader.label} leads with ${ValueParsers.formatCompact(topLeader.value)} (${String.format(Locale.ROOT, "%.0f%%", topLeader.sharePercent)} share)"
                                    }
                                    else -> if (isUrdu) {
                                        "${snapshot.totalRecords} ریکارڈز  |  معیار: ${snapshot.qualityScore}%"
                                    } else {
                                        "${snapshot.totalRecords} records analyzed  |  Data Health: ${snapshot.qualityScore}%"
                                    }
                                }
                                Text(
                                    spotlightText,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = textMain,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (snapshot.activeSlicerValue != null) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = primary.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        snapshot.activeSlicerValue.take(12),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 9.5.sp),
                                        color = primary,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Smooth Cubic Bezier Area Trend Chart (when date/time series exists)
            snapshot.trendChart?.let { trend ->
                DashboardBezierAreaCard(
                    chart = trend,
                    cardBg = cardBg,
                    cardBorder = cardBorder,
                    textMain = textMain,
                    textSub = textSub,
                    lineColor = primary,
                    secondaryColor = secondary,
                    isDark = tpl.isDark,
                    progress = anim.value
                )
            }

            // 4. Rounded Vertical Column Bar Chart (Arcedia / Dashkit style)
            snapshot.barChart?.let { bar ->
                DashboardVerticalBarsCard(
                    chart = bar,
                    cardBg = cardBg,
                    cardBorder = cardBorder,
                    textMain = textMain,
                    textSub = textSub,
                    barColors = chartColors,
                    isDark = tpl.isDark,
                    progress = anim.value
                )
            }

            // 5. Radial Quality Gauge + Donut Share Ring
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, cardBorder),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            if (isUrdu) "ڈیٹا کوالٹی" else "Data Health",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = textMain
                        )
                        Spacer(Modifier.height(6.dp))
                        SemicircularGauge(
                            score = snapshot.qualityScore,
                            accentColor = if (snapshot.qualityScore >= 80) posColor else secondary,
                            trackColor = textSub.copy(alpha = 0.2f),
                            textColor = textMain,
                            subColor = textSub,
                            progress = anim.value
                        )
                    }
                }
                if (snapshot.donutChart != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, cardBorder),
                        modifier = Modifier.weight(1.35f)
                    ) {
                        MiniDonutCard(
                            chart = snapshot.donutChart,
                            colors = chartColors,
                            textMain = textMain,
                            textSub = textSub,
                            progress = anim.value
                        )
                    }
                }
            }

            // 6. Ranked Horizontal Leaderboard Bars
            if (snapshot.leaderboard.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            snapshot.leaderboardTitle,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = textMain
                        )
                        val maxVal = max(snapshot.leaderboard.maxOfOrNull { it.value } ?: 1.0, 1.0)
                        snapshot.leaderboard.take(6).forEachIndexed { idx, item ->
                            val barColor = chartColors[idx % chartColors.size]
                            val ratio = ((item.value.coerceAtLeast(0.0) / maxVal).toFloat() * anim.value).coerceIn(0f, 1f)
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "${idx + 1}. ${item.label.take(22)}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                        color = textMain,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        "${ValueParsers.formatCompact(item.value)} (${String.format(Locale.ROOT, "%.0f%%", item.sharePercent)})",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = barColor
                                    )
                                }
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(7.dp)
                                ) {
                                    drawRoundRect(
                                        color = textSub.copy(alpha = 0.16f),
                                        cornerRadius = CornerRadius(6f, 6f),
                                        size = size
                                    )
                                    drawRoundRect(
                                        color = barColor,
                                        cornerRadius = CornerRadius(6f, 6f),
                                        size = Size(size.width * ratio, size.height)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 7. Styled Executive Breakdown Table
            if (snapshot.tableColumns.isNotEmpty() && snapshot.tableRows.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(headerBg.copy(alpha = if (tpl.isDark) 0.9f else 0.95f))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            snapshot.tableColumns.forEachIndexed { idx, col ->
                                Text(
                                    col,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = headerFg,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = if (idx == 0) TextAlign.Start else TextAlign.End,
                                    modifier = Modifier.weight(if (idx == 0) 1.5f else 1f)
                                )
                            }
                        }
                        snapshot.tableRows.take(8).forEachIndexed { rIdx, row ->
                            val stripe = if (rIdx % 2 == 1) textSub.copy(alpha = if (tpl.isDark) 0.08f else 0.06f) else Color.Transparent
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(stripe)
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                row.forEachIndexed { cIdx, cell ->
                                    Text(
                                        cell,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (cIdx == 1) FontWeight.SemiBold else FontWeight.Normal
                                        ),
                                        color = if (cIdx == 1) primary else textMain,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = if (cIdx == 0) TextAlign.Start else TextAlign.End,
                                        modifier = Modifier.weight(if (cIdx == 0) 1.5f else 1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (isPowerBi) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (isUrdu) "رپورٹ ویو  |  ${snapshot.primaryMetricLabel}" else "Report View  |  ${snapshot.primaryMetricLabel}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
                            color = textSub
                        )
                        Text(
                            if (snapshot.activeSlicerValue != null) {
                                "${snapshot.totalRecords} / ${snapshot.unfilteredTotalRecords} rows"
                            } else {
                                "All ${snapshot.totalRecords} rows"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
                            color = primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TemplateKpiCard(
    kpi: SmartKpiCard,
    bgColor: Color,
    borderColor: Color,
    textMain: Color,
    textSub: Color,
    accentColor: Color,
    positiveColor: Color,
    negativeColor: Color,
    showRing: Boolean,
    cornerDp: androidx.compose.ui.unit.Dp = 14.dp,
    animProgress: Float,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(cornerDp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    kpi.title,
                    style = MaterialTheme.typography.labelSmall,
                    color = textSub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (kpi.badgeText.isNotBlank()) {
                    val badgeCol = if (kpi.isPositive) positiveColor else negativeColor
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = badgeCol.copy(alpha = 0.16f)
                    ) {
                        Text(
                            kpi.badgeText,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                            color = badgeCol,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        kpi.value,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = textMain,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        kpi.subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = textSub,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (showRing && kpi.ringPercent != null) {
                    Canvas(modifier = Modifier.size(34.dp)) {
                        val strokeW = 5.5f
                        drawArc(
                            color = textSub.copy(alpha = 0.2f),
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round),
                            topLeft = Offset(strokeW, strokeW),
                            size = Size(size.width - strokeW * 2, size.height - strokeW * 2)
                        )
                        drawArc(
                            color = accentColor,
                            startAngle = -90f,
                            sweepAngle = 360f * (kpi.ringPercent / 100f) * animProgress,
                            useCenter = false,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round),
                            topLeft = Offset(strokeW, strokeW),
                            size = Size(size.width - strokeW * 2, size.height - strokeW * 2)
                        )
                    }
                } else if (kpi.sparkline.size >= 3) {
                    Canvas(
                        modifier = Modifier
                            .width(44.dp)
                            .height(24.dp)
                    ) {
                        val minV = kpi.sparkline.minOrNull() ?: 0.0
                        val maxV = max(kpi.sparkline.maxOrNull() ?: 1.0, minV + 1.0)
                        val range = maxV - minV
                        val stepX = size.width / (kpi.sparkline.size - 1)
                        val path = Path()
                        kpi.sparkline.forEachIndexed { idx, v ->
                            val x = idx * stepX
                            val y = size.height - (((v - minV) / range).toFloat() * size.height * animProgress)
                            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, color = accentColor, style = Stroke(width = 3.2f, cap = StrokeCap.Round))
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardBezierAreaCard(
    chart: ChartSpec,
    cardBg: Color,
    cardBorder: Color,
    textMain: Color,
    textSub: Color,
    lineColor: Color,
    secondaryColor: Color,
    isDark: Boolean,
    progress: Float
) {
    val pts = chart.points
    if (pts.size < 2) return
    val peak = pts.maxByOrNull { it.y }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(chart.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = textMain, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${chart.xLabel} | ${chart.yLabel}", style = MaterialTheme.typography.labelSmall, color = textSub)
                }
                peak?.let {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = lineColor.copy(alpha = 0.16f)
                    ) {
                        Text(
                            "Peak: ${ValueParsers.formatCompact(it.y)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
                            color = lineColor,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(145.dp)
            ) {
                val padL = 8f
                val padR = 8f
                val padT = 14f
                val padB = 10f
                val w = size.width - padL - padR
                val h = size.height - padT - padB
                val minY = min(0.0, pts.minOf { it.y })
                val maxY = max(pts.maxOf { it.y }, minY + 1.0)
                val range = maxY - minY
                val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
                for (g in 0..3) {
                    val gy = padT + h * g / 3f
                    drawLine(textSub.copy(alpha = if (isDark) 0.18f else 0.14f), Offset(padL, gy), Offset(size.width - padR, gy), strokeWidth = 1f, pathEffect = dash)
                }
                val stepX = w / (pts.size - 1)
                val coords = pts.mapIndexed { i, p ->
                    val cx = padL + i * stepX
                    val norm = ((p.y - minY) / range).toFloat() * progress
                    Offset(cx, padT + h - norm * h)
                }
                val linePath = Path()
                val areaPath = Path()
                coords.forEachIndexed { i, off ->
                    if (i == 0) {
                        linePath.moveTo(off.x, off.y)
                        areaPath.moveTo(off.x, padT + h)
                        areaPath.lineTo(off.x, off.y)
                    } else {
                        val prev = coords[i - 1]
                        val midX = (prev.x + off.x) / 2f
                        linePath.cubicTo(midX, prev.y, midX, off.y, off.x, off.y)
                        areaPath.cubicTo(midX, prev.y, midX, off.y, off.x, off.y)
                    }
                }
                areaPath.lineTo(coords.last().x, padT + h)
                areaPath.close()

                drawPath(
                    areaPath,
                    brush = Brush.verticalGradient(
                        listOf(lineColor.copy(alpha = if (isDark) 0.35f else 0.25f), Color.Transparent)
                    )
                )
                drawPath(linePath, color = lineColor, style = Stroke(width = 4.5f, cap = StrokeCap.Round))
                val peakIdx = pts.indices.maxByOrNull { pts[it].y } ?: 0
                coords.forEachIndexed { idx, off ->
                    if (idx == peakIdx) {
                        drawCircle(secondaryColor.copy(alpha = 0.28f), radius = 12f, center = off)
                        drawCircle(cardBg, radius = 7f, center = off)
                        drawCircle(secondaryColor, radius = 4.5f, center = off)
                    } else if (coords.size <= 14) {
                        drawCircle(cardBg, radius = 4.5f, center = off)
                        drawCircle(lineColor, radius = 2.8f, center = off)
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(pts.first().label.take(8), style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = textSub)
                Text(pts[pts.size / 2].label.take(8), style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = textSub)
                Text(pts.last().label.take(8), style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = textSub)
            }
        }
    }
}

@Composable
private fun DashboardVerticalBarsCard(
    chart: ChartSpec,
    cardBg: Color,
    cardBorder: Color,
    textMain: Color,
    textSub: Color,
    barColors: List<Color>,
    isDark: Boolean,
    progress: Float
) {
    val pts = chart.points.take(7)
    if (pts.isEmpty()) return
    val maxVal = max(pts.maxOf { it.y }, 1.0)
    val peakIdx = pts.indices.maxByOrNull { pts[it].y } ?: 0

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(chart.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = textMain, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(
                    "Max: ${ValueParsers.formatCompact(maxVal)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
                    color = barColors[0]
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                pts.forEachIndexed { idx, pt ->
                    val ratio = ((pt.y.coerceAtLeast(0.0) / maxVal).toFloat() * progress).coerceIn(0.04f, 1f)
                    val color = if (idx == peakIdx) barColors[0] else barColors[idx % barColors.size].copy(alpha = if (isDark) 0.85f else 0.78f)
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom
                    ) {
                        Text(
                            ValueParsers.formatCompact(pt.y),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                fontWeight = if (idx == peakIdx) FontWeight.Bold else FontWeight.Normal
                            ),
                            color = if (idx == peakIdx) color else textSub,
                            maxLines = 1
                        )
                        Spacer(Modifier.height(3.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(86.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(textSub.copy(alpha = if (isDark) 0.14f else 0.09f)),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height((86f * ratio).dp)
                                    .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                                    .background(color)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            pt.label.take(6),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            color = textSub,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SemicircularGauge(
    score: Int,
    accentColor: Color,
    trackColor: Color,
    textColor: Color,
    subColor: Color,
    progress: Float
) {
    val safeScore = score.coerceIn(0, 100)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Canvas(
            modifier = Modifier
                .width(126.dp)
                .height(86.dp)
        ) {
            val strokeW = 16f
            val arcSize = Size(size.width - strokeW * 2, (size.width - strokeW * 2))
            val topLeft = Offset(strokeW, 8f)
            drawArc(
                color = trackColor,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                style = Stroke(width = strokeW, cap = StrokeCap.Round),
                topLeft = topLeft,
                size = arcSize
            )
            drawArc(
                color = accentColor,
                startAngle = 180f,
                sweepAngle = 180f * (safeScore / 100f) * progress,
                useCenter = false,
                style = Stroke(width = strokeW, cap = StrokeCap.Round),
                topLeft = topLeft,
                size = arcSize
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(bottom = 8.dp)) {
            Text(
                "$safeScore%",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                color = textColor
            )
            Text(
                if (safeScore >= 85) "Healthy" else if (safeScore >= 70) "Good" else "Review",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = subColor
            )
        }
    }
}

@Composable
private fun MiniDonutCard(
    chart: ChartSpec,
    colors: List<Color>,
    textMain: Color,
    textSub: Color,
    progress: Float
) {
    val total = max(chart.points.sumOf { it.y.coerceAtLeast(0.0) }, 1e-6)
    Column(modifier = Modifier.padding(12.dp)) {
        Text(
            chart.title.take(22),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = textMain,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(modifier = Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.size(72.dp)) {
                    var start = -90f
                    val strokeW = 14f
                    chart.points.take(5).forEachIndexed { idx, pt ->
                        val sweep = ((pt.y.coerceAtLeast(0.0) / total) * 360f * progress).toFloat()
                        drawArc(
                            color = colors[idx % colors.size],
                            startAngle = start,
                            sweepAngle = sweep,
                            useCenter = false,
                            style = Stroke(width = strokeW, cap = StrokeCap.Butt),
                            topLeft = Offset(strokeW / 2f, strokeW / 2f),
                            size = Size(size.width - strokeW, size.height - strokeW)
                        )
                        start += sweep
                    }
                }
                Text(
                    ValueParsers.formatCompact(total),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 9.5.sp),
                    color = textMain,
                    maxLines = 1
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                chart.points.take(4).forEachIndexed { idx, pt ->
                    val pct = (pt.y.coerceAtLeast(0.0) / total) * 100.0
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(colors[idx % colors.size])
                        )
                        Text(
                            "${pt.label.take(8)} ${String.format(Locale.ROOT, "%.0f%%", pct)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            color = textSub,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Dedicated breakdown card + separate visual graph(s) for EVERY selected dashboard metric.
 * Rendered whenever the user selects 2 or more metrics in DashboardSlicerBar.
 */
@Composable
fun MultiMetricBreakdownSection(
    snapshot: DashboardSnapshot,
    isUrdu: Boolean,
    modifier: Modifier = Modifier
) {
    val sections = snapshot.selectedMetricSections
    if (sections.isEmpty()) return

    val tpl = snapshot.template
    val paletteColors = tpl.chartPaletteHex.map { parseHex(it, MaterialTheme.colorScheme.primary) }
    val cardBg = parseHex(tpl.cardHex)
    val cardBorder = parseHex(tpl.cardBorderHex)
    val textMain = parseHex(tpl.textPrimaryHex)
    val textSub = parseHex(tpl.textSecondaryHex)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            if (isUrdu) "منتخب کردہ میٹرکس کا الگ الگ تجزیہ (${sections.size})"
            else "Separate Graphs & Insights per Selected Metric (${sections.size})",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground
        )
        sections.forEachIndexed { idx, sec ->
            val accent = paletteColors[idx % paletteColors.size]
            val secondary = paletteColors[(idx + 1) % paletteColors.size]
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cardBg,
                border = BorderStroke(1.dp, cardBorder),
                shadowElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("multi_metric_card_${sec.column.lowercase(Locale.ROOT)}")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .background(accent)
                    )
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                sec.label,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = textMain
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = accent.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    "${sec.count} rows",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = accent,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        // Dedicated KPI summary strip for this metric
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                (if (isUrdu) "کل" else "Total") to ValueParsers.formatCompact(sec.total),
                                (if (isUrdu) "اوسط" else "Avg") to ValueParsers.formatCompact(sec.average),
                                (if (isUrdu) "کم" else "Min") to ValueParsers.formatCompact(sec.min),
                                (if (isUrdu) "زیادہ" else "Max") to ValueParsers.formatCompact(sec.max)
                            ).forEach { (k, v) ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = textMain.copy(alpha = 0.05f),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                                        Text(k, style = MaterialTheme.typography.labelSmall, color = textSub, maxLines = 1)
                                        Text(
                                            v,
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = textMain,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        // Dedicated trend chart for THIS metric
                        sec.trendChart?.takeIf { it.points.size >= 2 }?.let { trend ->
                            DashboardBezierAreaCard(
                                chart = trend,
                                cardBg = textMain.copy(alpha = 0.03f),
                                cardBorder = cardBorder,
                                textMain = textMain,
                                textSub = textSub,
                                lineColor = accent,
                                secondaryColor = secondary,
                                isDark = tpl.isDark,
                                progress = 1f
                            )
                        }

                        // Dedicated category bar chart for THIS metric
                        sec.barChart?.takeIf { it.points.isNotEmpty() }?.let { bar ->
                            DashboardVerticalBarsCard(
                                chart = bar,
                                cardBg = textMain.copy(alpha = 0.03f),
                                cardBorder = cardBorder,
                                textMain = textMain,
                                textSub = textSub,
                                barColors = listOf(accent) + paletteColors.filter { it != accent },
                                isDark = tpl.isDark,
                                progress = 1f
                            )
                        }
                    }
                }
            }
        }
    }
}

