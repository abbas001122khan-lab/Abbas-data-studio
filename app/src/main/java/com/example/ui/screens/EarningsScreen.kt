package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.model.ProjectStatus
import com.example.model.StudioProject
import com.example.ui.components.EarningsTrendChart
import com.example.ui.components.StatusPill
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioMetricTile
import com.example.ui.components.StudioResponsiveContainer
import com.example.ui.components.StudioWindowSize
import com.example.ui.theme.StudioTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun EarningsScreen(
    projects: List<StudioProject>,
    onUpdateAmount: (String, Double) -> Unit
) {
    val strings = StudioTheme.strings
    var editingProject by remember { mutableStateOf<StudioProject?>(null) }
    var editedText by remember { mutableStateOf("") }

    val totalEarned = remember(projects) {
        projects.filter { it.status == ProjectStatus.COMPLETED || it.status == ProjectStatus.ARCHIVED }
            .sumOf { it.amountUsd }
    }
    val pendingAmount = remember(projects) {
        projects.filter { it.status == ProjectStatus.IN_PROGRESS || it.status == ProjectStatus.DRAFT }
            .sumOf { it.amountUsd }
    }
    val completedCount = remember(projects) {
        projects.count { it.status == ProjectStatus.COMPLETED || it.status == ProjectStatus.ARCHIVED }
    }

    val thisMonthEarned = remember(projects) {
        val nowCal = Calendar.getInstance()
        val curY = nowCal.get(Calendar.YEAR)
        val curM = nowCal.get(Calendar.MONTH)
        projects.filter { it.status == ProjectStatus.COMPLETED || it.status == ProjectStatus.ARCHIVED }
            .filter {
                val c = Calendar.getInstance().apply { timeInMillis = it.completedAt ?: it.updatedAt }
                c.get(Calendar.YEAR) == curY && c.get(Calendar.MONTH) == curM
            }.sumOf { it.amountUsd }
    }

    val last6Months = remember(projects) {
        val fmt = SimpleDateFormat("MMM", Locale.ROOT)
        val cal = Calendar.getInstance()
        val buckets = linkedMapOf<String, Double>()
        for (i in 5 downTo 0) {
            val c = (cal.clone() as Calendar).apply { add(Calendar.MONTH, -i) }
            val key = "${c.get(Calendar.YEAR)}-${c.get(Calendar.MONTH)}"
            buckets[key] = 0.0
        }
        projects.filter { it.status == ProjectStatus.COMPLETED || it.status == ProjectStatus.ARCHIVED }
            .forEach { p ->
                val c = Calendar.getInstance().apply { timeInMillis = p.completedAt ?: p.updatedAt }
                val key = "${c.get(Calendar.YEAR)}-${c.get(Calendar.MONTH)}"
                if (buckets.containsKey(key)) {
                    buckets[key] = (buckets[key] ?: 0.0) + p.amountUsd
                }
            }
        buckets.entries.map { (ym, amt) ->
            val parts = ym.split("-")
            val c = Calendar.getInstance().apply {
                set(Calendar.YEAR, parts[0].toInt())
                set(Calendar.MONTH, parts[1].toInt())
                set(Calendar.DAY_OF_MONTH, 1)
            }
            fmt.format(Date(c.timeInMillis)) to amt
        }
    }

    StudioResponsiveContainer(maxContentWidth = 1280.dp) { windowSize, _ ->
        if (windowSize == StudioWindowSize.EXPANDED) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.45f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(text = strings.earningsTitle, style = MaterialTheme.typography.headlineMedium)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StudioMetricTile(
                            label = strings.totalEarned,
                            value = "$${String.format("%.0f", totalEarned)}",
                            accent = StudioTheme.colors.success,
                            icon = Icons.Outlined.AccountBalanceWallet,
                            modifier = Modifier.weight(1f)
                        )
                        StudioMetricTile(
                            label = strings.thisMonth,
                            value = "$${String.format("%.0f", thisMonthEarned)}",
                            accent = MaterialTheme.colorScheme.primary,
                            icon = Icons.Outlined.CalendarMonth,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StudioMetricTile(
                            label = strings.completedOrders,
                            value = completedCount.toString(),
                            accent = MaterialTheme.colorScheme.secondary,
                            icon = Icons.Outlined.CheckCircle,
                            modifier = Modifier.weight(1f)
                        )
                        StudioMetricTile(
                            label = strings.pendingPayments,
                            value = "$${String.format("%.0f", pendingAmount)}",
                            accent = StudioTheme.colors.warning,
                            icon = Icons.Outlined.Schedule,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    EarningsTrendChart(points = last6Months)
                }

                LazyColumn(
                    modifier = Modifier
                        .weight(0.55f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    item {
                        Text(
                            text = strings.perProjectEarnings,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                    if (projects.isEmpty()) {
                        item {
                            StudioCard {
                                Text(
                                    "Add a project to start tracking Fiverr earnings and monthly trends.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(projects, key = { it.id }) { p ->
                            StudioCard(
                                onClick = {
                                    editingProject = p
                                    editedText = if (p.amountUsd == 0.0) "" else String.format(Locale.ROOT, "%.0f", p.amountUsd)
                                },
                                contentPadding = PaddingValues(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(p.clientName, style = MaterialTheme.typography.titleMedium)
                                        Spacer(Modifier.height(4.dp))
                                        StatusPill(p.status)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "$${String.format("%.0f", p.amountUsd)}",
                                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                            color = StudioTheme.colors.success
                                        )
                                        IconButton(
                                            onClick = {
                                                editingProject = p
                                                editedText = String.format(Locale.ROOT, "%.0f", p.amountUsd)
                                            }
                                        ) {
                                            Icon(Icons.Outlined.Edit, contentDescription = strings.editAmountTitle)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text(text = strings.earningsTitle, style = MaterialTheme.typography.headlineMedium)
                }

                // Unified KPI 2x2 grid
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            StudioMetricTile(
                                label = strings.totalEarned,
                                value = "$${String.format("%.0f", totalEarned)}",
                                accent = StudioTheme.colors.success,
                                icon = Icons.Outlined.AccountBalanceWallet,
                                modifier = Modifier.weight(1f)
                            )
                            StudioMetricTile(
                                label = strings.thisMonth,
                                value = "$${String.format("%.0f", thisMonthEarned)}",
                                accent = MaterialTheme.colorScheme.primary,
                                icon = Icons.Outlined.CalendarMonth,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            StudioMetricTile(
                                label = strings.completedOrders,
                                value = completedCount.toString(),
                                accent = MaterialTheme.colorScheme.secondary,
                                icon = Icons.Outlined.CheckCircle,
                                modifier = Modifier.weight(1f)
                            )
                            StudioMetricTile(
                                label = strings.pendingPayments,
                                value = "$${String.format("%.0f", pendingAmount)}",
                                accent = StudioTheme.colors.warning,
                                icon = Icons.Outlined.Schedule,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                item {
                    EarningsTrendChart(points = last6Months)
                }

                item {
                    Text(
                        text = strings.perProjectEarnings,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }

                if (projects.isEmpty()) {
                    item {
                        StudioCard {
                            Text(
                                "Add a project to start tracking Fiverr earnings and monthly trends.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(projects, key = { it.id }) { p ->
                        StudioCard(
                            onClick = {
                                editingProject = p
                                editedText = if (p.amountUsd == 0.0) "" else String.format(Locale.ROOT, "%.0f", p.amountUsd)
                            },
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(p.clientName, style = MaterialTheme.typography.titleMedium)
                                    Spacer(Modifier.height(4.dp))
                                    StatusPill(p.status)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "$${String.format("%.0f", p.amountUsd)}",
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                        color = StudioTheme.colors.success
                                    )
                                    IconButton(
                                        onClick = {
                                            editingProject = p
                                            editedText = String.format(Locale.ROOT, "%.0f", p.amountUsd)
                                        }
                                    ) {
                                        Icon(Icons.Outlined.Edit, contentDescription = strings.editAmountTitle)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingProject?.let { proj ->
        AlertDialog(
            onDismissRequest = { editingProject = null },
            title = { Text("${strings.editAmountTitle}\n${proj.clientName}") },
            text = {
                OutlinedTextField(
                    value = editedText,
                    onValueChange = { editedText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    singleLine = true,
                    prefix = { Text("$") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val value = editedText.toDoubleOrNull() ?: 0.0
                    onUpdateAmount(proj.id, value)
                    editingProject = null
                }) { Text(strings.saveBtn) }
            },
            dismissButton = {
                TextButton(onClick = { editingProject = null }) { Text(strings.cancelBtn) }
            }
        )
    }
}

