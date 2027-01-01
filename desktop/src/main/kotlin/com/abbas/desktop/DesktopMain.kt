package com.abbas.desktop

import com.example.model.ColumnStats
import com.example.model.DashboardTemplate
import com.example.model.DashboardTemplateEngine
import com.example.model.DataChange
import com.example.model.DataFrame
import com.example.model.DataSummary
import com.example.model.PipelineOutput
import com.example.model.WorkerName
import com.example.model.WorkerOptions
import com.example.workers.AccuracyAudit
import com.example.workers.AccuracyAuditReport
import com.example.workers.MlEngine
import com.example.workers.StatisticsWorker
import com.example.workers.ValueParsers
import com.example.workers.WorkerPipeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.awt.BorderLayout
import java.awt.CardLayout
import java.awt.Color
import java.awt.Cursor
import java.awt.Desktop
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Font
import java.awt.GridLayout
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetAdapter
import java.awt.dnd.DropTargetDropEvent
import java.io.File
import java.util.Locale
import javax.imageio.ImageIO
import javax.swing.BorderFactory
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.DefaultListModel
import javax.swing.ImageIcon
import javax.swing.JButton
import javax.swing.JCheckBox
import javax.swing.JComboBox
import javax.swing.JEditorPane
import javax.swing.JFileChooser
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.JList
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.JProgressBar
import javax.swing.JScrollPane
import javax.swing.JSplitPane
import javax.swing.JTable
import javax.swing.JTextArea
import javax.swing.JTextField
import javax.swing.RowFilter
import javax.swing.SwingConstants
import javax.swing.SwingUtilities
import javax.swing.SwingWorker
import javax.swing.UIManager
import javax.swing.border.EmptyBorder
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener
import javax.swing.filechooser.FileNameExtensionFilter
import javax.swing.table.DefaultTableModel
import javax.swing.table.TableRowSorter

private enum class DesktopPage(val id: String, val labelEn: String, val labelUr: String) {
    WORKBENCH("workbench", "Upload & Setup", "اپ لوڈ اور سیٹ اپ"),
    REVIEW("review", "Review & Audit", "جائزہ اور آڈٹ"),
    DASHBOARD("dashboard", "BI Dashboard", "BI ڈیش بورڈ"),
    EXPORT("export", "Export Deliverables", "فائنل ایکسپورٹ"),
    GUIDE("guide", "Guide & Settings", "رہنما اور سیٹنگز")
}

class AbbasiDesktopApp : JFrame("Abbasi Data Studio — Desktop Workbench") {
    private var palette: DesktopPalette = DesktopThemes.Light
    private var isUrdu: Boolean = false
    private var currentPage: DesktopPage = DesktopPage.WORKBENCH

    private var sourceFile: File? = null
    private var sheetNames: List<String> = emptyList()
    private var rawFrame: DataFrame = DataFrame.EMPTY
    private var rawSummary: DataSummary? = null
    private var pipelineOutput: PipelineOutput? = null
    private var auditReport: AccuracyAuditReport? = null
    private var outputFolder: File = File(System.getProperty("user.home"), "Documents/AbbasiDataStudioExports")
    private var runningWorker: SwingWorker<PipelineOutput, Pair<Int, String>>? = null
    @Volatile private var cancelRequested = false

    private val rootCards = CardLayout()
    private val cardsContainer = JPanel(rootCards)
    private val navButtons = linkedMapOf<DesktopPage, JButton>()

    private val statusFileLabel = JLabel("No dataset loaded")
    private val statusMetricsLabel = JLabel("Drop CSV, XLSX, or DOCX")
    private val statusAuditLabel = JLabel("Audit: Pending")

    // Workbench controls
    private val dropZoneTitle = JLabel("Drag & Drop Spreadsheet Here (CSV, TSV, XLSX, DOCX)")
    private val dropZoneSub = JLabel("Or click 'Open File' below • Original file stays locked and untouched")
    private val sheetCombo = JComboBox<String>()
    private val chkDedup = JCheckBox("Remove exact duplicates", true)
    private val chkFormat = JCheckBox("Normalize dates, prices & types", true)
    private val chkDropEmpty = JCheckBox("Trim & drop completely empty rows/columns", true)
    private val chkFillEmpty = JCheckBox("Explicitly fill missing values (Opt-in only)", false)
    private val chkMlLab = JCheckBox("Run Local ML Lab (Regressions & Clusters)", false)
    private val instructionsField = JTextField()
    private val runButton = JButton("Run 9-Stage Studio Pipeline")
    private val cancelButton = JButton("Stop")
    private val progressBar = JProgressBar(0, 100)
    private val logArea = JTextArea()
    private val summaryRowsLbl = JLabel("—")
    private val summaryColsLbl = JLabel("—")
    private val summaryQualityLbl = JLabel("—")
    private val summaryIssuesLbl = JLabel("—")

    // Review controls
    private val auditBanner = JLabel("Run pipeline to inspect data & accuracy verification.")
    private val auditDetailsBtn = JButton("Audit Details")
    private val tableSearchField = JTextField()
    private val chkShowOriginal = JCheckBox("Show Original Source (Read-Only)", false)
    private val dataTableModel: DefaultTableModel = object : DefaultTableModel() {
        override fun isCellEditable(row: Int, column: Int) = false
    }
    private val dataTable = JTable(dataTableModel)
    private var tableSorter: TableRowSorter<DefaultTableModel>? = null
    private val changesListModel = DefaultListModel<String>()
    private val changesList = JList(changesListModel)
    private val warningsContainer = JPanel()
    private var displayedChanges: List<DataChange> = emptyList()

