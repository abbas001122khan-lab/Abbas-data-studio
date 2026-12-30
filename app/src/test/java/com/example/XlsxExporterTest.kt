package com.example

import com.example.data.parsers.ExcelHeaderTheme
import com.example.data.parsers.StyledExcelSheet
import com.example.data.parsers.XlsxParser
import com.example.model.DataFrame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile

class XlsxExporterTest {

    @Test
    fun writesExecutiveStyledWorkbookWithFormulasFreezeFilterAndAutoFit() {
        val tempFile = File.createTempFile("exec_test_", ".xlsx")
        try {
            val df = DataFrame(
                columns = listOf("Category", "Units", "Revenue ($)", "Margin %"),
                rows = listOf(
                    listOf("Electronics", "12", "$1200.50", "24.5%"),
                    listOf("Apparel", "8", "$450.00", "31.0%"),
                    listOf("Home", "15", "$980.25", "18.2%")
                ),
                sheetName = "Cleaned Data"
            )
            XlsxParser.writeExecutiveWorkbook(
                tempFile,
                listOf(
                    StyledExcelSheet(
                        name = "Cleaned Data",
                        frame = df,
                        headerTheme = ExcelHeaderTheme.NAVY,
                        titleBanner = "Executive Sales Report",
                        subtitleBanner = "FY 2026 Summary",
                        enableAutoFilter = true,
                        enableFreezeHeader = true,
                        addTotalsRow = true,
                        enableConditionalFormatting = true
                    )
                )
            )
            assertTrue("Workbook should be non-empty", tempFile.length() > 1000L)

            ZipFile(tempFile).use { zip ->
                val stylesXml = zip.getInputStream(zip.getEntry("xl/styles.xml")).bufferedReader().readText()
                val sheetXml = zip.getInputStream(zip.getEntry("xl/worksheets/sheet1.xml")).bufferedReader().readText()

                assertTrue("Styles should define custom numFmts", stylesXml.contains("<numFmts"))
                assertTrue("Styles should define currency format", stylesXml.contains("#,##0.00"))
                assertTrue("Styles should define percent format", stylesXml.contains("0.0%"))
                assertTrue("Styles should define header navy fill", stylesXml.contains("FF1F4E79"))
                assertTrue("Styles should define zebra row fill", stylesXml.contains("FFF4F7FA"))
                assertTrue("Styles should define double-bottom totals border", stylesXml.contains("""style="double""""))

                assertTrue("Sheet should freeze header pane", sheetXml.contains("""state="frozen""""))
                assertTrue("Sheet should define auto-fit cols", sheetXml.contains("""customWidth="1""""))
                assertTrue("Sheet should include title banner", sheetXml.contains("Executive Sales Report"))
                assertTrue("Sheet should merge title banner", sheetXml.contains("<mergeCells"))
                assertTrue("Sheet should include AutoFilter", sheetXml.contains("<autoFilter"))
                assertTrue("Sheet should include live SUM formula", sheetXml.contains("<f>SUM("))
                assertTrue("Sheet should include live AVERAGE formula", sheetXml.contains("<f>AVERAGE("))
                assertTrue("Sheet should include conditional formatting", sheetXml.contains("<conditionalFormatting"))
                assertTrue("Sheet should include landscape print setup", sheetXml.contains("""orientation="landscape""""))
            }
        } finally {
            tempFile.delete()
        }
    }
}
