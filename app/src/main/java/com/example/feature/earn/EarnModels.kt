package com.example.feature.earn

import java.util.UUID

enum class OrderStatus(val labelEn: String, val labelUr: String) {
    PENDING("Pending", "باقی"),
    IN_PROGRESS("In Progress", "جاری"),
    PAID("Paid", "وصول شدہ");

    fun next(): OrderStatus = when (this) {
        PENDING -> IN_PROGRESS
        IN_PROGRESS -> PAID
        PAID -> PENDING
    }
}

enum class ServicePackage(val label: String, val suggestedPkr: Long) {
    CLEANING("Data Cleaning & Formatting", 3500),
    DASHBOARD("Excel Dashboard (Live Formulas)", 6000),
    ANALYSIS_REPORT("Full Analysis + PDF/Word Report", 8500),
    POWER_BI("Power BI Kit (CSVs + DAX + Theme)", 9000),
    OCR_CONVERSION("Image / PDF to Excel", 2500),
    SCRIPTS("Python / R Reproducible Scripts", 7000),
    ALL_IN_ONE("All-in-One Complete Delivery", 15000)
}

data class ClientOrder(
    val id: String = UUID.randomUUID().toString().take(10),
    val clientName: String,
    val projectTitle: String,
    val servicePackage: ServicePackage = ServicePackage.CLEANING,
    val amount: Double,
    val currency: String = "PKR",
    val status: OrderStatus = OrderStatus.PENDING,
    val notes: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

data class EarnSummary(
    val totalOrders: Int,
    val paidCount: Int,
    val pendingCount: Int,
    val inProgressCount: Int,
    val totalsByCurrency: Map<String, Double>,
    val paidByCurrency: Map<String, Double>,
    val pendingByCurrency: Map<String, Double>
)

object EarnCalculator {
    fun summarize(orders: List<ClientOrder>): EarnSummary {
        val totalByCurr = linkedMapOf<String, Double>()
        val paidByCurr = linkedMapOf<String, Double>()
        val pendingByCurr = linkedMapOf<String, Double>()
        var paidCount = 0
        var pendingCount = 0
        var inProgressCount = 0

        for (o in orders) {
            val c = o.currency.ifBlank { "PKR" }.uppercase()
            totalByCurr[c] = (totalByCurr[c] ?: 0.0) + o.amount
            when (o.status) {
                OrderStatus.PAID -> {
                    paidCount++
                    paidByCurr[c] = (paidByCurr[c] ?: 0.0) + o.amount
                }
                OrderStatus.IN_PROGRESS -> {
                    inProgressCount++
                    pendingByCurr[c] = (pendingByCurr[c] ?: 0.0) + o.amount
                }
                OrderStatus.PENDING -> {
                    pendingCount++
                    pendingByCurr[c] = (pendingByCurr[c] ?: 0.0) + o.amount
                }
            }
        }
        return EarnSummary(
            totalOrders = orders.size,
            paidCount = paidCount,
            pendingCount = pendingCount,
            inProgressCount = inProgressCount,
            totalsByCurrency = totalByCurr,
            paidByCurrency = paidByCurr,
            pendingByCurrency = pendingByCurr
        )
    }
}
