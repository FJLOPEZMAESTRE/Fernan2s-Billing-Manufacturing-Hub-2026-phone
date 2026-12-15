package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ProductionStage
import com.example.domain.fiscal.FiscalProviderMode
import com.example.ui.components.AdaptiveContentFrame
import com.example.ui.components.HubWindowSize
import com.example.ui.components.desktopPointerHover
import com.example.ui.components.rememberHoverBorder
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.viewmodel.HubUiState

@Composable
fun DashboardScreen(
    state: HubUiState.Ready,
    windowSize: HubWindowSize = HubWindowSize.COMPACT,
    onNavigateTab: (Int) -> Unit,
    onToggleOffline: () -> Unit,
    onSyncOffline: () -> Unit,
    onUpdateConfig: (Double, FiscalProviderMode, Boolean) -> Unit,
    onSignOut: () -> Unit
) {
    var showConfigDialog by remember { mutableStateOf(false) }

    val totalInvoicedUsd = state.fiscalDocs
        .filter { it.docType != "NOTA_CREDITO" }
        .sumOf { it.grandTotalUsd }
    val totalInvoicedVes = state.fiscalDocs
        .filter { it.docType != "NOTA_CREDITO" }
        .sumOf { it.grandTotalVes }
    val openReceivablesUsd = state.fiscalDocs
        .filter { it.docType == "FACTURA" && it.balanceDueUsd > 0.0 }
        .sumOf { it.balanceDueUsd }
    val activeWorkshopCount = state.productionOrders.count { it.stage != ProductionStage.FACTURADO.name }
    val lowStockCount = state.inventoryItems.count { it.stockQty <= it.minStockQty }
    val pendingOfflineCount = state.offlineQueue.count { !it.syncedToCloud }

    AdaptiveContentFrame {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                horizontal = windowSize.horizontalPadding,
                vertical = 18.dp
            ),
            verticalArrangement = Arrangement.spacedBy(windowSize.contentSpacing)
        ) {
            if (windowSize.isExpanded) {
                // EXPANDED DESKTOP LAYOUT:
                // 1) Full-width 4-column KPI strip
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        KpiTile(
                            title = "Facturado Total",
                            primaryValue = "$${"%.2f".format(totalInvoicedUsd)}",
                            secondaryValue = "Bs ${"%.2f".format(totalInvoicedVes)}",
                            icon = Icons.Default.PointOfSale,
                            accentColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigateTab(1) }
                        )
                        KpiTile(
                            title = "Taller Activo",
                            primaryValue = "$activeWorkshopCount órdenes",
                            secondaryValue = "${state.productionOrders.sumOf { it.totalUnits }} prendas",
                            icon = Icons.Default.Checkroom,
                            accentColor = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigateTab(2) }
                        )
                        KpiTile(
                            title = "CxC Pendiente",
                            primaryValue = "$${"%.2f".format(openReceivablesUsd)}",
                            secondaryValue = "${state.journalEntries.size} asientos contables",
                            icon = Icons.Default.AccountBalance,
                            accentColor = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigateTab(4) }
                        )
                        KpiTile(
                            title = "Alertas Stock BOM",
                            primaryValue = "$lowStockCount críticas",
                            secondaryValue = "${state.inventoryItems.size} ítems en almacén",
                            icon = if (lowStockCount > 0) Icons.Default.Warning else Icons.Default.Inventory2,
                            accentColor = if (lowStockCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigateTab(3) }
                        )
                    }
                }

                // 2) Two-Column Supporting Pane (Command Center + Recent Activity)
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(0.56f),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            DashboardHeroCard(
                                state = state,
                                onOpenConfig = { showConfigDialog = true },
                                onSignOut = onSignOut
                            )
                            OfflineControlStrip(
                                offlinePosMode = state.offlinePosMode,
                                pendingOfflineCount = pendingOfflineCount,
                                onToggleOffline = onToggleOffline,
                                onSyncOffline = onSyncOffline
                            )
                            QuickActionsCard(
                                isWide = true,
                                onNavigateTab = onNavigateTab
                            )
                        }

                        Column(
                            modifier = Modifier.weight(0.44f),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            RecentFiscalDocsCard(
                                state = state,
                                maxItems = 7,
                                onNavigateTab = onNavigateTab
                            )
                            ActiveWorkshopSnapshotCard(
                                state = state,
                                onNavigateWorkshop = { onNavigateTab(2) }
                            )
                        }
                    }
                }
            } else {
                // COMPACT / MEDIUM VERTICAL LAYOUT
                item {
                    DashboardHeroCard(
                        state = state,
                        onOpenConfig = { showConfigDialog = true },
                        onSignOut = onSignOut
                    )
                }

                item {
                    OfflineControlStrip(
                        offlinePosMode = state.offlinePosMode,
                        pendingOfflineCount = pendingOfflineCount,
                        onToggleOffline = onToggleOffline,
                        onSyncOffline = onSyncOffline
                    )
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        KpiTile(
                            title = "Facturado Total",
                            primaryValue = "$${"%.2f".format(totalInvoicedUsd)}",
                            secondaryValue = "Bs ${"%.2f".format(totalInvoicedVes)}",
                            icon = Icons.Default.PointOfSale,
                            accentColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigateTab(1) }
                        )
                        KpiTile(
                            title = "Taller Activo",
                            primaryValue = "$activeWorkshopCount órdenes",
                            secondaryValue = "${state.productionOrders.sumOf { it.totalUnits }} prendas",
                            icon = Icons.Default.Checkroom,
                            accentColor = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigateTab(2) }
                        )
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        KpiTile(
                            title = "CxC Pendiente",
                            primaryValue = "$${"%.2f".format(openReceivablesUsd)}",
                            secondaryValue = "${state.journalEntries.size} asientos contables",
                            icon = Icons.Default.AccountBalance,
                            accentColor = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigateTab(4) }
                        )
                        KpiTile(
                            title = "Alertas Stock BOM",
                            primaryValue = "$lowStockCount críticas",
                            secondaryValue = "${state.inventoryItems.size} ítems en almacén",
                            icon = if (lowStockCount > 0) Icons.Default.Warning else Icons.Default.Inventory2,
                            accentColor = if (lowStockCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigateTab(3) }
                        )
                    }
                }

                item {
                    QuickActionsCard(
                        isWide = windowSize.isLargeScreen,
                        onNavigateTab = onNavigateTab
                    )
                }

                item {
                    RecentFiscalDocsCard(
                        state = state,
                        maxItems = 4,
                        onNavigateTab = onNavigateTab
                    )
                }
            }
        }
    }

    if (showConfigDialog) {
        TenantConfigDialog(
            currentBcv = state.tenant.bcvRate,
            currentMode = FiscalProviderMode.fromRaw(state.tenant.fiscalMode),
            periodClosed = state.tenant.periodClosed,
            onDismiss = { showConfigDialog = false },
            onSave = { rate, mode, closed ->
                onUpdateConfig(rate, mode, closed)
                showConfigDialog = false
            }
        )
    }
}

