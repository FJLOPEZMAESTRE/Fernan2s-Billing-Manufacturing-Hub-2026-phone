package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import com.example.data.model.InventoryItemDoc
import com.example.ui.components.AdaptiveContentFrame
import com.example.ui.components.HubWindowSize
import com.example.ui.components.desktopPointerHover
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.viewmodel.HubUiState
import com.example.ui.viewmodel.HubViewModel

@Composable
fun InventoryBomScreen(
    state: HubUiState.Ready,
    windowSize: HubWindowSize = HubWindowSize.COMPACT,
    viewModel: HubViewModel
) {
    var selectedKind by remember { mutableStateOf("RAW_MATERIAL") }
    var showAddDialog by remember { mutableStateOf(false) }
    var consumeTarget by remember { mutableStateOf<InventoryItemDoc?>(null) }

    val itemsList = remember(state.inventoryItems, selectedKind) {
        state.inventoryItems.filter { it.itemKind == selectedKind }
    }

    val columns = when (windowSize) {
        HubWindowSize.COMPACT -> GridCells.Fixed(1)
        HubWindowSize.MEDIUM -> GridCells.Adaptive(minSize = 330.dp)
        HubWindowSize.EXPANDED -> GridCells.Adaptive(minSize = 350.dp)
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
                        Text("Inventario Perpetuo & BOM", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            text = "Rollos de tela por metros/lote/tono, merma de corte y costo promedio",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = { showAddDialog = true },
                        modifier = Modifier
                            .desktopPointerHover()
                            .testTag("add_inventory_item_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Ítem")
                    }
                }
            }

            if (windowSize.isLargeScreen) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    val totalValuationUsd = state.inventoryItems.sumOf { it.stockQty * it.weightedAvgCostUsd }
                    val lowAlerts = state.inventoryItems.count { it.stockQty <= it.minStockQty }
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
                            InventoryMetric("SKUs Totales", "${state.inventoryItems.size}")
                            InventoryMetric("Valoración Almacén", "$${"%.2f".format(totalValuationUsd)}")
                            InventoryMetric(
                                label = "Alertas Stock Mínimo",
                                value = "$lowAlerts",
                                isAlert = lowAlerts > 0
                            )
                        }
                    }
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedKind == "RAW_MATERIAL",
                        onClick = { selectedKind = "RAW_MATERIAL" },
                        label = { Text("Materia Prima (${state.inventoryItems.count { it.itemKind == "RAW_MATERIAL" }})") },
                        modifier = Modifier.desktopPointerHover()
                    )
                    FilterChip(
                        selected = selectedKind == "FINISHED_GOOD",
                        onClick = { selectedKind = "FINISHED_GOOD" },
                        label = { Text("Producto Terminado (${state.inventoryItems.count { it.itemKind == "FINISHED_GOOD" }})") },
                        modifier = Modifier.desktopPointerHover()
                    )
                }
            }

            if (itemsList.isEmpty()) {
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
                            Icon(Icons.Default.Inventory2, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
                            Text("Almacén sin registros en esta categoría", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Registra rollos de gabardina, dril, hilos, botones o uniformes terminados con su consumo BOM y % de merma de corte.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = { showAddDialog = true },
                                modifier = Modifier.desktopPointerHover()
                            ) { Text("Registrar Material / Rollo") }
                        }
                    }
                }
            } else {
                items(itemsList, key = { it.id.ifBlank { it.sku } }) { item ->
                    val isLow = item.stockQty <= item.minStockQty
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
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = "${item.sku} • ${item.lotTone.ifBlank { "Sin lote" }}",
                                        fontFamily = JetBrainsMonoFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Surface(
                                    color = if (isLow) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.tertiaryContainer,
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = "${"%.2f".format(item.stockQty)} ${item.unitMeasure}",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isLow) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "CPP: $${"%.2f".format(item.weightedAvgCostUsd)}/${item.unitMeasure}",
                                    fontFamily = JetBrainsMonoFamily,
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Text(
                                    text = "BOM: ${"%.2f".format(item.bomMetersPerUnit)}/und (+${"%.1f".format(item.bomWastePercent)}% merma)",
                                    fontFamily = JetBrainsMonoFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }

                            if (item.itemKind == "RAW_MATERIAL") {
                                OutlinedButton(
                                    onClick = { consumeTarget = item },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .desktopPointerHover()
                                ) {
                                    Icon(Icons.Default.ContentCut, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Descontar Consumo BOM + Merma en Taller")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddInventoryItemDialog(
            defaultKind = selectedKind,
            onDismiss = { showAddDialog = false },
            onSave = { sku, name, kind, unit, lot, stock, min, cost, bom, waste ->
                viewModel.addInventoryItem(sku, name, kind, unit, lot, stock, min, cost, bom, waste)
                showAddDialog = false
            }
        )
    }

    consumeTarget?.let { item ->
        ConsumeBomDialog(
            item = item,
            bcvRate = state.tenant.bcvRate,
            onDismiss = { consumeTarget = null },
            onConfirm = { units, orderCode ->
                viewModel.consumeBomMaterial(item, units, orderCode, state.tenant.bcvRate)
                consumeTarget = null
            }
        )
    }
}

@Composable
private fun InventoryMetric(
    label: String,
    value: String,
    isAlert: Boolean = false
) {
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
            color = if (isAlert) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun AddInventoryItemDialog(
    defaultKind: String,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, Double, Double, Double, Double, Double) -> Unit
) {
    var sku by remember { mutableStateOf("TEL-GAB-AZM") }
    var name by remember { mutableStateOf("Gabardina Azul Marino 65/35") }
    var kind by remember { mutableStateOf(defaultKind) }
    var unit by remember { mutableStateOf("metros") }
    var lot by remember { mutableStateOf("Lote G26-04 / Tono A") }
    var stock by remember { mutableStateOf("250.0") }
    var minStock by remember { mutableStateOf("40.0") }
    var cost by remember { mutableStateOf("4.85") }
    var bom by remember { mutableStateOf("1.65") }
    var waste by remember { mutableStateOf("8.0") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Registrar Material / Producto BOM") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = kind == "RAW_MATERIAL", onClick = { kind = "RAW_MATERIAL" }, label = { Text("Materia Prima") })
                    FilterChip(selected = kind == "FINISHED_GOOD", onClick = { kind = "FINISHED_GOOD" }, label = { Text("Terminado") })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = sku, onValueChange = { sku = it }, label = { Text("SKU") }, singleLine = true, modifier = Modifier.weight(0.42f))
                    OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text("Unidad") }, singleLine = true, modifier = Modifier.weight(0.58f))
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nombre del material / prenda") }, singleLine = true)
                OutlinedTextField(value = lot, onValueChange = { lot = it }, label = { Text("Lote y Tono (rollos de tela)") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = stock, onValueChange = { stock = it }, label = { Text("Stock") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = minStock, onValueChange = { minStock = it }, label = { Text("Mínimo") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = cost, onValueChange = { cost = it }, label = { Text("CPP USD") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = bom, onValueChange = { bom = it }, label = { Text("BOM / Prenda") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = waste, onValueChange = { waste = it }, label = { Text("Merma %") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (sku.length >= 2 && name.length >= 2) {
                    onSave(
                        sku, name, kind, unit.ifBlank { "und" }, lot,
                        stock.replace(",", ".").toDoubleOrNull() ?: 0.0,
                        minStock.replace(",", ".").toDoubleOrNull() ?: 0.0,
                        cost.replace(",", ".").toDoubleOrNull() ?: 0.0,
                        bom.replace(",", ".").toDoubleOrNull() ?: 1.0,
                        waste.replace(",", ".").toDoubleOrNull() ?: 8.0
                    )
                }
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun ConsumeBomDialog(
    item: InventoryItemDoc,
    bcvRate: Double,
    onDismiss: () -> Unit,
    onConfirm: (Int, String) -> Unit
) {
    var unitsText by remember { mutableStateOf("20") }
    var orderCode by remember { mutableStateOf("OP-2026-101") }

    val units = unitsText.toIntOrNull() ?: 0
    val rawQty = item.bomMetersPerUnit * units
    val totalWithWaste = rawQty * (1.0 + item.bomWastePercent / 100.0)
    val costUsd = totalWithWaste * item.weightedAvgCostUsd
    val costVes = costUsd * bcvRate

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Consumo BOM con Merma de Corte") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${item.name} • Stock actual: ${"%.2f".format(item.stockQty)} ${item.unitMeasure}", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = orderCode,
                    onValueChange = { orderCode = it },
                    label = { Text("Orden de Producción") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = unitsText,
                    onValueChange = { unitsText = it },
                    label = { Text("Prendas a cortar") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "Consumo total (+${item.bomWastePercent}% merma): ${"%.2f".format(totalWithWaste)} ${item.unitMeasure}",
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelMedium
                        )
                        Text(
                            text = "Asiento contable WIP: $${"%.2f".format(costUsd)} / Bs ${"%.2f".format(costVes)}",
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = units > 0 && orderCode.isNotBlank(),
                onClick = { onConfirm(units, orderCode.trim()) }
            ) { Text("Aplicar Consumo") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
