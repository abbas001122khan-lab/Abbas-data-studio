package com.abbas.desktop

import java.awt.Color
import java.awt.Component
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Font
import javax.swing.BorderFactory
import javax.swing.JButton
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JTable
import javax.swing.border.EmptyBorder
import javax.swing.table.DefaultTableCellRenderer

data class DesktopPalette(
    val isDark: Boolean,
    val bg: Color,
    val sidebar: Color,
    val card: Color,
    val cardAlt: Color,
    val border: Color,
    val text: Color,
    val textMuted: Color,
    val primary: Color,
    val primaryHover: Color,
    val primaryText: Color,
    val success: Color,
    val successBg: Color,
    val warning: Color,
    val warningBg: Color,
    val danger: Color,
    val dangerBg: Color,
    val selectionBg: Color
)

object DesktopThemes {
    val Light = DesktopPalette(
        isDark = false,
        bg = Color(0xF4, 0xF6, 0xFB),
        sidebar = Color(0x16, 0x1D, 0x31),
        card = Color(0xFF, 0xFF, 0xFF),
        cardAlt = Color(0xF8, 0xFA, 0xFC),
        border = Color(0xE2, 0xE8, 0xF0),
        text = Color(0x0F, 0x17, 0x2A),
        textMuted = Color(0x64, 0x74, 0x8B),
        primary = Color(0x4F, 0x46, 0xE5),
        primaryHover = Color(0x43, 0x38, 0xCA),
        primaryText = Color(0xFF, 0xFF, 0xFF),
        success = Color(0x05, 0x96, 0x69),
        successBg = Color(0xEC, 0xFD, 0xF5),
        warning = Color(0xD9, 0x77, 0x06),
        warningBg = Color(0xFF, 0xFB, 0xEB),
        danger = Color(0xDC, 0x26, 0x26),
        dangerBg = Color(0xFE, 0xF2, 0xF2),
        selectionBg = Color(0xE0, 0xE7, 0xFF)
    )

    val Dark = DesktopPalette(
        isDark = true,
        bg = Color(0x0B, 0x11, 0x20),
        sidebar = Color(0x0F, 0x17, 0x2A),
        card = Color(0x16, 0x20, 0x32),
        cardAlt = Color(0x1E, 0x29, 0x3B),
        border = Color(0x2A, 0x39, 0x52),
        text = Color(0xF1, 0xF5, 0xF9),
        textMuted = Color(0x94, 0xA3, 0xB8),
        primary = Color(0x63, 0x66, 0xF1),
        primaryHover = Color(0x4F, 0x46, 0xE5),
        primaryText = Color(0xFF, 0xFF, 0xFF),
        success = Color(0x34, 0xD3, 0x99),
        successBg = Color(0x06, 0x4E, 0x3B),
        warning = Color(0xFB, 0xBF, 0x24),
        warningBg = Color(0x45, 0x1A, 0x03),
        danger = Color(0xFB, 0x71, 0x85),
        dangerBg = Color(0x4C, 0x05, 0x19),
        selectionBg = Color(0x31, 0x2E, 0x81)
    )
}

object DesktopUi {
    val FONT_TITLE = Font("Segoe UI", Font.BOLD, 22)
    val FONT_SECTION = Font("Segoe UI", Font.BOLD, 15)
    val FONT_BODY = Font("Segoe UI", Font.PLAIN, 13)
    val FONT_BOLD = Font("Segoe UI", Font.BOLD, 13)
    val FONT_SMALL = Font("Segoe UI", Font.PLAIN, 12)
    val FONT_MONO = Font("Consolas", Font.PLAIN, 12)

