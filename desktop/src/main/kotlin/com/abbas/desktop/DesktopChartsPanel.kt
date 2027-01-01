package com.abbas.desktop

import com.example.model.ChartSpec
import com.example.model.ChartType
import com.example.model.DashboardTemplate
import com.example.model.SmartKpiCard
import com.example.workers.ValueParsers
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Dimension
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.Arc2D
import java.awt.geom.Path2D
import java.awt.geom.RoundRectangle2D
import java.util.Locale
import javax.swing.JPanel

class DesktopKpiCardPanel(
    private var kpi: SmartKpiCard,
    private var template: DashboardTemplate,
    private var index: Int
) : JPanel() {
    init {
        isOpaque = false
        preferredSize = Dimension(230, 108)
    }

    fun update(kpi: SmartKpiCard, template: DashboardTemplate, index: Int) {
        this.kpi = kpi
        this.template = template
        this.index = index
        repaint()
    }

    override fun paintComponent(g: Graphics) {
        super.paintComponent(g)
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        val isHero = index == 0
        val bg = parseColor(if (isHero) template.heroCardBgHex else template.cardHex)
        val border = parseColor(if (isHero) template.heroCardBgHex else template.cardBorderHex)
        val fg = parseColor(if (isHero) template.heroCardFgHex else template.textPrimaryHex)
        val sub = parseColor(if (isHero) template.heroCardFgHex else template.textSecondaryHex)
        val accent = parseColor(template.chartPaletteHex[index % template.chartPaletteHex.size])

        g2.color = bg
        g2.fill(RoundRectangle2D.Double(1.0, 1.0, width - 2.0, height - 2.0, 16.0, 16.0))
        g2.color = border
        g2.draw(RoundRectangle2D.Double(1.0, 1.0, width - 2.0, height - 2.0, 16.0, 16.0))

        if (!isHero) {
            g2.color = accent
            g2.fill(RoundRectangle2D.Double(14.0, 2.0, 42.0, 4.0, 4.0, 4.0))
        }

        g2.color = Color(sub.red, sub.green, sub.blue, 210)
        g2.font = Font("Segoe UI", Font.BOLD, 11)
        g2.drawString(kpi.title.take(26), 16, 26)

        g2.color = fg
        var size = 24
        var font = Font("Segoe UI", Font.BOLD, size)
        while (size > 13 && g2.getFontMetrics(font).stringWidth(kpi.value) > width - 32) {
            size -= 1
            font = Font("Segoe UI", Font.BOLD, size)
        }
        g2.font = font
        g2.drawString(kpi.value, 16, 58)

        g2.color = Color(sub.red, sub.green, sub.blue, 200)
        g2.font = Font("Segoe UI", Font.PLAIN, 11)
        g2.drawString(kpi.subtitle.take(30), 16, 82)
        g2.dispose()
    }
}

