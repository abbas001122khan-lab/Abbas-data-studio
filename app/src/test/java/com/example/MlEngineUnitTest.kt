package com.example

import com.example.model.DataFrame
import com.example.workers.MlEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MlEngineUnitTest {

    @Test
    fun analyzesCorrelationRegressionClusteringAndAnomaly() {
        val rows = listOf(
            listOf("10", "22", "100"),
            listOf("12", "26", "110"),
            listOf("14", "30", "120"),
            listOf("20", "42", "200"),
            listOf("22", "46", "210"),
            listOf("24", "50", "220"),
            listOf("40", "82", "400"),
            listOf("42", "86", "410"),
            listOf("44", "90", "420"),
            listOf("46", "94", "430"),
            listOf("48", "98", "440"),
            listOf("50", "102", "450")
        )
        val df = DataFrame(listOf("ad_spend", "orders", "revenue"), rows)
        val report = MlEngine.analyze(df)

        assertEquals(3, report.numericColumnsAnalyzed.size)
        assertTrue(report.correlations.isNotEmpty())
        assertTrue("Expected strong positive correlation", report.correlations.first().r > 0.98)

        val reg = report.regression
        assertNotNull(reg)
        assertTrue("Expected near-perfect R² > 0.98, got ${reg!!.rSquared}", reg.rSquared > 0.98)

        val cl = report.clustering
        assertNotNull(cl)
        assertEquals(3, cl!!.clusters.size)
        assertEquals(12, cl.clusters.sumOf { it.count })

        assertTrue("Expected >= 8 ML models evaluated, got ${report.modelComparison.size}", report.modelComparison.size >= 8)
        val rec = report.recommendedModel
        assertNotNull("Expected #1 recommended model", rec)
        assertEquals(1, rec!!.rank)
        assertTrue(rec.isRecommended)
        assertTrue("Recommended model should have high R², got ${rec.rSquared}", rec.rSquared > 0.85)
        assertTrue(report.recommendationReasonEn.isNotBlank())
        assertTrue(report.recommendationReasonUr.isNotBlank())
        assertTrue(report.datasetSignalsEn.isNotEmpty())
    }
}