@Composable
private fun DashboardHeroCard(
    state: HubUiState.Ready,
    onOpenConfig: () -> Unit,
    onSignOut: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_fernan2s_hero_1797342619819),
                contentDescription = "Centro Operativo Confecciones Fernan2s",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(Color(0xEB071626), Color(0x990D253F))
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondary,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "SNAT/2026/00093",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    IconButton(
                        onClick = onSignOut,
                        modifier = Modifier
                            .size(48.dp)
                            .desktopPointerHover()
                            .testTag("sign_out_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                            contentDescription = "Cerrar sesión",
                            tint = Color.White
                        )
                    }
                }

                Column {
                    Text(
                        text = state.tenant.companyName,
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White
                    )
                    Text(
                        text = "RIF ${state.tenant.rif} • ${state.tenant.city}, ${state.tenant.state}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFCBD5E1)
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = Color(0x33FFFFFF),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .desktopPointerHover()
                                .clickable { onOpenConfig() }
                                .testTag("bcv_rate_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CurrencyExchange,
                                    contentDescription = "Editar tasa BCV",
                                    tint = Color(0xFFF59E0B),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "BCV Bs ${"%.2f".format(state.tenant.bcvRate)} / USD",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                        Surface(
                            color = Color(0x33FFFFFF),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .desktopPointerHover()
                                .clickable { onOpenConfig() }
                        ) {
                            Text(
                                text = FiscalProviderMode.fromRaw(state.tenant.fiscalMode).shortLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFFE2E8F0),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineControlStrip(
    offlinePosMode: Boolean,
    pendingOfflineCount: Int,
    onToggleOffline: () -> Unit,
    onSyncOffline: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (offlinePosMode) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surface
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = if (offlinePosMode) Icons.Default.CloudOff else Icons.Default.CloudDone,
                    contentDescription = "Estado de conectividad POS",
                    tint = if (offlinePosMode) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary
                )
                Column {
                    Text(
                        text = if (offlinePosMode) "Caja en Modo Offline-First (ACID Local)" else "Sincronización Cloud Activa",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = if (pendingOfflineCount > 0) "$pendingOfflineCount doc(s) en cola local SQLite por sincronizar"
                        else "Respaldo ACID local + Firestore Enterprise al día",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (pendingOfflineCount > 0) {
                    IconButton(
                        onClick = onSyncOffline,
                        modifier = Modifier
                            .desktopPointerHover()
                            .testTag("sync_offline_button")
                    ) {
                        Icon(Icons.Default.Sync, contentDescription = "Sincronizar cola offline")
                    }
                }
                Switch(
                    checked = offlinePosMode,
                    onCheckedChange = { onToggleOffline() },
                    modifier = Modifier.testTag("offline_mode_switch")
                )
            }
        }
    }
}

@Composable
private fun QuickActionsCard(
    isWide: Boolean,
    onNavigateTab: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "Operaciones Rápidas",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 2.dp)
        )
        if (isWide) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onNavigateTab(1) },
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .desktopPointerHover()
                        .testTag("quick_pos_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.PointOfSale, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Emitir POS", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                FilledTonalButton(
                    onClick = { onNavigateTab(2) },
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .desktopPointerHover()
                        .testTag("quick_workshop_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.Checkroom, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Nueva Orden", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = { onNavigateTab(4) },
                    modifier = Modifier
                        .weight(1.25f)
                        .height(50.dp)
                        .desktopPointerHover()
                        .testTag("quick_sql_accounting_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.Storage, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Diario, TXT y SQL", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onNavigateTab(1) },
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("quick_pos_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.PointOfSale, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Emitir POS")
                }
                FilledTonalButton(
                    onClick = { onNavigateTab(2) },
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("quick_workshop_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.Checkroom, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Nueva Orden")
                }
            }
            OutlinedButton(
                onClick = { onNavigateTab(4) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("quick_sql_accounting_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Default.Storage, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Libro Diario, TXT Retenciones y Esquema PostgreSQL")
            }
        }
    }
}