class DesktopChartCardPanel(
    private var chart: ChartSpec,
    private var template: DashboardTemplate
) : JPanel() {
    init {
        isOpaque = false
        preferredSize = Dimension(420, 270)
    }

    fun update(chart: ChartSpec, template: DashboardTemplate) {
        this.chart = chart
        this.template = template
        repaint()
    }

    override fun paintComponent(g: Graphics) {
        super.paintComponent(g)
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)

        val bg = parseColor(template.cardHex)
        val border = parseColor(template.cardBorderHex)
        val textMain = parseColor(template.textPrimaryHex)
        val textSub = parseColor(template.textSecondaryHex)
        val palette = template.chartPaletteHex.map(::parseColor)

        g2.color = bg
        g2.fill(RoundRectangle2D.Double(1.0, 1.0, width - 2.0, height - 2.0, 16.0, 16.0))
        g2.color = border
        g2.draw(RoundRectangle2D.Double(1.0, 1.0, width - 2.0, height - 2.0, 16.0, 16.0))

        g2.color = textMain
        g2.font = Font("Segoe UI", Font.BOLD, 14)
        g2.drawString(chart.title.take(46), 18, 28)

        g2.color = textSub
        g2.font = Font("Segoe UI", Font.PLAIN, 11)
        g2.drawString("${chart.type.name} • ${chart.yLabel}", 18, 46)

        val pts = chart.points
        if (pts.isEmpty()) {
            g2.drawString("No points available", 18, 84)
            g2.dispose()
            return
        }

        val left = 54
        val top = 62
        val plotW = (width - left - 24).coerceAtLeast(80)
        val plotH = (height - top - 38).coerceAtLeast(60)

        when (chart.type) {
            ChartType.PIE -> drawPie(g2, pts, left, top, plotW, plotH, palette, textMain, textSub)
            ChartType.LINE -> drawLine(g2, pts, left, top, plotW, plotH, palette.first(), textSub, bg)
            else -> drawBars(g2, pts, left, top, plotW, plotH, palette, textSub)
        }
        g2.dispose()
    }

    private fun drawBars(
        g2: Graphics2D,
        pts: List<com.example.model.ChartPoint>,
        left: Int,
        top: Int,
        w: Int,
        h: Int,
        palette: List<Color>,
        textSub: Color
    ) {
        val shown = pts.take(10)
        val maxV = shown.maxOf { it.y }.coerceAtLeast(1e-6)
        g2.color = Color(textSub.red, textSub.green, textSub.blue, 55)
        for (i in 0..3) {
            val gy = top + (h * i / 3.0).toInt()
            g2.drawLine(left, gy, left + w, gy)
        }
        val slotW = w.toDouble() / shown.size.coerceAtLeast(1)
        val barW = (slotW * 0.58).coerceIn(10.0, 42.0)
        shown.forEachIndexed { idx, p ->
            val bh = ((p.y.coerceAtLeast(0.0) / maxV) * (h - 14)).toInt().coerceAtLeast(4)
            val bx = (left + idx * slotW + (slotW - barW) / 2.0).toInt()
            val by = top + h - bh
            g2.color = palette[idx % palette.size]
            g2.fill(RoundRectangle2D.Double(bx.toDouble(), by.toDouble(), barW, bh.toDouble(), 7.0, 7.0))

            g2.color = textSub
            g2.font = Font("Segoe UI", Font.PLAIN, 10)
            val lbl = p.label.take(9)
            g2.drawString(lbl, bx, top + h + 16)
            g2.drawString(ValueParsers.formatCompact(p.y), bx, by - 4)
        }
    }

    private fun drawLine(
        g2: Graphics2D,
        pts: List<com.example.model.ChartPoint>,
        left: Int,
        top: Int,
        w: Int,
        h: Int,
        accent: Color,
        textSub: Color,
        cardBg: Color
    ) {
        val shown = pts.take(18)
        val minV = shown.minOf { it.y }
        val maxV = shown.maxOf { it.y }.let { if (it - minV < 1e-6) minV + 1.0 else it }
        val xs = DoubleArray(shown.size)
        val ys = DoubleArray(shown.size)
        val stepX = if (shown.size > 1) w.toDouble() / (shown.size - 1) else w.toDouble()
        shown.forEachIndexed { idx, p ->
            xs[idx] = left + idx * stepX
            ys[idx] = top + h - ((p.y - minV) / (maxV - minV)) * (h - 16) - 6
        }

        if (shown.size >= 2) {
            val fill = Path2D.Double()
            fill.moveTo(xs.first(), (top + h).toDouble())
            for (i in shown.indices) fill.lineTo(xs[i], ys[i])
            fill.lineTo(xs.last(), (top + h).toDouble())
            fill.closePath()
            g2.paint = GradientPaint(0f, top.toFloat(), Color(accent.red, accent.green, accent.blue, 70), 0f, (top + h).toFloat(), Color(accent.red, accent.green, accent.blue, 5))
            g2.fill(fill)

            val strokePath = Path2D.Double()
            strokePath.moveTo(xs[0], ys[0])
            for (i in 1 until shown.size) strokePath.lineTo(xs[i], ys[i])
            g2.color = accent
            g2.stroke = BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            g2.draw(strokePath)
        }
        shown.forEachIndexed { idx, p ->
            g2.color = accent
            g2.fillOval(xs[idx].toInt() - 4, ys[idx].toInt() - 4, 8, 8)
            g2.color = cardBg
            g2.fillOval(xs[idx].toInt() - 2, ys[idx].toInt() - 2, 4, 4)
            if (idx == 0 || idx == shown.lastIndex || idx % ((shown.size / 4).coerceAtLeast(1)) == 0) {
                g2.color = textSub
                g2.font = Font("Segoe UI", Font.PLAIN, 10)
                g2.drawString(p.label.take(7), xs[idx].toInt() - 12, top + h + 16)
            }
        }
    }

    private fun drawPie(
        g2: Graphics2D,
        pts: List<com.example.model.ChartPoint>,
        left: Int,
        top: Int,
        w: Int,
        h: Int,
        palette: List<Color>,
        textMain: Color,
        textSub: Color
    ) {
        val total = pts.sumOf { it.y.coerceAtLeast(0.0) }.coerceAtLeast(1e-6)
        val size = minOf(h, w / 2).coerceAtLeast(70)
        val px = left - 18
        val py = top + (h - size) / 2
        var angle = 90.0
        pts.forEachIndexed { idx, p ->
            val sweep = -(p.y.coerceAtLeast(0.0) / total) * 360.0
            g2.color = palette[idx % palette.size]
            g2.fill(Arc2D.Double(px.toDouble(), py.toDouble(), size.toDouble(), size.toDouble(), angle, sweep, Arc2D.PIE))
            angle += sweep
        }
        // Donut center
        val inner = (size * 0.54).toInt()
        g2.color = parseColor(template.cardHex)
        g2.fillOval(px + (size - inner) / 2, py + (size - inner) / 2, inner, inner)

        val lx = px + size + 24
        var ly = top + 20
        pts.take(6).forEachIndexed { idx, p ->
            val pct = (p.y / total) * 100.0
            g2.color = palette[idx % palette.size]
            g2.fillRoundRect(lx, ly - 9, 10, 10, 3, 3)
            g2.color = textMain
            g2.font = Font("Segoe UI", Font.PLAIN, 11)
            g2.drawString("${p.label.take(15)} (${String.format(Locale.ROOT, "%.1f%%", pct)})", lx + 16, ly)
            ly += 22
        }
    }
}

private fun parseColor(hex: String): Color = runCatching {
    Color.decode(hex.trim())
}.getOrDefault(Color(0x4F, 0x46, 0xE5))
