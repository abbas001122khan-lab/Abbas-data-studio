package com.example.feature.earn

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.StudioMath
import com.example.ui.theme.StudioTheme

@Composable
fun EarnScreen(
    orders: List<ClientOrder>,
    isUrdu: Boolean,
    onAddOrder: (ClientOrder) -> Unit,
    onCycleStatus: (String) -> Unit,
    onDeleteOrder: (String) -> Unit
) {
    var statusFilter by remember { mutableStateOf<OrderStatus?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val summary = remember(orders) { EarnCalculator.summarize(orders) }
    val filtered = remember(orders, statusFilter) {
        if (statusFilter == null) orders else orders.filter { it.status == statusFilter }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Revenue Summary Hero Card
        item {
            Surface(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                if (StudioTheme.colors.isDark) listOf(Color(0xFF064E3B), Color(0xFF047857))
                                else listOf(Color(0xFF047857), Color(0xFF10B981))
                            )
                        )
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    if (isUrdu) "کمائی اور کلائنٹ آرڈرز" else "Earn & Client Studio",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = Color.White
                                )
                                Text(
                                    if (isUrdu) "اپنے پیڈ کلائنٹ کام اور آمدنی ٹریک کریں" else "Track paid client orders, pending invoices & rates",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.85f)
                                )
                            }
                            Icon(
                                Icons.Outlined.Payments,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            EarnStatPill(
                                label = if (isUrdu) "وصول شدہ" else "Paid",
                                value = formatCurrencyMap(summary.paidByCurrency),
                                modifier = Modifier.weight(1f)
                            )
                            EarnStatPill(
                                label = if (isUrdu) "باقی / جاری" else "Pending",
                                value = formatCurrencyMap(summary.pendingByCurrency),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // Add New Order CTA
        item {
            Button(
                onClick = { showAddDialog = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("earn_add_order_button")
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isUrdu) "نیا کلائنٹ آرڈر شامل کریں" else "Add Client Order")
            }
        }

        // Status Filter Chips
        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = statusFilter == null,
                    onClick = { statusFilter = null },
                    label = { Text(if (isUrdu) "سب (${orders.size})" else "All (${orders.size})") },
                    modifier = Modifier.height(48.dp)
                )
                OrderStatus.entries.forEach { st ->
                    val cnt = orders.count { it.status == st }
                    FilterChip(
                        selected = statusFilter == st,
                        onClick = { statusFilter = st },
                        label = { Text("${if (isUrdu) st.labelUr else st.labelEn} ($cnt)") },
                        modifier = Modifier.height(48.dp)
                    )
                }
            }
        }

        // Orders List
        if (filtered.isEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Outlined.WorkOutline, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            if (isUrdu) "ابھی کوئی آرڈر نہیں" else "No client orders yet",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            if (isUrdu) "اوپر بٹن دبا کر کلائنٹ کا آرڈر اور فیس درج کریں۔" else "Tap 'Add Client Order' to track client fees, packages, and payments.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { order ->
                OrderCard(
                    order = order,
                    isUrdu = isUrdu,
                    onCycleStatus = { onCycleStatus(order.id) },
                    onDelete = { onDeleteOrder(order.id) }
                )
            }
        }

        // Reference Rate Card for Paid Client Work
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                if (isUrdu) "تجویز کردہ سروس ریٹ کارڈ (PKR)" else "Suggested Service Rate Card (PKR)",
                style = MaterialTheme.typography.titleMedium
            )
        }
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ServicePackage.entries.forEach { pkg ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(pkg.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Text(
                                "Rs. ${StudioMath.formatCleanNumber(pkg.suggestedPkr.toDouble())}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddOrderDialog(
            isUrdu = isUrdu,
            onDismiss = { showAddDialog = false },
            onSave = { order ->
                onAddOrder(order)
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun EarnStatPill(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = Color.White.copy(alpha = 0.16f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
            Text(
                value,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 2
            )
        }
    }
}

@Composable
private fun OrderCard(
    order: ClientOrder,
    isUrdu: Boolean,
    onCycleStatus: () -> Unit,
    onDelete: () -> Unit
) {
    val badgeColor = when (order.status) {
        OrderStatus.PAID -> StudioTheme.colors.success
        OrderStatus.IN_PROGRESS -> MaterialTheme.colorScheme.primary
        OrderStatus.PENDING -> StudioTheme.colors.warning
    }
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(order.projectTitle, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "${order.clientName} · ${order.servicePackage.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    "${order.currency} ${StudioMath.formatCleanNumber(order.amount)}",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onCycleStatus,
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(
                        text = if (isUrdu) "${order.status.labelUr} (تبدیل کریں)" else "${order.status.labelEn} (Tap to update)",
                        color = badgeColor,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete order")
                }
            }
        }
    }
}

@Composable
private fun AddOrderDialog(
    isUrdu: Boolean,
    onDismiss: () -> Unit,
    onSave: (ClientOrder) -> Unit
) {
    var client by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var pkg by remember { mutableStateOf(ServicePackage.ALL_IN_ONE) }
    var amountStr by remember { mutableStateOf(pkg.suggestedPkr.toString()) }
    var currency by remember { mutableStateOf("PKR") }
    var status by remember { mutableStateOf(OrderStatus.PENDING) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isUrdu) "نیا کلائنٹ آرڈر" else "New Client Order") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = client,
                    onValueChange = { client = it },
                    label = { Text(if (isUrdu) "کلائنٹ کا نام" else "Client Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("earn_client_input")
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(if (isUrdu) "کام کا عنوان" else "Order / Project Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("earn_title_input")
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ServicePackage.entries.forEach { p ->
                        FilterChip(
                            selected = pkg == p,
                            onClick = {
                                pkg = p
                                if (currency == "PKR") amountStr = p.suggestedPkr.toString()
                            },
                            label = { Text(p.label.substringBefore(" (")) },
                            modifier = Modifier.height(48.dp)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = amountStr,
                        onValueChange = { amountStr = it },
                        label = { Text(if (isUrdu) "رقم" else "Amount") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("earn_amount_input")
                    )
                    OutlinedTextField(
                        value = currency,
                        onValueChange = { currency = it.uppercase().take(4) },
                        label = { Text("Currency") },
                        singleLine = true,
                        modifier = Modifier.width(96.dp)
                    )
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OrderStatus.entries.forEach { st ->
                        FilterChip(
                            selected = status == st,
                            onClick = { status = st },
                            label = { Text(if (isUrdu) st.labelUr else st.labelEn) },
                            modifier = Modifier.height(48.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amt = amountStr.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                    onSave(
                        ClientOrder(
                            clientName = client.trim().ifEmpty { "Client" },
                            projectTitle = title.trim().ifEmpty { pkg.label },
                            servicePackage = pkg,
                            amount = amt,
                            currency = currency.ifBlank { "PKR" },
                            status = status
                        )
                    )
                },
                modifier = Modifier.height(48.dp).testTag("earn_confirm_order_btn")
            ) {
                Text(if (isUrdu) "محفوظ کریں" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                Text(if (isUrdu) "منسوخ" else "Cancel")
            }
        }
    )
}

private fun formatCurrencyMap(map: Map<String, Double>): String {
    if (map.isEmpty()) return "PKR 0"
    return map.entries.joinToString(" · ") { (curr, v) -> "$curr ${StudioMath.formatCleanNumber(v)}" }
}