    // Dashboard controls
    private val templateCombo = JComboBox(arrayOf("AUTO") + DashboardTemplate.entries.map { it.name }.toTypedArray())
    private val kpiGrid = JPanel(GridLayout(1, 4, 12, 12))
    private val chartsGrid = JPanel(GridLayout(0, 2, 14, 14))
    private val statsTableModel = object : DefaultTableModel(
        arrayOf("Column", "Count", "Sum", "Mean", "Median", "Min", "Max", "Std Dev"), 0
    ) { override fun isCellEditable(row: Int, column: Int) = false }
    private val statsTable = JTable(statsTableModel)

    // Export controls
    private val projectTitleField = JTextField("Executive_Data_Report")
    private val exportDirField = JTextField(outputFolder.absolutePath)
    private val chkExpXlsx = JCheckBox("Excel Workbook (.xlsx) — Formatted + Pivot + Totals", true)
    private val chkExpCsv = JCheckBox("Cleaned CSV (.csv) — 100% Verified Rows", true)
    private val chkExpPdf = JCheckBox("Vector PDF (.pdf) — Streaming Full Table", true)
    private val chkExpDocx = JCheckBox("Word Report (.docx) — Stats & Changes", true)
    private val chkExpHtml = JCheckBox("Interactive HTML Dashboard (.html)", true)
    private val chkIncData = JCheckBox("Analyzed Data Table", true)
    private val chkIncStats = JCheckBox("Statistical Summary", true)
    private val chkIncPivot = JCheckBox("Pivot Category Summary", true)
    private val chkIncSummary = JCheckBox("Executive Summary Sheet", true)
    private val chkIncLog = JCheckBox("Verified Change Log", true)
    private val exportedFilesModel = DefaultListModel<String>()
    private val exportedFilesList = JList(exportedFilesModel)
    private var lastExportedFiles: List<File> = emptyList()

    // Guide & Settings controls
    private val guidePane = JEditorPane("text/html", "")
    private val btnToggleTheme = JButton("Switch to Dark Theme")
    private val btnToggleLang = JButton("Switch Language: English / اردو")

    init {
        defaultCloseOperation = EXIT_ON_CLOSE
        size = Dimension(1340, 860)
        minimumSize = Dimension(1060, 700)
        setLocationRelativeTo(null)
        loadAppIcon()
        buildLayout()
        applyThemeAndTexts()
        switchTo(DesktopPage.WORKBENCH)
    }

    private fun loadAppIcon() {
        runCatching {
            val stream = AbbasiDesktopApp::class.java.getResourceAsStream("/app_icon.png")
            if (stream != null) iconImage = ImageIO.read(stream)
        }
    }

    private fun buildLayout() {
        contentPane.layout = BorderLayout()
        contentPane.add(buildSidebar(), BorderLayout.WEST)

        cardsContainer.add(buildWorkbenchPage(), DesktopPage.WORKBENCH.id)
        cardsContainer.add(buildReviewPage(), DesktopPage.REVIEW.id)
        cardsContainer.add(buildDashboardPage(), DesktopPage.DASHBOARD.id)
        cardsContainer.add(buildExportPage(), DesktopPage.EXPORT.id)
        cardsContainer.add(buildGuidePage(), DesktopPage.GUIDE.id)
        contentPane.add(cardsContainer, BorderLayout.CENTER)
    }