    fun cardPanel(p: DesktopPalette, padding: Int = 18): JPanel = JPanel().apply {
        background = p.card
        border = BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(p.border, 1),
            EmptyBorder(padding, padding, padding, padding)
        )
    }

    fun primaryButton(text: String, p: DesktopPalette): JButton = JButton(text).apply {
        font = FONT_BOLD
        background = p.primary
        foreground = p.primaryText
        isFocusPainted = false
        isOpaque = true
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        border = EmptyBorder(10, 18, 10, 18)
    }

    fun secondaryButton(text: String, p: DesktopPalette): JButton = JButton(text).apply {
        font = FONT_BOLD
        background = p.cardAlt
        foreground = p.text
        isFocusPainted = false
        isOpaque = true
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        border = BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(p.border, 1),
            EmptyBorder(8, 14, 8, 14)
        )
    }

    fun styleTable(table: JTable, p: DesktopPalette) {
        table.background = p.card
        table.foreground = p.text
        table.gridColor = p.border
        table.selectionBackground = p.selectionBg
        table.selectionForeground = p.text
        table.rowHeight = 28
        table.font = FONT_SMALL
        table.autoResizeMode = JTable.AUTO_RESIZE_OFF
        table.fillsViewportHeight = true
        table.tableHeader.apply {
            background = p.cardAlt
            foreground = p.text
            font = FONT_BOLD
            preferredSize = Dimension(width, 32)
            reorderingAllowed = false
        }
        table.setDefaultRenderer(Any::class.java, object : DefaultTableCellRenderer() {
            override fun getTableCellRendererComponent(
                t: JTable,
                value: Any?,
                isSelected: Boolean,
                hasFocus: Boolean,
                row: Int,
                column: Int
            ): Component {
                val c = super.getTableCellRendererComponent(t, value, isSelected, hasFocus, row, column) as JLabel
                c.border = EmptyBorder(0, 8, 0, 8)
                if (!isSelected) {
                    c.background = if (row % 2 == 0) p.card else p.cardAlt
                    c.foreground = p.text
                }
                return c
            }
        })
    }

    fun guidedHtml(isUrdu: Boolean, p: DesktopPalette): String {
        val bg = "#%02x%02x%02x".format(p.card.red, p.card.green, p.card.blue)
        val fg = "#%02x%02x%02x".format(p.text.red, p.text.green, p.text.blue)
        val muted = "#%02x%02x%02x".format(p.textMuted.red, p.textMuted.green, p.textMuted.blue)
        val accent = "#%02x%02x%02x".format(p.primary.red, p.primary.green, p.primary.blue)
        val dir = if (isUrdu) "rtl" else "ltr"
        val body = if (isUrdu) {
            """
            <h2 style="color:$accent">عباسی ڈیٹا اسٹوڈیو — ونڈوز ڈیسک ٹاپ گائیڈ</h2>
            <p>یہ ڈیسک ٹاپ ورژن آپ کے لیپ ٹاپ یا کمپیوٹر پر بڑی اسکرین، ڈریگ اینڈ ڈراپ، اور مکمل آڈٹ کے ساتھ تیز ترین ڈیٹا کلیننگ اور BI رپورٹس تیار کرتا ہے۔</p>
            <h3>مرحلہ 1: فائل لوڈ کریں</h3>
            <p><b>Open Spreadsheet</b> دبائیں یا کوئی بھی <code>CSV</code>، <code>TSV</code>، <code>XLSX</code> (ملٹی شیٹ سپورٹ) یا <code>DOCX</code> فائل ونڈو میں ڈریگ کریں۔ آپ کی اصل فائل کبھی تبدیل نہیں ہوتی۔</p>
            <h3>مرحلہ 2: پائپ لائن چلائیں</h3>
            <p>ڈپلیکیٹس ہٹانے، قیمتیں/تاریخیں درست کرنے اور خالی قطاریں صاف کرنے کے لیے <b>Run 9-Stage Studio Pipeline</b> دبائیں۔ <i>Fill Empty Cells</i> اور <i>ML Lab</i> اختیاری رکھے گئے ہیں تاکہ کوئی فرضی ڈیٹا شامل نہ ہو۔</p>
            <h3>مرحلہ 3: جائزہ اور Accuracy Audit</h3>
            <p><b>Review &amp; Audit</b> ٹیب میں <b>Cleaned</b> اور <b>Original</b> ڈیٹا کا موازنہ کریں۔ ہر تبدیلی کو Undo کیا جا سکتا ہے، اور <b>Accuracy Audit</b> تمام ٹوٹلز کو BigDecimal اور Kahan دونوں طریقوں سے چیک کرتا ہے۔</p>
            <h3>مرحلہ 4: ڈیش بورڈ اور ایکسپورٹ</h3>
            <p><b>BI Dashboard</b> میں مختلف تھیمز منتخب کریں اور <b>Export Deliverables</b> سے <b>Excel (.xlsx)</b>، <b>CSV</b>، <b>Vector PDF</b>، <b>Word (.docx)</b> اور <b>Interactive HTML</b> فائلیں بنائیں۔</p>
            """.trimIndent()
        } else {
            """
            <h2 style="color:$accent">Abbasi Data Studio — Windows Desktop Guide</h2>
            <p>Built for laptop and desktop workflows with side-by-side workspace panes, drag-and-drop ingestion, exact math audits, and one-click client deliverables.</p>
            <h3>1. Load Your Dataset</h3>
            <p>Click <b>Open File</b> or drag and drop any <code>.csv</code>, <code>.tsv</code>, <code>.xlsx</code> (with multi-sheet picker), or <code>.docx</code> file directly into the window. Your original source file is locked and never modified.</p>
            <h3>2. Run the 9-Stage Pipeline</h3>
            <p>Configure options (<i>Remove Duplicates</i>, <i>Normalize Formatting</i>, optional <i>Fill Missing</i>, optional <i>ML Lab</i>) and add plain instructions like <code>remove blank rows</code> or <code>fix negatives</code>. Click <b>Run 9-Stage Studio Pipeline</b>.</p>
            <h3>3. Inspect Review &amp; Accuracy Audit</h3>
            <p>Switch cleanly between <b>Cleaned</b> and <b>Original</b> data tables, revert individual changes if needed, apply explicit warning fixes (<i>Fill Median</i>, <i>Fill Mode</i>, <i>Clear Formula Errors</i>), and verify every numeric total via the dual-method <b>BigDecimal + Kahan</b> audit gate.</p>
            <h3>4. Interactive BI Dashboard &amp; Client Deliverables</h3>
            <p>Preview KPI cards, charts, and column statistics across multiple executive templates. Export client-ready <b>Excel (.xlsx)</b> (with cached formula totals &amp; Pivot Summary), <b>Cleaned CSV</b>, <b>Vector PDF</b>, <b>Word (.docx)</b>, and <b>Interactive HTML</b> reports.</p>
            """.trimIndent()
        }
        return """<html><body dir="$dir" style="font-family:'Segoe UI',sans-serif;background:$bg;color:$fg;margin:8px 12px;line-height:1.55">$body<p style="color:$muted;margin-top:16px">Version 1.0.0 • Offline JVM Engine</p></body></html>"""
    }
}