@Composable
private fun RecentFiscalDocsCard(
    state: HubUiState.Ready,
    maxItems: Int,
    onNavigateTab: (Int) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Últimos Documentos Fiscales", style = MaterialTheme.typography.titleMedium)
                TextButton(
                    onClick = { onNavigateTab(1) },
                    modifier = Modifier.desktopPointerHover()
                ) { Text("Ver POS") }
            }
            if (state.fiscalDocs.isEmpty()) {
                Text(
                    text = "Aún no se han emitido documentos certificados. Ve al módulo POS Fiscal para emitir tu primera factura multimoneda VES/USD con IGTF 3%.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                state.fiscalDocs.take(maxItems).forEachIndexed { idx, doc ->
                    if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${doc.documentNumber} • ${doc.customerName}",
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Ctrl ${doc.controlNumber} • BCV ${"%.2f".format(doc.frozenBcvRate)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "$${"%.2f".format(doc.grandTotalUsd)}",
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (doc.docType == "NOTA_CREDITO") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary
                            )
                            Text(
                                text = "Bs ${"%.2f".format(doc.grandTotalVes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveWorkshopSnapshotCard(
    state: HubUiState.Ready,
    onNavigateWorkshop: () -> Unit
) {
    val activeOrders = state.productionOrders.filter { it.stage != ProductionStage.FACTURADO.name }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("En Producción (${activeOrders.size})", style = MaterialTheme.typography.titleMedium)
                TextButton(
                    onClick = onNavigateWorkshop,
                    modifier = Modifier.desktopPointerHover()
                ) { Text("Abrir Taller") }
            }
            if (activeOrders.isEmpty()) {
                Text(
                    text = "Sin órdenes activas en taller. Crea un pedido de uniformes con matriz de tallas y anticipo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                activeOrders.take(4).forEachIndexed { idx, order ->
                    if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    val stage = ProductionStage.fromRaw(order.stage)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${order.orderCode} • ${order.garmentLine}",
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${order.customerName} • ${order.totalUnits} und",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = stage.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiTile(
    title: String,
    primaryValue: String,
    secondaryValue: String,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hoverBorder = rememberHoverBorder(interactionSource)
    Card(
        onClick = onClick,
        interactionSource = interactionSource,
        border = hoverBorder,
        modifier = modifier.desktopPointerHover(interactionSource),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = accentColor, modifier = Modifier.size(18.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = primaryValue,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = secondaryValue,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TenantConfigDialog(
    currentBcv: Double,
    currentMode: FiscalProviderMode,
    periodClosed: Boolean,
    onDismiss: () -> Unit,
    onSave: (Double, FiscalProviderMode, Boolean) -> Unit
) {
    var bcvText by remember { mutableStateOf("%.2f".format(currentBcv)) }
    var selectedMode by remember { mutableStateOf(currentMode) }
    var closed by remember { mutableStateOf(periodClosed) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Parámetros Fiscales & Tasa BCV") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = bcvText,
                    onValueChange = { bcvText = it },
                    label = { Text("Tasa BCV Vigente (VES / USD)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Adaptador Fiscal Activo:", style = MaterialTheme.typography.titleSmall)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FiscalProviderMode.entries.forEach { mode ->
                        FilterChip(
                            selected = selectedMode == mode,
                            onClick = { selectedMode = mode },
                            label = { Text(mode.shortLabel) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Cierre de Período Contable", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = closed, onCheckedChange = { closed = it })
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val parsed = bcvText.replace(",", ".").toDoubleOrNull() ?: currentBcv
                if (parsed > 0.0) onSave(parsed, selectedMode, closed)
            }) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
