package com.example.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import com.example.model.ChartSpec
import com.example.model.ChartType
import com.example.model.DashboardSnapshot
import com.example.model.DashboardTemplate
import com.example.workers.ValueParsers
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Renders a publication-grade, template-matched BI Executive Dashboard page
 * directly onto an Android PdfDocument Canvas (A4 portrait 595x842).
 * Uses zero unsupported Unicode glyphs so every PDF viewer renders cleanly.
 */
object PdfDashboardRenderer {

    private fun parseHex(hex: String, fallback: Int = Color.parseColor("#4F46E5")): Int {
        return runCatching { Color.parseColor(hex) }.getOrDefault(fallback)
    }

    private fun withAlpha(color: Int, alphaFraction: Float): Int {
        val a = (alphaFraction.coerceIn(0f, 1f) * 255f).toInt()
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }

    fun drawDashboardPage(
        canvas: Canvas,
        pageWidth: Float,
        pageHeight: Float,
        margin: Float,
        reportTitle: String,
        reportSubtitle: String,
        brandingLine: String?,
        logoBitmap: Bitmap?,
        snapshot: DashboardSnapshot,
        bodyTypeface: Typeface,
        isUrdu: Boolean
    ) {
        val tpl = snapshot.template
        val canvasBg = parseHex(tpl.canvasHex)
        val cardBg = parseHex(tpl.cardHex)
        val cardBorder = parseHex(tpl.cardBorderHex)
        val headerBg = parseHex(tpl.headerBgHex)
        val headerFg = parseHex(tpl.headerFgHex)
        val heroBg = parseHex(tpl.heroCardBgHex)
        val heroFg = parseHex(tpl.heroCardFgHex)
        val primary = parseHex(tpl.primaryHex)
        val secondary = parseHex(tpl.secondaryHex)
        val textMain = parseHex(tpl.textPrimaryHex)
        val textSub = parseHex(tpl.textSecondaryHex)
        val posColor = parseHex(tpl.positiveHex)
        val negColor = parseHex(tpl.negativeHex)
        val chartColors = tpl.chartPaletteHex.map { parseHex(it, primary) }

        val contentW = pageWidth - margin * 2f
        val boldTf = Typeface.create(bodyTypeface, Typeface.BOLD)

        // Full page themed canvas background
        val bgPaint = Paint().apply { color = canvasBg }
        canvas.drawRect(0f, 0f, pageWidth, pageHeight, bgPaint)

        var y = margin - 4f

        // 1. Gradient Header Banner
        val bannerH = 88f
        val bannerRect = RectF(margin, y, pageWidth - margin, y + bannerH)
        val bannerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                bannerRect.left, bannerRect.top,
                bannerRect.right, bannerRect.bottom,
                headerBg,
                if (tpl.isDark) withAlpha(primary, 0.55f) else primary,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(bannerRect, 12f, 12f, bannerPaint)

        // Subtle accent bar at bottom of banner (Gold for Power BI, Lime for Emerald)
        val isDarkHeroText = tpl == DashboardTemplate.EXECUTIVE_EMERALD || tpl == DashboardTemplate.POWER_BI
        val stripColor = if (isDarkHeroText) heroBg else secondary
        canvas.drawRoundRect(
            RectF(margin + 16f, y + bannerH - 11f, margin + 108f, y + bannerH - 7f),
            2f, 2f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = stripColor }
        )

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = headerFg
            textSize = 17.5f
            typeface = boldTf
        }
        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(headerFg, 0.85f)
            textSize = 9.2f
            typeface = bodyTypeface
        }
        canvas.drawText(reportTitle.take(42), margin + 16f, y + 32f, titlePaint)
        canvas.drawText(reportSubtitle.take(72), margin + 16f, y + 50f, subPaint)
        val metaLine = buildString {
            append("${snapshot.totalRecords} rows  |  ${snapshot.totalColumns} cols  |  ")
            append("${String.format(Locale.ROOT, "%.0f%%", snapshot.completenessPercent)} filled")
            if (!brandingLine.isNullOrBlank()) append("  |  ${brandingLine.take(30)}")
        }
        canvas.drawText(metaLine, margin + 16f, y + 66f, subPaint)

        if (logoBitmap != null) {
            canvas.drawBitmap(
                logoBitmap,
                null,
                RectF(pageWidth - margin - 58f, y + 18f, pageWidth - margin - 14f, y + 62f),
                null
            )
        } else {
            // Clean pill badge showing active dashboard style
            val tagTxt = if (isUrdu) tpl.titleUr else tpl.titleEn
            val tagP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = headerFg; textSize = 7.8f; typeface = boldTf }
            val tw = tagP.measureText(tagTxt)
            val pillRect = RectF(pageWidth - margin - tw - 28f, y + 20f, pageWidth - margin - 14f, y + 39f)
            canvas.drawRoundRect(pillRect, 9.5f, 9.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(headerFg, 0.16f) })
            canvas.drawText(tagTxt, pillRect.left + 7f, pillRect.top + 12.5f, tagP)
        }

        y += bannerH + 12f

        // 2. 4 Executive KPI Cards with real sparklines / delta badges
        val kpiGap = 8f
        val kpiW = (contentW - kpiGap * 3f) / 4f
        val kpiH = 74f
        snapshot.kpis.take(4).forEachIndexed { idx, kpi ->
            val left = margin + idx * (kpiW + kpiGap)
            val isHero = idx == 0
            val cBg = if (isHero) heroBg else cardBg
            val cBorder = if (isHero) heroBg else cardBorder
            val fgMain = if (isHero) heroFg else textMain
            val fgSub = withAlpha(fgMain, 0.68f)
            val accent = if (isHero && isDarkHeroText) {
                parseHex("#201F1E")
            } else chartColors[idx % chartColors.size]

            val kpiRadius = if (tpl == DashboardTemplate.POWER_BI) 6f else 10f
            val r = RectF(left, y, left + kpiW, y + kpiH)
            canvas.drawRoundRect(r, kpiRadius, kpiRadius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cBg })
            canvas.drawRoundRect(r, kpiRadius, kpiRadius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = cBorder; style = Paint.Style.STROKE; strokeWidth = 0.9f
            })
            if (!isHero) {
                // Top crisp accent strip
                canvas.drawRoundRect(
                    RectF(left + 10f, y + 1f, left + 36f, y + 3.5f),
                    2f, 2f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
                )
            }

            val lblP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fgSub; textSize = 7.4f; typeface = bodyTypeface }
            val valP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fgMain; textSize = 13.5f; typeface = boldTf }
            val subP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fgSub; textSize = 6.9f; typeface = bodyTypeface }

            canvas.drawText(kpi.title.take(18), left + 9f, y + 17f, lblP)
            canvas.drawText(kpi.value.take(12), left + 9f, y + 37f, valP)
            canvas.drawText(kpi.subtitle.take(20), left + 9f, y + 51f, subP)

            if (kpi.badgeText.isNotBlank()) {
                val bCol = if (isHero && isDarkHeroText) parseHex("#14532D")
                else if (kpi.isPositive) posColor else negColor
                val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bCol; textSize = 6.8f; typeface = boldTf }
                val bw = bp.measureText(kpi.badgeText)
                val br = RectF(left + 9f, y + 56f, left + 19f + bw, y + 68f)
                canvas.drawRoundRect(br, 5f, 5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(bCol, 0.14f) })
                canvas.drawText(kpi.badgeText, br.left + 5f, br.top + 8.6f, bp)
            } else if (kpi.sparkline.size >= 3) {
                drawSparkline(canvas, kpi.sparkline, left + 9f, y + 57f, kpiW - 18f, 11f, accent)
            }
        }
        y += kpiH + 12f

        // 3. Primary Chart Row: Trend Area Chart (left) or full-width Bar Chart
        val mainChart = snapshot.trendChart ?: snapshot.barChart
        if (mainChart != null) {
            val chH = 178f
            drawChartCard(
                canvas = canvas,
                chart = mainChart,
                x = margin,
                y = y,
                w = contentW,
                h = chH,
                cardBg = cardBg,
                cardBorder = cardBorder,
                textMain = textMain,
                textSub = textSub,
                colors = chartColors,
                isDark = tpl.isDark,
                bodyTypeface = bodyTypeface
            )
            y += chH + 12f
        }

        // 4. Secondary Row: Semicircular Data Health Gauge (left) + Donut Ring Share Chart (right)
        val midH = 148f
        val gaugeW = contentW * 0.36f
        val rightGap = 10f
        val donutX = margin + gaugeW + rightGap
        val donutW = contentW - gaugeW - rightGap

        // Left: Radial Quality Gauge card
        val gRect = RectF(margin, y, margin + gaugeW, y + midH)
        canvas.drawRoundRect(gRect, 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardBg })
        canvas.drawRoundRect(gRect, 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cardBorder; style = Paint.Style.STROKE; strokeWidth = 0.9f
        })
        canvas.drawText(
            if (isUrdu) "ڈیٹا کوالٹی" else "Data Health Score",
            margin + 12f, y + 20f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textMain; textSize = 9.8f; typeface = boldTf }
        )
        drawSemicircularGauge(
            canvas = canvas,
            cx = margin + gaugeW / 2f,
            cy = y + 96f,
            radius = 48f,
            score = snapshot.qualityScore,
            accentColor = if (snapshot.qualityScore >= 80) posColor else secondary,
            trackColor = withAlpha(textSub, 0.2f),
            textMain = textMain,
            textSub = textSub,
            boldTf = boldTf,
            bodyTf = bodyTypeface
        )
        val healthFoot = "Completeness: ${String.format(Locale.ROOT, "%.0f%%", snapshot.completenessPercent)}"
        val hfP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textSub; textSize = 7.6f; typeface = bodyTypeface }
        canvas.drawText(healthFoot, margin + gaugeW / 2f - hfP.measureText(healthFoot) / 2f, y + midH - 14f, hfP)

        // Right: Donut Chart (or secondary Bar chart if no donut)
        val secondaryRight = snapshot.donutChart ?: snapshot.barChart?.takeIf { it != mainChart }
        if (secondaryRight != null) {
            drawChartCard(
                canvas = canvas,
                chart = secondaryRight,
                x = donutX,
                y = y,
                w = donutW,
                h = midH,
                cardBg = cardBg,
                cardBorder = cardBorder,
                textMain = textMain,
                textSub = textSub,
                colors = chartColors,
                isDark = tpl.isDark,
                bodyTypeface = bodyTypeface
            )
        } else {
            // Clean metrics overview box when dataset has only 1 numeric col
            val boxRect = RectF(donutX, y, donutX + donutW, y + midH)
            canvas.drawRoundRect(boxRect, 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardBg })
            canvas.drawRoundRect(boxRect, 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = cardBorder; style = Paint.Style.STROKE; strokeWidth = 0.9f
            })
            canvas.drawText(
                "Dataset Summary",
                donutX + 12f, y + 20f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textMain; textSize = 9.8f; typeface = boldTf }
            )
            snapshot.kpis.forEachIndexed { i, k ->
                val ry = y + 42f + i * 24f
                canvas.drawText(k.title, donutX + 14f, ry, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textSub; textSize = 8.4f; typeface = bodyTypeface })
                val vp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primary; textSize = 9f; typeface = boldTf }
                canvas.drawText(k.value, donutX + donutW - 14f - vp.measureText(k.value), ry, vp)
                canvas.drawLine(donutX + 14f, ry + 7f, donutX + donutW - 14f, ry + 7f, Paint().apply { color = withAlpha(textSub, 0.14f); strokeWidth = 0.6f })
            }
        }
        y += midH + 12f

        // 5. Bottom Row: Top Leaderboard Horizontal Bars (left) + Breakdown Table (right)
        val availH = (pageHeight - 38f) - y
        if (availH >= 110f) {
            val botH = min(availH, 210f)
            val hasBoth = snapshot.leaderboard.isNotEmpty() && snapshot.tableRows.isNotEmpty()
            val leftW = if (hasBoth) contentW * 0.44f else contentW
            if (snapshot.leaderboard.isNotEmpty()) {
                drawLeaderboardCard(
                    canvas = canvas,
                    title = snapshot.leaderboardTitle,
                    items = snapshot.leaderboard.take(6),
                    x = margin,
                    y = y,
                    w = leftW,
                    h = botH,
                    cardBg = cardBg,
                    cardBorder = cardBorder,
                    textMain = textMain,
                    textSub = textSub,
                    colors = chartColors,
                    boldTf = boldTf,
                    bodyTf = bodyTypeface
                )
            }
            if (snapshot.tableRows.isNotEmpty() && snapshot.tableColumns.isNotEmpty()) {
                val tx = if (hasBoth) margin + leftW + 10f else margin
                val tw = if (hasBoth) contentW - leftW - 10f else contentW
                drawMiniTableCard(
                    canvas = canvas,
                    columns = snapshot.tableColumns,
                    rows = snapshot.tableRows.take(7),
                    x = tx,
                    y = y,
                    w = tw,
                    h = botH,
                    cardBg = cardBg,
                    cardBorder = cardBorder,
                    headerBg = headerBg,
                    headerFg = headerFg,
                    textMain = textMain,
                    textSub = textSub,
                    primary = primary,
                    isDark = tpl.isDark,
                    boldTf = boldTf,
                    bodyTf = bodyTypeface
                )
            }
        }
    }

    fun drawChartCard(
        canvas: Canvas,
        chart: ChartSpec,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        cardBg: Int,
        cardBorder: Int,
        textMain: Int,
        textSub: Int,
        colors: List<Int>,
        isDark: Boolean,
        bodyTypeface: Typeface
    ) {
        val boldTf = Typeface.create(bodyTypeface, Typeface.BOLD)
        val cardRect = RectF(x, y, x + w, y + h)
        canvas.drawRoundRect(cardRect, 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardBg })
        canvas.drawRoundRect(cardRect, 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cardBorder; style = Paint.Style.STROKE; strokeWidth = 0.9f
        })
        canvas.drawText(
            chart.title.take(48),
            x + 12f, y + 20f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textMain; textSize = 10f; typeface = boldTf }
        )

        val pts = chart.points.take(14)
        if (pts.isEmpty()) return

        when (chart.type) {
            ChartType.LINE -> {
                val plotL = x + 38f
                val plotR = x + w - 16f
                val plotT = y + 36f
                val plotB = y + h - 24f
                val plotW = plotR - plotL
                val plotH = plotB - plotT
                val minY = min(0.0, pts.minOf { it.y })
                val maxY = max(pts.maxOf { it.y }, minY + 1.0)
                val range = maxY - minY
                val lineColor = colors[0]
                val peakColor = colors.getOrElse(1) { lineColor }

                // Horizontal dashed grid + Y-axis labels
                val gridP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = withAlpha(textSub, if (isDark) 0.22f else 0.16f)
                    strokeWidth = 0.8f
                    pathEffect = DashPathEffect(floatArrayOf(5f, 5f), 0f)
                }
                val tickP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textSub; textSize = 6.8f; typeface = bodyTypeface }
                for (g in 0..3) {
                    val gy = plotT + plotH * g / 3f
                    canvas.drawLine(plotL, gy, plotR, gy, gridP)
                    val tickVal = maxY - (range * g / 3.0)
                    val lbl = ValueParsers.formatCompact(tickVal)
                    canvas.drawText(lbl, plotL - tickP.measureText(lbl) - 5f, gy + 2.5f, tickP)
                }

                // Cubic Bezier smooth curve + gradient area fill
                val stepX = if (pts.size > 1) plotW / (pts.size - 1) else plotW
                val coords = pts.mapIndexed { i, p ->
                    val px = plotL + i * stepX
                    val py = plotB - (((p.y - minY) / range).toFloat() * plotH)
                    px to py
                }
                val linePath = Path()
                val areaPath = Path()
                coords.forEachIndexed { i, (px, py) ->
                    if (i == 0) {
                        linePath.moveTo(px, py)
                        areaPath.moveTo(px, plotB)
                        areaPath.lineTo(px, py)
                    } else {
                        val (prevX, prevY) = coords[i - 1]
                        val midX = (prevX + px) / 2f
                        linePath.cubicTo(midX, prevY, midX, py, px, py)
                        areaPath.cubicTo(midX, prevY, midX, py, px, py)
                    }
                }
                areaPath.lineTo(coords.last().first, plotB)
                areaPath.close()

                canvas.drawPath(
                    areaPath,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = LinearGradient(
                            0f, plotT, 0f, plotB,
                            withAlpha(lineColor, if (isDark) 0.36f else 0.24f),
                            withAlpha(lineColor, 0.01f),
                            Shader.TileMode.CLAMP
                        )
                    }
                )
                canvas.drawPath(
                    linePath,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = lineColor; style = Paint.Style.STROKE; strokeWidth = 2.4f; strokeCap = Paint.Cap.ROUND
                    }
                )

                val peakIdx = pts.indices.maxByOrNull { pts[it].y } ?: 0
                coords.forEachIndexed { i, (px, py) ->
                    if (i == peakIdx) {
                        canvas.drawCircle(px, py, 6.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(peakColor, 0.26f) })
                        canvas.drawCircle(px, py, 3.6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = peakColor })
                        // Peak badge pill
                        val peakTxt = "Peak: ${ValueParsers.formatCompact(pts[i].y)}"
                        val pkP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 6.8f; typeface = boldTf }
                        val pw = pkP.measureText(peakTxt)
                        val bx = (px - pw / 2f - 5f).coerceIn(plotL, plotR - pw - 10f)
                        val by = (py - 20f).coerceAtLeast(y + 24f)
                        canvas.drawRoundRect(RectF(bx, by, bx + pw + 10f, by + 13f), 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = lineColor })
                        canvas.drawText(peakTxt, bx + 5f, by + 9.2f, pkP)
                    } else if (pts.size <= 12) {
                        canvas.drawCircle(px, py, 2.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardBg })
                        canvas.drawCircle(px, py, 1.8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = lineColor })
                    }
                    val showLabel = pts.size <= 7 || i == 0 || i == pts.lastIndex || i % 2 == 0
                    if (showLabel) {
                        val xl = pts[i].label.take(7)
                        val xlw = tickP.measureText(xl)
                        val lx = (px - xlw / 2f).coerceIn(x + 6f, x + w - xlw - 6f)
                        canvas.drawText(xl, lx, plotB + 13f, tickP)
                    }
                }
            }

            ChartType.PIE -> {
                val total = max(pts.sumOf { it.y.coerceAtLeast(0.0) }, 1e-6)
                val ringDiameter = min(h - 46f, w * 0.42f).coerceIn(58f, 96f)
                val cx = x + 18f + ringDiameter / 2f
                val cy = y + 30f + (h - 36f) / 2f
                val strokeW = (ringDiameter * 0.22f).coerceIn(10f, 18f)
                val oval = RectF(
                    cx - ringDiameter / 2f + strokeW / 2f,
                    cy - ringDiameter / 2f + strokeW / 2f,
                    cx + ringDiameter / 2f - strokeW / 2f,
                    cy + ringDiameter / 2f - strokeW / 2f
                )
                var startAngle = -90f
                pts.take(6).forEachIndexed { idx, pt ->
                    val sweep = ((pt.y.coerceAtLeast(0.0) / total) * 360.0).toFloat()
                    val arcP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = colors[idx % colors.size]
                        style = Paint.Style.STROKE
                        strokeWidth = strokeW
                        strokeCap = Paint.Cap.BUTT
                    }
                    canvas.drawArc(oval, startAngle, sweep, false, arcP)
                    startAngle += sweep
                }
                val centerP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textMain; textSize = 9.2f; typeface = boldTf }
                val totalStr = ValueParsers.formatCompact(total)
                canvas.drawText(totalStr, cx - centerP.measureText(totalStr) / 2f, cy + 3f, centerP)

                // Crisp percentage legend on the right
                val legX = cx + ringDiameter / 2f + 16f
                val legMaxW = (x + w - 12f) - legX
                val legP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textMain; textSize = 7.6f; typeface = bodyTypeface }
                val pctP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textSub; textSize = 7.6f; typeface = boldTf }
                pts.take(6).forEachIndexed { idx, pt ->
                    val ly = y + 40f + idx * 17f
                    if (ly < y + h - 8f) {
                        val pct = (pt.y.coerceAtLeast(0.0) / total) * 100.0
                        canvas.drawCircle(legX + 3.5f, ly - 2.5f, 3.2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors[idx % colors.size] })
                        val lbl = pt.label.take(if (legMaxW > 110f) 16 else 10)
                        canvas.drawText(lbl, legX + 11f, ly, legP)
                        val pctTxt = String.format(Locale.ROOT, "%.0f%%", pct)
                        canvas.drawText(pctTxt, x + w - 12f - pctP.measureText(pctTxt), ly, pctP)
                    }
                }
            }

            else -> {
                // Rounded vertical column bars with faded background track & value labels
                val bars = pts.take(8)
                val plotL = x + 16f
                val plotR = x + w - 16f
                val plotT = y + 40f
                val plotB = y + h - 22f
                val plotW = plotR - plotL
                val plotH = plotB - plotT
                val maxVal = max(bars.maxOf { it.y }, 1.0)
                val peakIdx = bars.indices.maxByOrNull { bars[it].y } ?: 0
                val gap = 10f
                val barW = ((plotW - gap * (bars.size - 1)) / bars.size).coerceAtLeast(12f)
                val valP = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 7.2f; typeface = boldTf }
                val lblP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textSub; textSize = 7f; typeface = bodyTypeface }

                bars.forEachIndexed { idx, pt ->
                    val left = plotL + idx * (barW + gap)
                    val barH = ((pt.y.coerceAtLeast(0.0) / maxVal).toFloat() * plotH).coerceAtLeast(4f)
                    val c = if (idx == peakIdx) colors[0] else withAlpha(colors[idx % colors.size], if (isDark) 0.85f else 0.78f)
                    // Background track
                    canvas.drawRoundRect(
                        RectF(left, plotT, left + barW, plotB), 5f, 5f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(textSub, if (isDark) 0.14f else 0.08f) }
                    )
                    // Filled bar
                    canvas.drawRoundRect(
                        RectF(left, plotB - barH, left + barW, plotB), 5f, 5f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c }
                    )
                    // Value label above bar
                    val vTxt = ValueParsers.formatCompact(pt.y)
                    valP.color = if (idx == peakIdx) c else textSub
                    val vx = left + barW / 2f - valP.measureText(vTxt) / 2f
                    canvas.drawText(vTxt, vx, (plotB - barH - 4f).coerceAtLeast(y + 32f), valP)

                    // Category label centered under bar
                    val xTxt = pt.label.take(if (barW > 42f) 9 else 6)
                    val xx = left + barW / 2f - lblP.measureText(xTxt) / 2f
                    canvas.drawText(xTxt, xx, plotB + 12f, lblP)
                }
            }
        }
    }

    private fun drawSparkline(
        canvas: Canvas,
        values: List<Double>,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        color: Int
    ) {
        if (values.size < 2) return
        val minV = values.minOrNull() ?: 0.0
        val maxV = max(values.maxOrNull() ?: 1.0, minV + 1.0)
        val range = maxV - minV
        val stepX = w / (values.size - 1)
        val path = Path()
        values.forEachIndexed { idx, v ->
            val px = x + idx * stepX
            val py = y + h - (((v - minV) / range).toFloat() * h)
            if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        canvas.drawPath(
            path,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                style = Paint.Style.STROKE
                strokeWidth = 1.6f
                strokeCap = Paint.Cap.ROUND
            }
        )
    }

    private fun drawSemicircularGauge(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        score: Int,
        accentColor: Int,
        trackColor: Int,
        textMain: Int,
        textSub: Int,
        boldTf: Typeface,
        bodyTf: Typeface
    ) {
        val safe = score.coerceIn(0, 100)
        val oval = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        val strokeW = 12f
        canvas.drawArc(
            oval, 180f, 180f, false,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = trackColor; style = Paint.Style.STROKE; strokeWidth = strokeW; strokeCap = Paint.Cap.ROUND
            }
        )
        canvas.drawArc(
            oval, 180f, 180f * (safe / 100f), false,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentColor; style = Paint.Style.STROKE; strokeWidth = strokeW; strokeCap = Paint.Cap.ROUND
            }
        )
        val valP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textMain; textSize = 18f; typeface = boldTf }
        val vTxt = "$safe%"
        canvas.drawText(vTxt, cx - valP.measureText(vTxt) / 2f, cy - 8f, valP)
        val statusTxt = if (safe >= 85) "Strong" else if (safe >= 70) "Good" else "Review"
        val stP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textSub; textSize = 8f; typeface = bodyTf }
        canvas.drawText(statusTxt, cx - stP.measureText(statusTxt) / 2f, cy + 5f, stP)
    }

    private fun drawLeaderboardCard(
        canvas: Canvas,
        title: String,
        items: List<com.example.model.RankedItem>,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        cardBg: Int,
        cardBorder: Int,
        textMain: Int,
        textSub: Int,
        colors: List<Int>,
        boldTf: Typeface,
        bodyTf: Typeface
    ) {
        val rect = RectF(x, y, x + w, y + h)
        canvas.drawRoundRect(rect, 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardBg })
        canvas.drawRoundRect(rect, 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cardBorder; style = Paint.Style.STROKE; strokeWidth = 0.9f
        })
        canvas.drawText(title.take(26), x + 11f, y + 19f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textMain; textSize = 9.5f; typeface = boldTf })

        val maxV = max(items.maxOfOrNull { it.value } ?: 1.0, 1.0)
        val barMaxW = w - 22f
        val rowStep = ((h - 34f) / items.size.coerceAtLeast(1)).coerceIn(20f, 28f)
        val lblP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textMain; textSize = 7.4f; typeface = bodyTf }
        val valP = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 7.2f; typeface = boldTf }

        items.forEachIndexed { idx, item ->
            val ry = y + 34f + idx * rowStep
            if (ry + 12f > y + h - 4f) return@forEachIndexed
            val c = colors[idx % colors.size]
            canvas.drawText("${idx + 1}. ${item.label.take(18)}", x + 11f, ry, lblP)
            val vStr = "${ValueParsers.formatCompact(item.value)} (${String.format(Locale.ROOT, "%.0f%%", item.sharePercent)})"
            valP.color = c
            canvas.drawText(vStr, x + w - 11f - valP.measureText(vStr), ry, valP)
            val barY = ry + 4f
            canvas.drawRoundRect(
                RectF(x + 11f, barY, x + 11f + barMaxW, barY + 5.5f),
                3f, 3f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(textSub, 0.16f) }
            )
            val fillW = ((item.value.coerceAtLeast(0.0) / maxV).toFloat() * barMaxW).coerceIn(4f, barMaxW)
            canvas.drawRoundRect(
                RectF(x + 11f, barY, x + 11f + fillW, barY + 5.5f),
                3f, 3f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c }
            )
        }
    }

    private fun drawMiniTableCard(
        canvas: Canvas,
        columns: List<String>,
        rows: List<List<String>>,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        cardBg: Int,
        cardBorder: Int,
        headerBg: Int,
        headerFg: Int,
        textMain: Int,
        textSub: Int,
        primary: Int,
        isDark: Boolean,
        boldTf: Typeface,
        bodyTf: Typeface
    ) {
        val rect = RectF(x, y, x + w, y + h)
        canvas.drawRoundRect(rect, 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardBg })
        canvas.drawRoundRect(rect, 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cardBorder; style = Paint.Style.STROKE; strokeWidth = 0.9f
        })

        val colCount = columns.size.coerceAtLeast(1)
        val colWidths = if (colCount == 3) listOf(w * 0.46f, w * 0.30f, w * 0.24f) else List(colCount) { w / colCount }
        val hdrH = 22f
        canvas.drawRoundRect(
            RectF(x + 1f, y + 1f, x + w - 1f, y + hdrH),
            9f, 9f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = headerBg }
        )
        canvas.drawRect(x + 1f, y + 11f, x + w - 1f, y + hdrH, Paint().apply { color = headerBg })

        val hdrP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = headerFg; textSize = 7.4f; typeface = boldTf }
        var cx = x
        columns.forEachIndexed { i, col ->
            val cw = colWidths[i]
            val txt = col.take(14)
            val tx = if (i == 0) cx + 8f else cx + cw - 8f - hdrP.measureText(txt)
            canvas.drawText(txt, tx, y + 14.5f, hdrP)
            cx += cw
        }

        val rowH = ((h - hdrH - 6f) / rows.size.coerceAtLeast(1)).coerceIn(16f, 23f)
        val cellP = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 7.3f; typeface = bodyTf }
        val numP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primary; textSize = 7.3f; typeface = boldTf }

        rows.forEachIndexed { rIdx, row ->
            val ry = y + hdrH + rIdx * rowH
            if (ry + rowH > y + h - 2f) return@forEachIndexed
            if (rIdx % 2 == 1) {
                canvas.drawRect(
                    x + 1f, ry, x + w - 1f, ry + rowH,
                    Paint().apply { color = withAlpha(textSub, if (isDark) 0.08f else 0.06f) }
                )
            }
            cx = x
            row.take(colCount).forEachIndexed { cIdx, cell ->
                val cw = colWidths[cIdx]
                val txt = cell.take(if (cIdx == 0) 16 else 11)
                val p = if (cIdx == 1) numP else { cellP.color = textMain; cellP }
                val tx = if (cIdx == 0) cx + 8f else cx + cw - 8f - p.measureText(txt)
                canvas.drawText(txt, tx, ry + rowH * 0.64f, p)
                cx += cw
            }
        }
    }
}