    private fun buildSidebar(): JPanel {
        val side = JPanel(BorderLayout()).apply {
            preferredSize = Dimension(252, 800)
            border = EmptyBorder(18, 16, 18, 16)
        }
        val topBox = JPanel().apply {
            isOpaque = false
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
        }
        val brandRow = JPanel(FlowLayout(FlowLayout.LEFT, 10, 0)).apply { isOpaque = false }
        runCatching {
            val s = AbbasiDesktopApp::class.java.getResourceAsStream("/app_icon.png")
            if (s != null) {
                val img = ImageIO.read(s).getScaledInstance(36, 36, java.awt.Image.SCALE_SMOOTH)
                brandRow.add(JLabel(ImageIcon(img)))
            }
        }
        val brandTitle = JLabel("<html><b>Abbasi Data Studio</b><br><font size='2' color='#94A3B8'>Windows Desktop 1.0</font></html>").apply {
            foreground = Color.WHITE
            font = Font("Segoe UI", Font.PLAIN, 14)
        }
        brandRow.add(brandTitle)
        brandRow.alignmentX = LEFT_ALIGNMENT
        topBox.add(brandRow)
        topBox.add(Box.createVerticalStrut(16))

        val openBtn = DesktopUi.primaryButton("+ Open Spreadsheet", palette).apply {
            alignmentX = LEFT_ALIGNMENT
            maximumSize = Dimension(220, 42)
            addActionListener { chooseAndLoadFile() }
        }
        topBox.add(openBtn)
        topBox.add(Box.createVerticalStrut(18))

        DesktopPage.entries.forEach { page ->
            val btn = JButton(page.labelEn).apply {
                alignmentX = LEFT_ALIGNMENT
                maximumSize = Dimension(220, 40)
                horizontalAlignment = SwingConstants.LEFT
                isFocusPainted = false
                font = Font("Segoe UI", Font.BOLD, 13)
                cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                border = EmptyBorder(9, 14, 9, 14)
                addActionListener { switchTo(page) }
            }
            navButtons[page] = btn
            topBox.add(btn)
            topBox.add(Box.createVerticalStrut(6))
        }
        side.add(topBox, BorderLayout.NORTH)

        val bottomCard = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            background = Color(0x1E, 0x29, 0x3B)
            border = EmptyBorder(12, 12, 12, 12)
        }
        listOf(statusFileLabel, statusMetricsLabel, statusAuditLabel).forEach { lbl ->
            lbl.foreground = Color(0xE2, 0xE8, 0xF0)
            lbl.font = DesktopUi.FONT_SMALL
            bottomCard.add(lbl)
            bottomCard.add(Box.createVerticalStrut(4))
        }
        side.add(bottomCard, BorderLayout.SOUTH)
        return side
    }

    private fun buildWorkbenchPage(): JPanel {
        val page = JPanel(BorderLayout(16, 16)).apply { border = EmptyBorder(20, 24, 20, 24) }

        val dropZone = JPanel(BorderLayout(10, 6)).apply {
            preferredSize = Dimension(800, 108)
            border = BorderFactory.createCompoundBorder(
                BorderFactory.createDashedBorder(palette.primary, 2f, 5f, 4f, false),
                EmptyBorder(14, 18, 14, 18)
            )
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        }
        val dropTextCol = JPanel().apply {
            isOpaque = false
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            dropZoneTitle.font = Font("Segoe UI", Font.BOLD, 16)
            dropZoneSub.font = DesktopUi.FONT_SMALL
            add(dropZoneTitle)
            add(Box.createVerticalStrut(4))
            add(dropZoneSub)
        }
        val dropActions = JPanel(FlowLayout(FlowLayout.RIGHT, 8, 8)).apply {
            isOpaque = false
            sheetCombo.preferredSize = Dimension(170, 34)
            sheetCombo.isVisible = false
            sheetCombo.addActionListener {
                val selected = sheetCombo.selectedItem as? String
                val f = sourceFile
                if (f != null && selected != null && selected != rawFrame.sheetName) {
                    loadDatasetFile(f, selected)
                }
            }
            val browseBtn = DesktopUi.primaryButton("Open File...", palette).apply {
                addActionListener { chooseAndLoadFile() }
            }
            add(JLabel("Sheet:").apply { isVisible = false })
            add(sheetCombo)
            add(browseBtn)
        }
        dropZone.add(dropTextCol, BorderLayout.CENTER)
        dropZone.add(dropActions, BorderLayout.EAST)
        DropTarget(dropZone, object : DropTargetAdapter() {
            override fun drop(dtde: DropTargetDropEvent) {
                runCatching {
                    dtde.acceptDrop(DnDConstants.ACTION_COPY)
                    @Suppress("UNCHECKED_CAST")
                    val files = dtde.transferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<File>
                    val first = files?.firstOrNull()
                    if (first != null && first.isFile) {
                        SwingUtilities.invokeLater { loadDatasetFile(first, null) }
                    }
                    dtde.dropComplete(true)
                }
            }
        })
        page.add(dropZone, BorderLayout.NORTH)

        // Left: Options & Execution | Right: Profile & Logs
        val leftCard = DesktopUi.cardPanel(palette).apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
        }
        leftCard.add(JLabel("Pipeline Options").apply { font = DesktopUi.FONT_SECTION; alignmentX = LEFT_ALIGNMENT })
        leftCard.add(Box.createVerticalStrut(10))
        listOf(chkDedup, chkFormat, chkDropEmpty, chkFillEmpty, chkMlLab).forEach { cb ->
            cb.isOpaque = false
            cb.font = DesktopUi.FONT_BODY
            cb.alignmentX = LEFT_ALIGNMENT
            leftCard.add(cb)
            leftCard.add(Box.createVerticalStrut(6))
        }
        leftCard.add(Box.createVerticalStrut(10))
        leftCard.add(JLabel("Custom Instructions (e.g., fix negatives, fill median)").apply {
            font = DesktopUi.FONT_BOLD; alignmentX = LEFT_ALIGNMENT
        })
        leftCard.add(Box.createVerticalStrut(6))
        instructionsField.maximumSize = Dimension(Int.MAX_VALUE, 36)
        instructionsField.alignmentX = LEFT_ALIGNMENT
        leftCard.add(instructionsField)
        leftCard.add(Box.createVerticalStrut(16))

        val actionRow = JPanel(FlowLayout(FlowLayout.LEFT, 10, 0)).apply {
            isOpaque = false
            alignmentX = LEFT_ALIGNMENT
            cancelButton.isEnabled = false
            runButton.addActionListener { runPipeline() }
            cancelButton.addActionListener { cancelRequested = true }
            add(runButton)
            add(cancelButton)
        }
        leftCard.add(actionRow)
        leftCard.add(Box.createVerticalStrut(12))
        progressBar.isStringPainted = true
        progressBar.maximumSize = Dimension(Int.MAX_VALUE, 24)
        progressBar.alignmentX = LEFT_ALIGNMENT
        leftCard.add(progressBar)

        val rightCard = DesktopUi.cardPanel(palette).apply { layout = BorderLayout(12, 12) }
        val miniStatsGrid = JPanel(GridLayout(1, 4, 10, 10)).apply { isOpaque = false }
        listOf(
            "Rows" to summaryRowsLbl,
            "Columns" to summaryColsLbl,
            "Quality" to summaryQualityLbl,
            "Detected Issues" to summaryIssuesLbl
        ).forEach { (title, valLbl) ->
            val box = JPanel(BorderLayout(2, 2)).apply {
                border = EmptyBorder(10, 12, 10, 12)
                valLbl.font = Font("Segoe UI", Font.BOLD, 18)
                add(JLabel(title).apply { font = DesktopUi.FONT_SMALL }, BorderLayout.NORTH)
                add(valLbl, BorderLayout.CENTER)
            }
            miniStatsGrid.add(box)
        }
        rightCard.add(miniStatsGrid, BorderLayout.NORTH)

        logArea.isEditable = false
        logArea.font = DesktopUi.FONT_MONO
        logArea.text = "Ready. Load a CSV, TSV, XLSX, or DOCX file to begin.\n"
        rightCard.add(JScrollPane(logArea), BorderLayout.CENTER)

        val split = JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftCard, rightCard).apply {
            resizeWeight = 0.42
            border = null
        }
        page.add(split, BorderLayout.CENTER)
        return page
    }

    private fun buildReviewPage(): JPanel {
        val page = JPanel(BorderLayout(12, 12)).apply { border = EmptyBorder(18, 22, 18, 22) }

        val topBar = JPanel(BorderLayout(10, 10)).apply { isOpaque = false }
        auditBanner.font = DesktopUi.FONT_BOLD
        auditBanner.border = EmptyBorder(10, 14, 10, 14)
        auditBanner.isOpaque = true
        auditDetailsBtn.addActionListener { showAuditDialog() }

        val filterBar = JPanel(FlowLayout(FlowLayout.LEFT, 10, 4)).apply {
            isOpaque = false
            tableSearchField.preferredSize = Dimension(260, 32)
            tableSearchField.document.addDocumentListener(object : DocumentListener {
                override fun insertUpdate(e: DocumentEvent?) = applyTableFilter()
                override fun removeUpdate(e: DocumentEvent?) = applyTableFilter()
                override fun changedUpdate(e: DocumentEvent?) = applyTableFilter()
            })
            chkShowOriginal.isOpaque = false
            chkShowOriginal.addActionListener { refreshReviewTable() }
            add(JLabel("Filter rows:"))
            add(tableSearchField)
            add(chkShowOriginal)
            add(auditDetailsBtn)
        }
        topBar.add(auditBanner, BorderLayout.NORTH)
        topBar.add(filterBar, BorderLayout.SOUTH)
        page.add(topBar, BorderLayout.NORTH)

        DesktopUi.styleTable(dataTable, palette)
        val tableScroll = JScrollPane(dataTable)

        val changesPanel = DesktopUi.cardPanel(palette, 12).apply { layout = BorderLayout(6, 8) }
        val undoBtn = DesktopUi.secondaryButton("Revert / Restore Selected Change", palette).apply {
            addActionListener { toggleSelectedChange() }
        }
        changesPanel.add(JLabel("Change Log (Select to Revert)").apply { font = DesktopUi.FONT_BOLD }, BorderLayout.NORTH)
        changesPanel.add(JScrollPane(changesList), BorderLayout.CENTER)
        changesPanel.add(undoBtn, BorderLayout.SOUTH)

        val warnWrap = DesktopUi.cardPanel(palette, 12).apply { layout = BorderLayout(6, 8) }
        warningsContainer.layout = BoxLayout(warningsContainer, BoxLayout.Y_AXIS)
        warningsContainer.isOpaque = false
        warnWrap.add(JLabel("Actionable Warnings & Fixes").apply { font = DesktopUi.FONT_BOLD }, BorderLayout.NORTH)
        warnWrap.add(JScrollPane(warningsContainer), BorderLayout.CENTER)

        val bottomSplit = JSplitPane(JSplitPane.HORIZONTAL_SPLIT, changesPanel, warnWrap).apply {
            resizeWeight = 0.55
            border = null
        }
        val mainSplit = JSplitPane(JSplitPane.VERTICAL_SPLIT, tableScroll, bottomSplit).apply {
            resizeWeight = 0.64
            border = null
        }
        page.add(mainSplit, BorderLayout.CENTER)
        return page
    }

    private fun buildDashboardPage(): JPanel {
        val page = JPanel(BorderLayout(14, 14)).apply { border = EmptyBorder(18, 22, 18, 22) }
        val topBar = JPanel(FlowLayout(FlowLayout.LEFT, 12, 4)).apply {
            isOpaque = false
            add(JLabel("Dashboard Template:").apply { font = DesktopUi.FONT_BOLD })
            templateCombo.addActionListener { refreshDashboardView() }
            add(templateCombo)
        }
        page.add(topBar, BorderLayout.NORTH)

        val body = JPanel().apply {
            isOpaque = false
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
        }
        kpiGrid.isOpaque = false
        kpiGrid.maximumSize = Dimension(Int.MAX_VALUE, 118)
        body.add(kpiGrid)
        body.add(Box.createVerticalStrut(14))

        chartsGrid.isOpaque = false
        body.add(chartsGrid)
        body.add(Box.createVerticalStrut(14))

        val statsCard = DesktopUi.cardPanel(palette, 12).apply { layout = BorderLayout(6, 8) }
        DesktopUi.styleTable(statsTable, palette)
        statsTable.autoResizeMode = JTable.AUTO_RESIZE_ALL_COLUMNS
        statsCard.add(JLabel("Statistical Summary").apply { font = DesktopUi.FONT_BOLD }, BorderLayout.NORTH)
        statsCard.add(JScrollPane(statsTable).apply { preferredSize = Dimension(800, 210) }, BorderLayout.CENTER)
        body.add(statsCard)

        page.add(JScrollPane(body).apply { border = null }, BorderLayout.CENTER)
        return page
    }

    private fun buildExportPage(): JPanel {
        val page = JPanel(BorderLayout(16, 16)).apply { border = EmptyBorder(20, 24, 20, 24) }
        val formCard = DesktopUi.cardPanel(palette).apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
        }
        formCard.add(JLabel("Export Client-Ready Deliverables").apply { font = DesktopUi.FONT_TITLE; alignmentX = LEFT_ALIGNMENT })
        formCard.add(Box.createVerticalStrut(14))

        formCard.add(JLabel("Project / File Title").apply { font = DesktopUi.FONT_BOLD; alignmentX = LEFT_ALIGNMENT })
        projectTitleField.maximumSize = Dimension(520, 34)
        projectTitleField.alignmentX = LEFT_ALIGNMENT
        formCard.add(projectTitleField)
        formCard.add(Box.createVerticalStrut(10))

        formCard.add(JLabel("Output Folder").apply { font = DesktopUi.FONT_BOLD; alignmentX = LEFT_ALIGNMENT })
        val dirRow = JPanel(FlowLayout(FlowLayout.LEFT, 8, 0)).apply {
            isOpaque = false
            alignmentX = LEFT_ALIGNMENT
            exportDirField.preferredSize = Dimension(420, 34)
            add(exportDirField)
            add(DesktopUi.secondaryButton("Choose...", palette).apply {
                addActionListener { chooseExportDir() }
            })
        }
        formCard.add(dirRow)
        formCard.add(Box.createVerticalStrut(14))

        val colsSplit = JPanel(GridLayout(1, 2, 16, 0)).apply {
            isOpaque = false
            alignmentX = LEFT_ALIGNMENT
        }
        val fmtPanel = JPanel().apply {
            isOpaque = false
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            add(JLabel("Output Formats").apply { font = DesktopUi.FONT_SECTION })
            add(Box.createVerticalStrut(6))
            listOf(chkExpXlsx, chkExpCsv, chkExpPdf, chkExpDocx, chkExpHtml).forEach {
                it.isOpaque = false
                add(it)
            }
        }
        val secPanel = JPanel().apply {
            isOpaque = false
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            add(JLabel("Report Sections").apply { font = DesktopUi.FONT_SECTION })
            add(Box.createVerticalStrut(6))
            listOf(chkIncData, chkIncStats, chkIncPivot, chkIncSummary, chkIncLog).forEach {
                it.isOpaque = false
                add(it)
            }
        }
        colsSplit.add(fmtPanel)
        colsSplit.add(secPanel)
        formCard.add(colsSplit)
        formCard.add(Box.createVerticalStrut(16))

        val btnRow = JPanel(FlowLayout(FlowLayout.LEFT, 10, 0)).apply {
            isOpaque = false
            alignmentX = LEFT_ALIGNMENT
            add(DesktopUi.primaryButton("Export Selected Files", palette).apply {
                addActionListener { performExport() }
            })
            add(DesktopUi.secondaryButton("Open Output Folder", palette).apply {
                addActionListener {
                    val dir = File(exportDirField.text.trim())
                    dir.mkdirs()
                    if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(dir)
                }
            })
            add(DesktopUi.secondaryButton("Open Selected File", palette).apply {
                addActionListener {
                    val idx = exportedFilesList.selectedIndex
                    val target = lastExportedFiles.getOrNull(idx)
                    if (target != null && target.exists() && Desktop.isDesktopSupported()) {
                        Desktop.getDesktop().open(target)
                    }
                }
            })
        }
        formCard.add(btnRow)
        formCard.add(Box.createVerticalStrut(14))
        formCard.add(JLabel("Generated Files").apply { font = DesktopUi.FONT_BOLD; alignmentX = LEFT_ALIGNMENT })
        formCard.add(JScrollPane(exportedFilesList).apply { preferredSize = Dimension(700, 160); alignmentX = LEFT_ALIGNMENT })

        page.add(formCard, BorderLayout.CENTER)
        return page
    }

    private fun buildGuidePage(): JPanel {
        val page = JPanel(BorderLayout(14, 14)).apply { border = EmptyBorder(20, 24, 20, 24) }
        val topBar = JPanel(FlowLayout(FlowLayout.LEFT, 10, 0)).apply {
            isOpaque = false
            btnToggleTheme.addActionListener {
                palette = if (palette.isDark) DesktopThemes.Light else DesktopThemes.Dark
                applyThemeAndTexts()
            }
            btnToggleLang.addActionListener {
                isUrdu = !isUrdu
                applyThemeAndTexts()
            }
            add(btnToggleTheme)
            add(btnToggleLang)
        }
        page.add(topBar, BorderLayout.NORTH)
        guidePane.isEditable = false
        page.add(DesktopUi.cardPanel(palette, 14).apply {
            layout = BorderLayout()
            add(JScrollPane(guidePane).apply { border = null }, BorderLayout.CENTER)
        }, BorderLayout.CENTER)
        return page
    }

    private fun switchTo(page: DesktopPage) {
        currentPage = page
        rootCards.show(cardsContainer, page.id)
        navButtons.forEach { (p, btn) ->
            val selected = p == page
            btn.background = if (selected) palette.primary else Color(0x1E, 0x29, 0x3B)
            btn.foreground = Color.WHITE
            btn.isOpaque = true
        }
    }

    private fun chooseAndLoadFile() {
        val chooser = JFileChooser().apply {
            fileFilter = FileNameExtensionFilter("Spreadsheets & Reports (*.csv, *.tsv, *.xlsx, *.docx)", "csv", "tsv", "xlsx", "docx")
        }
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            loadDatasetFile(chooser.selectedFile, null)
        }
    }

    private fun chooseExportDir() {
        val chooser = JFileChooser(File(exportDirField.text)).apply {
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        }
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            outputFolder = chooser.selectedFile
            exportDirField.text = outputFolder.absolutePath
        }
    }

    private fun loadDatasetFile(file: File, requestedSheet: String?) {
        runCatching {
            val parsed = DesktopFileEngine.loadFile(file, requestedSheet)
            val typed = parsed.frame.copy(columnTypes = ValueParsers.inferColumnTypes(parsed.frame))
            sourceFile = file
            sheetNames = parsed.sheetNames
            rawFrame = typed
            rawSummary = ValueParsers.buildDataSummary(typed)
            pipelineOutput = null
            auditReport = null
            projectTitleField.text = file.nameWithoutExtension.replace(Regex("[^A-Za-z0-9_]+"), "_").ifBlank { "Executive_Data_Report" }

            sheetCombo.removeAllItems()
            parsed.sheetNames.forEach { sheetCombo.addItem(it) }
            sheetCombo.selectedItem = parsed.selectedSheet
            sheetCombo.isVisible = parsed.sheetNames.size > 1

            val s = rawSummary!!
            summaryRowsLbl.text = s.rowCount.toString()
            summaryColsLbl.text = s.colCount.toString()
            summaryQualityLbl.text = "${s.qualityScore}%"
            summaryIssuesLbl.text = "${s.duplicateRows} dup • ${s.emptyCells} blank"
            statusFileLabel.text = file.name.take(26)
            statusMetricsLabel.text = "${s.rowCount} rows × ${s.colCount} cols"
            statusAuditLabel.text = "Audit: Ready to run"
            logArea.append("Loaded '${file.name}' (${parsed.selectedSheet}): ${s.rowCount} rows × ${s.colCount} columns.\n")
            refreshReviewTable()
        }.onFailure { err ->
            JOptionPane.showMessageDialog(this, "Failed to load file: ${err.message}", "Load Error", JOptionPane.ERROR_MESSAGE)
        }
    }

    private fun runPipeline() {
        if (rawFrame.columns.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Please open or drop a dataset file first.", "No Dataset", JOptionPane.INFORMATION_MESSAGE)
            return
        }
        cancelRequested = false
        runButton.isEnabled = false
        cancelButton.isEnabled = true
        progressBar.value = 0

        val selected = WorkerName.entries.toMutableSet()
        if (!chkDedup.isSelected) selected.remove(WorkerName.CLEANING)
        val options = WorkerOptions(
            languageCode = if (isUrdu) "ur" else "en",
            removeDuplicates = chkDedup.isSelected,
            fixPricesAndDates = chkFormat.isSelected,
            fillEmptyCells = chkFillEmpty.isSelected,
            dropEmptyRowsCols = chkDropEmpty.isSelected,
            clientInstructions = instructionsField.text.trim()
        )
        val runMl = chkMlLab.isSelected

        val worker = object : SwingWorker<PipelineOutput, Pair<Int, String>>() {
            override fun doInBackground(): PipelineOutput = runBlocking(Dispatchers.Default) {
                val base = WorkerPipeline.execute(
                    input = rawFrame,
                    selectedWorkers = selected,
                    options = options,
                    isCancelled = { cancelRequested },
                    onProgress = { pct, _, msg ->
                        publish((pct * 100f).toInt().coerceIn(0, 95) to msg)
                    }
                )
                val mlReport = if (runMl && !cancelRequested) {
                    publish(97 to "Running Local ML Lab...")
                    MlEngine.analyze(base.afterFrame)
                } else null
                val withMl = base.copy(mlReport = mlReport)
                val audit = AccuracyAudit.run(withMl)
                withMl.copy(accuracyReport = audit)
            }

            override fun process(chunks: List<Pair<Int, String>>) {
                chunks.forEach { (pct, msg) ->
                    progressBar.value = pct
                    logArea.append("$msg\n")
                }
            }

            override fun done() {
                runButton.isEnabled = true
                cancelButton.isEnabled = false
                runCatching {
                    val out = get()
                    pipelineOutput = out
                    auditReport = out.accuracyReport
                    progressBar.value = 100
                    val quality = ValueParsers.buildDataSummary(out.afterFrame).qualityScore
                    summaryRowsLbl.text = out.afterFrame.rowCount.toString()
                    summaryColsLbl.text = out.afterFrame.colCount.toString()
                    summaryQualityLbl.text = "$quality%"
                    statusMetricsLabel.text = "${out.afterFrame.rowCount} rows • $quality% quality"
                    statusAuditLabel.text = if (auditReport?.allPassed == true) "Audit: VERIFIED" else "Audit: CHECK"
                    logArea.append("Pipeline completed. Output: ${out.afterFrame.rowCount} rows × ${out.afterFrame.colCount} cols.\n")
                    refreshReviewTable()
                    refreshDashboardView()
                    switchTo(DesktopPage.REVIEW)
                }.onFailure { err ->
                    logArea.append("Pipeline error: ${err.message}\n")
                }
            }
        }
        runningWorker = worker
        worker.execute()
    }

    private fun refreshReviewTable() {
        val frame = when {
            chkShowOriginal.isSelected || pipelineOutput == null -> rawFrame
            else -> pipelineOutput!!.afterFrame
        }
        dataTableModel.setDataVector(
            frame.rows.take(5000).map { it.toTypedArray() }.toTypedArray(),
            frame.columns.toTypedArray()
        )
        for (i in 0 until dataTable.columnCount) {
            dataTable.columnModel.getColumn(i).preferredWidth = 135
        }
        tableSorter = TableRowSorter(dataTableModel).also { dataTable.rowSorter = it }
        applyTableFilter()

        changesListModel.clear()
        displayedChanges = pipelineOutput?.changes.orEmpty()
        displayedChanges.forEach { ch ->
            val tag = if (ch.reverted) "[REVERTED] " else "[ACTIVE] "
            changesListModel.addElement("$tag[${ch.worker.labelEn}] ${ch.descriptionEn}")
        }

        warningsContainer.removeAll()
        val warnings = pipelineOutput?.warnings.orEmpty()
        if (warnings.isEmpty()) {
            warningsContainer.add(JLabel("No warnings flagged.").apply { font = DesktopUi.FONT_SMALL })
        } else {
            warnings.forEach { w ->
                val row = JPanel(BorderLayout(8, 4)).apply {
                    isOpaque = false
                    border = EmptyBorder(6, 4, 6, 4)
                    maximumSize = Dimension(Int.MAX_VALUE, 46)
                }
                row.add(JLabel("<html><b>${w.severity}</b>: ${w.message}</html>").apply { font = DesktopUi.FONT_SMALL }, BorderLayout.CENTER)
                if (w.fixable && !w.fixed && w.fixKey.isNotBlank()) {
                    row.add(DesktopUi.secondaryButton("Fix", palette).apply {
                        addActionListener { applyFix(w.fixKey) }
                    }, BorderLayout.EAST)
                }
                warningsContainer.add(row)
            }
        }
        warningsContainer.revalidate()
        warningsContainer.repaint()

        val rep = auditReport
        when {
            rep == null -> {
                auditBanner.text = "Dataset loaded. Run the 9-Stage Pipeline to run Accuracy Verification."
                auditBanner.background = palette.cardAlt
                auditBanner.foreground = palette.text
            }
            rep.allPassed -> {
                auditBanner.text = "ACCURACY VERIFIED (${rep.checks.size}/${rep.checks.size} checks passed • BigDecimal + Kahan sums matched)"
                auditBanner.background = palette.successBg
                auditBanner.foreground = palette.success
            }
            else -> {
                auditBanner.text = "ATTENTION: ${rep.failedChecks.size} accuracy check(s) need review — inspect Audit Details"
                auditBanner.background = palette.warningBg
                auditBanner.foreground = palette.warning
            }
        }
    }

    private fun applyFix(fixKey: String) {
        val out = pipelineOutput ?: return
        val (updatedFrame, change) = WorkerPipeline.applyWarningFix(out.afterFrame, fixKey)
        if (change != null) {
            val stats = StatisticsWorker.run(updatedFrame, WorkerOptions(languageCode = if (isUrdu) "ur" else "en")).stats
            val next = out.copy(
                afterFrame = updatedFrame,
                stats = stats,
                changes = out.changes + change,
                warnings = out.warnings.map { if (it.fixKey == fixKey) it.copy(fixed = true) else it }
            )
            val reAudited = next.copy(accuracyReport = AccuracyAudit.run(next))
            pipelineOutput = reAudited
            auditReport = reAudited.accuracyReport
            refreshReviewTable()
            refreshDashboardView()
        }
    }

    private fun toggleSelectedChange() {
        val out = pipelineOutput ?: return
        val idx = changesList.selectedIndex
        if (idx !in displayedChanges.indices) return
        val updatedChanges = out.changes.mapIndexed { i, ch ->
            if (i == idx) ch.copy(reverted = !ch.reverted) else ch
        }
        val next = out.copy(changes = updatedChanges)
        val audited = next.copy(accuracyReport = AccuracyAudit.run(next))
        pipelineOutput = audited
        auditReport = audited.accuracyReport
        refreshReviewTable()
    }

    private fun applyTableFilter() {
        val q = tableSearchField.text.trim()
        tableSorter?.rowFilter = if (q.isEmpty()) null else RowFilter.regexFilter("(?i)" + Regex.escape(q))
    }

    private fun showAuditDialog() {
        val rep = auditReport
        if (rep == null) {
            JOptionPane.showMessageDialog(this, "Run the pipeline first to generate the Accuracy Audit report.", "Audit Details", JOptionPane.INFORMATION_MESSAGE)
            return
        }
        val text = buildString {
            rep.checks.forEach { c ->
                append(if (c.passed) "[PASS] " else "[FAIL] ").append(c.title).append("\n   ").append(c.detail).append("\n\n")
            }
        }
        val area = JTextArea(text, 16, 60).apply { isEditable = false; font = DesktopUi.FONT_SMALL }
        JOptionPane.showMessageDialog(this, JScrollPane(area), "Dual-Method Accuracy Audit Report", JOptionPane.PLAIN_MESSAGE)
    }

    private fun refreshDashboardView() {
        val out = pipelineOutput ?: return
        val chosen = templateCombo.selectedItem as? String
        val snap = DashboardTemplateEngine.buildSnapshot(
            frame = out.afterFrame,
            analysis = out.analysis,
            stats = out.stats,
            charts = out.charts,
            qualityScoreOverride = ValueParsers.buildDataSummary(out.afterFrame).qualityScore,
            savedTemplateName = chosen,
            mlReport = out.mlReport
        )
        kpiGrid.removeAll()
        snap.kpis.take(4).forEachIndexed { idx, kpi ->
            kpiGrid.add(DesktopKpiCardPanel(kpi, snap.template, idx))
        }
        kpiGrid.revalidate()
        kpiGrid.repaint()

        chartsGrid.removeAll()
        val chartList = listOfNotNull(snap.trendChart, snap.barChart, snap.donutChart, snap.scatterChart)
            .ifEmpty { out.charts.take(4) }
        chartList.forEach { ch ->
            chartsGrid.add(DesktopChartCardPanel(ch, snap.template))
        }
        chartsGrid.revalidate()
        chartsGrid.repaint()

        statsTableModel.rowCount = 0
        out.stats.forEach { s: ColumnStats ->
            val nonSum = ValueParsers.isIdentifierColumn(s.column) || ValueParsers.isNonSummableColumn(s.column)
            statsTableModel.addRow(
                arrayOf<Any>(
                    s.column,
                    s.count,
                    if (nonSum) "—" else ValueParsers.formatExact(s.sum),
                    ValueParsers.formatExact(s.mean),
                    ValueParsers.formatExact(s.median),
                    ValueParsers.formatExact(s.min),
                    ValueParsers.formatExact(s.max),
                    ValueParsers.formatExact(s.stdDev)
                )
            )
        }
    }

    private fun performExport() {
        val out = pipelineOutput
        if (out == null) {
            JOptionPane.showMessageDialog(this, "Run the pipeline first before exporting files.", "Nothing to Export", JOptionPane.INFORMATION_MESSAGE)
            return
        }
        val formats = buildSet {
            if (chkExpXlsx.isSelected) add(DesktopExportFormat.EXCEL)
            if (chkExpCsv.isSelected) add(DesktopExportFormat.CSV)
            if (chkExpPdf.isSelected) add(DesktopExportFormat.PDF)
            if (chkExpDocx.isSelected) add(DesktopExportFormat.WORD)
            if (chkExpHtml.isSelected) add(DesktopExportFormat.HTML)
        }
        if (formats.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Select at least one output format.", "No Format Selected", JOptionPane.WARNING_MESSAGE)
            return
        }
        val tplName = (templateCombo.selectedItem as? String)
        val tpl = DashboardTemplateEngine.resolveTemplate(tplName, out.afterFrame, out.analysis, out.mlReport)
        val options = DesktopExportOptions(
            includeData = chkIncData.isSelected,
            includeStats = chkIncStats.isSelected,
            includePivot = chkIncPivot.isSelected,
            includeSummary = chkIncSummary.isSelected,
            includeChangeLog = chkIncLog.isSelected,
            template = tpl,
            formats = formats
        )
        runCatching {
            val dir = File(exportDirField.text.trim().ifBlank { outputFolder.absolutePath })
            val created = DesktopFileEngine.exportAll(dir, projectTitleField.text, out, options, isUrdu)
            lastExportedFiles = created
            exportedFilesModel.clear()
            created.forEach { f -> exportedFilesModel.addElement("${f.name} (${f.length() / 1024 + 1} KB)") }
            JOptionPane.showMessageDialog(this, "Exported ${created.size} file(s) to:\n${dir.absolutePath}", "Export Complete", JOptionPane.INFORMATION_MESSAGE)
        }.onFailure { err ->
            JOptionPane.showMessageDialog(this, "Export failed: ${err.message}", "Export Error", JOptionPane.ERROR_MESSAGE)
        }
    }

    private fun applyThemeAndTexts() {
        contentPane.background = palette.bg
        guidePane.text = DesktopUi.guidedHtml(isUrdu, palette)
        guidePane.caretPosition = 0
        btnToggleTheme.text = if (palette.isDark) "Switch to Light Theme" else "Switch to Dark Theme"
        btnToggleLang.text = if (isUrdu) "زبان تبدیل کریں: اردو / English" else "Switch Language: English / اردو"
        navButtons.forEach { (page, btn) ->
            btn.text = if (isUrdu) page.labelUr else page.labelEn
        }
        DesktopUi.styleTable(dataTable, palette)
        DesktopUi.styleTable(statsTable, palette)
        refreshReviewTable()
        repaint()
    }
}

fun main() {
    runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
    SwingUtilities.invokeLater {
        AbbasiDesktopApp().isVisible = true
    }
}
