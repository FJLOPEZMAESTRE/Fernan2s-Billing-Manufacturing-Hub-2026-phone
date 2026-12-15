package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.ProductionOrderDoc
import com.example.data.model.ProductionStage
import com.example.ui.components.AdaptiveContentFrame
import com.example.ui.components.HubWindowSize
import com.example.ui.components.desktopPointerHover
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.viewmodel.HubUiState
import com.example.ui.viewmodel.HubViewModel

@Composable
fun WorkshopScreen(
    state: HubUiState.Ready,
    windowSize: HubWindowSize = HubWindowSize.COMPACT,
    viewModel: HubViewModel
) {
    var selectedStageFilter by remember { mutableStateOf<ProductionStage?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var advanceTarget by remember { mutableStateOf<ProductionOrderDoc?>(null) }

    val filteredOrders = remember(state.productionOrders, selectedStageFilter) {
        if (selectedStageFilter == null) state.productionOrders
        else state.productionOrders.filter { it.stage == selectedStageFilter!!.name }
    }

    val columns = when (windowSize) {
        HubWindowSize.COMPACT -> GridCells.Fixed(1)
        HubWindowSize.MEDIUM -> GridCells.Adaptive(minSize = 360.dp)
        HubWindowSize.EXPANDED -> GridCells.Adaptive(minSize = 380.dp)
    }

    AdaptiveContentFrame {
        LazyVerticalGrid(
            columns = columns,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                horizontal = windowSize.horizontalPadding,
                vertical = 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Taller Make-to-Order", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            text = "Cotización → Pedido + Anticipo → Corte → Costura → Bordado → Despacho",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = { showCreateDialog = true },
                        modifier = Modifier
                            .desktopPointerHover()
                            .testTag("create_workshop_order_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Orden")
                    }
                }
            }

            if (windowSize.isLargeScreen) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    val activeCount = state.productionOrders.count { it.stage != ProductionStage.FACTURADO.name }
                    val totalUnits = state.productionOrders.sumOf { it.totalUnits }
                    val totalEstUsd = state.productionOrders.sumOf { it.estimatedTotalUsd }
                    val totalAdvUsd = state.productionOrders.sumOf { it.advancePaidUsd }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            WorkshopMetricPill("Órdenes Activas", "$activeCount")
                            WorkshopMetricPill("Prendas en Plan", "$totalUnits und")
                            WorkshopMetricPill("Cartera Estimada", "$${"%.2f".format(totalEstUsd)}")
                            WorkshopMetricPill("Anticipos Recibidos", "$${"%.2f".format(totalAdvUsd)}")
                        }
                    }
                }
            }

            // Stage Filter Bar
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = selectedStageFilter == null,
                        onClick = { selectedStageFilter = null },
                        label = { Text("Todas (${state.productionOrders.size})") },
                        modifier = Modifier.desktopPointerHover()
                    )
                    ProductionStage.entries.forEach { stage ->
                        val count = state.productionOrders.count { it.stage == stage.name }
                        FilterChip(
                            selected = selectedStageFilter == stage,
                            onClick = { selectedStageFilter = stage },
                            label = { Text("${stage.label} ($count)") },
                            modifier = Modifier.desktopPointerHover()
                        )
                    }
                }
            }

            if (filteredOrders.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Checkroom,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(44.dp)
                            )
                            Text("Sin órdenes en esta etapa", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Registra un pedido de uniformes escolares, corporativos, industriales, deportivos o médicos con matriz de tallas, bordado y anticipo.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = { showCreateDialog = true },
                                modifier = Modifier.desktopPointerHover()
                            ) {
                                Text("Crear Orden de Confección")
                            }
                        }
                    }
                }
            } else {
                items(filteredOrders, key = { it.id.ifBlank { it.orderCode } }) { order ->
                    val stage = ProductionStage.fromRaw(order.stage)
                    val progress = (stage.stepIndex + 1).toFloat() / ProductionStage.entries.size.toFloat()
                    val isTerminal = stage == ProductionStage.FACTURADO

                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${order.orderCode} • ${order.garmentLine}",
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Surface(
                                    color = if (isTerminal) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = stage.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isTerminal) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Text(
                                text = "${order.customerName} (${order.customerRif})",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "Matriz tallas/colores: ${order.sizeMatrixSummary}",
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (order.customizationNotes.isNotBlank()) {
                                Text(
                                    text = "Personalización: ${order.customizationNotes}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }

                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Entregadas: ${order.deliveredUnits}/${order.totalUnits} und",
                                    fontFamily = JetBrainsMonoFamily,
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Text(
                                    text = "Anticipo $${"%.2f".format(order.advancePaidUsd)} / Est. $${"%.2f".format(order.estimatedTotalUsd)}",
                                    fontFamily = JetBrainsMonoFamily,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            if (!isTerminal) {
                                val next = stage.nextStage()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { advanceTarget = order },
                                        modifier = Modifier
                                            .weight(1f)
                                            .desktopPointerHover()
                                    ) {
                                        Icon(Icons.Default.LocalShipping, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Lote / Anticipo")
                                    }
                                    Button(
                                        onClick = { viewModel.advanceOrderStage(order, bcvRate = state.tenant.bcvRate) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .desktopPointerHover()
                                    ) {
                                        Text(next?.label ?: "Avanzar")
                                        Spacer(Modifier.width(4.dp))
                                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                }
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp))
                                    Text("Orden cerrada y facturada (estado inmutable)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateWorkshopOrderDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { rif, name, line, matrix, notes, units, estUsd, advUsd ->
                viewModel.createProductionOrder(
                    customerRif = rif,
                    customerName = name,
                    garmentLine = line,
                    sizeMatrix = matrix,
                    customization = notes,
                    totalUnits = units,
                    estimatedTotalUsd = estUsd,
                    advancePaidUsd = advUsd,
                    bcvRate = state.tenant.bcvRate
                )
                showCreateDialog = false
            }
        )
    }

    advanceTarget?.let { order ->
        AdvanceBatchDialog(
            order = order,
            onDismiss = { advanceTarget = null },
            onConfirm = { deliv, adv ->
                viewModel.advanceOrderStage(order, additionalDelivered = deliv, additionalAdvanceUsd = adv, bcvRate = state.tenant.bcvRate)
                advanceTarget = null
            }
        )
    }
}

@Composable
private fun WorkshopMetricPill(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun CreateWorkshopOrderDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String, String, String, String, Long, Double, Double) -> Unit
) {
    var rif by remember { mutableStateOf("J-40123456-7") }
    var name by remember { mutableStateOf("Clínica Oriente C.A.") }
    var line by remember { mutableStateOf("Uniformes Médicos Antifluido") }
    var sQty by remember { mutableStateOf("5") }
    var mQty by remember { mutableStateOf("10") }
    var lQty by remember { mutableStateOf("10") }
    var xlQty by remember { mutableStateOf("5") }
    var notes by remember { mutableStateOf("Bordado logo pecho + ponchado matriz") }
    var totalUsd by remember { mutableStateOf("780.00") }
    var advanceUsd by remember { mutableStateOf("390.00") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nueva Orden de Confección") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = rif, onValueChange = { rif = it }, label = { Text("RIF") }, singleLine = true, modifier = Modifier.weight(0.45f))
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Cliente") }, singleLine = true, modifier = Modifier.weight(0.55f))
                }
                OutlinedTextField(value = line, onValueChange = { line = it }, label = { Text("Línea de Uniforme") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Matriz de Tallas (S / M / L / XL+10%):", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = sQty, onValueChange = { sQty = it }, label = { Text("S") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = mQty, onValueChange = { mQty = it }, label = { Text("M") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = lQty, onValueChange = { lQty = it }, label = { Text("L") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = xlQty, onValueChange = { xlQty = it }, label = { Text("XL") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Bordado / Estampado / Ponchado") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = totalUsd, onValueChange = { totalUsd = it }, label = { Text("Total Est. USD") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = advanceUsd, onValueChange = { advanceUsd = it }, label = { Text("Anticipo USD") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val s = sQty.toLongOrNull() ?: 0L
                val m = mQty.toLongOrNull() ?: 0L
                val l = lQty.toLongOrNull() ?: 0L
                val xl = xlQty.toLongOrNull() ?: 0L
                val units = (s + m + l + xl).coerceAtLeast(1L)
                val matrix = "S:$s, M:$m, L:$l, XL:$xl (Azul Marino)"
                val est = totalUsd.replace(",", ".").toDoubleOrNull() ?: 0.0
                val adv = advanceUsd.replace(",", ".").toDoubleOrNull() ?: 0.0
                if (rif.length >= 5 && name.length >= 2 && line.length >= 2) {
                    onCreate(rif, name, line, matrix, notes, units, est, adv)
                }
            }) { Text("Registrar Orden") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun AdvanceBatchDialog(
    order: ProductionOrderDoc,
    onDismiss: () -> Unit,
    onConfirm: (Long, Double) -> Unit
) {
    val remaining = (order.totalUnits - order.deliveredUnits).coerceAtLeast(0L)
    var deliveredText by remember { mutableStateOf(remaining.toString()) }
    var advanceText by remember { mutableStateOf("0.00") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nota de Entrega Parcial / Anticipo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Orden ${order.orderCode} • Pendientes por entregar: $remaining unidades", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = deliveredText,
                    onValueChange = { deliveredText = it },
                    label = { Text("Unidades entregadas en este lote") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                OutlinedTextField(
                    value = advanceText,
                    onValueChange = { advanceText = it },
                    label = { Text("Abono / Anticipo adicional USD") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val deliv = deliveredText.toLongOrNull() ?: 0L
                val adv = advanceText.replace(",", ".").toDoubleOrNull() ?: 0.0
                onConfirm(deliv, adv)
            }) { Text("Registrar y Avanzar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
