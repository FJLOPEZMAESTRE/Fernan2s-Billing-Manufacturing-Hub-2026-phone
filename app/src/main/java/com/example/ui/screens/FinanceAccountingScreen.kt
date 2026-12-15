package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.FiscalDocumentDoc
import com.example.data.model.JournalEntryDoc
import com.example.data.model.PaymentRecordDoc
import com.example.domain.fiscal.FiscalMathEngine
import com.example.domain.fiscal.PostgreSqlSchemaExporter
import com.example.ui.components.AdaptiveContentFrame
import com.example.ui.components.HubWindowSize
import com.example.ui.components.desktopPointerHover
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.viewmodel.HubUiState
import com.example.ui.viewmodel.HubViewModel
import java.math.BigDecimal

@Composable
fun FinanceAccountingScreen(
    state: HubUiState.Ready,
    windowSize: HubWindowSize = HubWindowSize.COMPACT,
    viewModel: HubViewModel,
    onShowMessage: (String) -> Unit
) {
    var subTab by remember { mutableIntStateOf(0) } // 0 = CxC & Retenciones, 1 = Libro Diario, 2 = SQL & TXT
    var collectTarget by remember { mutableStateOf<FiscalDocumentDoc?>(null) }
    val clipboard = LocalClipboardManager.current

    val openInvoices = remember(state.fiscalDocs) {
        state.fiscalDocs.filter { it.docType == "FACTURA" && it.balanceDueUsd > 0.0 }
    }

    val txtExportContent = remember(state.payments, state.fiscalDocs, state.tenant) {
        if (state.payments.none { it.ivaWithheldVes > 0.0 }) {
            "# Sin retenciones IVA registradas aún.\n# Registra un cobro con Retención IVA (75% o 100%) para generar el archivo TXT tabulado."
        } else {
            state.payments.filter { it.ivaWithheldVes > 0.0 }.joinToString("\n") { p ->
                val inv = state.fiscalDocs.firstOrNull { it.documentNumber == p.referenceDocNumber }
                FiscalMathEngine.formatIvaWithholdingTxtLine(
                    agentRif = p.customerRif,
                    periodYyyyMm = "202612",
                    invoiceDateYyyyMmDd = "2026-12-15",
                    subjectRif = state.tenant.rif,
                    documentNumber = p.referenceDocNumber,
                    controlNumber = inv?.controlNumber ?: "00-20260000",
                    totalWithIvaVes = BigDecimal.valueOf(inv?.grandTotalVes ?: (p.amountUsd * p.emissionBcvRate)),
                    taxableBaseVes = BigDecimal.valueOf(inv?.taxableBaseVes ?: 0.0),
                    ivaWithheldVes = BigDecimal.valueOf(p.ivaWithheldVes),
                    voucherNumber = p.voucherNumber.ifBlank { p.receiptCode },
                    exemptVes = BigDecimal.valueOf(inv?.exemptBaseVes ?: 0.0)
                )
            }
        }
    }

    AdaptiveContentFrame {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = windowSize.horizontalPadding, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Header & Sub-Tabs
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("CxC, Retenciones & Contabilidad", style = MaterialTheme.typography.headlineSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = subTab == 0,
                            onClick = { subTab = 0 },
                            label = { Text("CxC (${openInvoices.size})") },
                            modifier = Modifier
                                .desktopPointerHover()
                                .testTag("finance_tab_cxc")
                        )
                        FilterChip(
                            selected = subTab == 1,
                            onClick = { subTab = 1 },
                            label = { Text("Diario (${state.journalEntries.size})") },
                            modifier = Modifier
                                .desktopPointerHover()
                                .testTag("finance_tab_journal")
                        )
                        FilterChip(
                            selected = subTab == 2,
                            onClick = { subTab = 2 },
                            label = { Text("TXT & SQL") },
                            modifier = Modifier
                                .desktopPointerHover()
                                .testTag("finance_tab_sql")
                        )
                    }
                }
            }

            when (subTab) {
                0 -> {
                    if (windowSize.isExpanded) {
                        // EXPANDED 2-PANE CxC WORKSPACE: Open Receivables (left) + Payment History (right)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            LazyColumn(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                contentPadding = PaddingValues(bottom = 20.dp)
                            ) {
                                item {
                                    Text("Facturas con Saldo Pendiente (CxC)", style = MaterialTheme.typography.titleMedium)
                                }
                                if (openInvoices.isEmpty()) {
                                    item { EmptyReceivablesCard() }
                                } else {
                                    items(openInvoices, key = { it.id.ifBlank { it.controlNumber } }) { inv ->
                                        OpenInvoiceCard(
                                            inv = inv,
                                            currentBcvRate = state.tenant.bcvRate,
                                            onCollect = { collectTarget = inv }
                                        )
                                    }
                                }
                            }

                            LazyColumn(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(bottom = 20.dp)
                            ) {
                                item {
                                    Text(
                                        text = "Historial de Cobros, Anticipos y Retenciones (${state.payments.size})",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }
                                if (state.payments.isEmpty()) {
                                    item {
                                        Card(
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                            shape = RoundedCornerShape(16.dp)
                                        ) {
                                            Text(
                                                text = "Aún no se registran cobros o retenciones.",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(16.dp)
                                            )
                                        }
                                    }
                                } else {
                                    items(state.payments, key = { it.id.ifBlank { it.receiptCode } }) { pay ->
                                        PaymentHistoryCard(pay = pay)
                                    }
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(bottom = 20.dp)
                        ) {
                            item { Text("Facturas con Saldo Pendiente (CxC)", style = MaterialTheme.typography.titleMedium) }
                            if (openInvoices.isEmpty()) {
                                item { EmptyReceivablesCard() }
                            } else {
                                items(openInvoices, key = { it.id.ifBlank { it.controlNumber } }) { inv ->
                                    OpenInvoiceCard(
                                        inv = inv,
                                        currentBcvRate = state.tenant.bcvRate,
                                        onCollect = { collectTarget = inv }
                                    )
                                }
                            }
                            item {
                                Text(
                                    text = "Historial de Cobros, Anticipos y Retenciones (${state.payments.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                            items(state.payments, key = { it.id.ifBlank { it.receiptCode } }) { pay ->
                                PaymentHistoryCard(pay = pay)
                            }
                        }
                    }
                }

                1 -> {
                    val journalColumns = if (windowSize.isExpanded) {
                        GridCells.Adaptive(minSize = 420.dp)
                    } else {
                        GridCells.Fixed(1)
                    }
                    LazyVerticalGrid(
                        columns = journalColumns,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(bottom = 20.dp)
                    ) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Default.AccountBalance, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        Column {
                                            Text("Contabilidad Automática por Eventos", style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                text = if (state.tenant.periodClosed) "Período CERRADO" else "Período ABIERTO • Partida Doble Debe = Haber",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (state.journalEntries.isEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                    Text(
                                        text = "Los asientos contables balanceados se generan automáticamente al emitir facturas, notas de crédito, anticipos de taller, consumos BOM o cobros CxC.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            }
                        } else {
                            items(state.journalEntries, key = { it.id.ifBlank { it.referenceNumber + it.totalDebitVes } }) { entry ->
                                JournalEntryCard(entry = entry)
                            }
                        }
                    }
                }

                2 -> {
                    if (windowSize.isExpanded) {
                        // EXPANDED 2-PANE SIDE-BY-SIDE TXT & POSTGRESQL WORKSPACE
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(0.45f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState())
                            ) {
                                TxtExportCard(
                                    txtExportContent = txtExportContent,
                                    onCopy = {
                                        clipboard.setText(AnnotatedString(txtExportContent))
                                        onShowMessage("Archivo TXT de Retenciones copiado al portapapeles")
                                    }
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .weight(0.55f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState())
                            ) {
                                SqlExportCard(
                                    onCopy = {
                                        clipboard.setText(AnnotatedString(PostgreSqlSchemaExporter.fullSchemaSql))
                                        onShowMessage("DDL PostgreSQL + Trigger de inmutabilidad copiado")
                                    }
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(bottom = 20.dp)
                        ) {
                            item {
                                TxtExportCard(
                                    txtExportContent = txtExportContent,
                                    onCopy = {
                                        clipboard.setText(AnnotatedString(txtExportContent))
                                        onShowMessage("Archivo TXT de Retenciones copiado al portapapeles")
                                    }
                                )
                            }
                            item {
                                SqlExportCard(
                                    onCopy = {
                                        clipboard.setText(AnnotatedString(PostgreSqlSchemaExporter.fullSchemaSql))
                                        onShowMessage("DDL PostgreSQL + Trigger de inmutabilidad copiado")
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    collectTarget?.let { inv ->
        RegisterCollectionDialog(
            invoice = inv,
            currentBcvRate = state.tenant.bcvRate,
            onDismiss = { collectTarget = null },
            onConfirm = { amountUsd, settleRate, method, ivaRet, islrRet, voucher ->
                viewModel.registerCollection(inv, amountUsd, settleRate, method, ivaRet, islrRet, voucher)
                collectTarget = null
            }
        )
    }
}

@Composable
private fun EmptyReceivablesCard() {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp)
    ) {
        Text(
            text = "Cartera al día: no hay facturas a crédito con saldo pendiente. Emite una factura parcial o a crédito en el POS para gestionar cobros con diferencial cambiario y retenciones IVA/ISLR.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp)
        )
    }
}

@Composable
private fun OpenInvoiceCard(
    inv: FiscalDocumentDoc,
    currentBcvRate: Double,
    onCollect: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("${inv.documentNumber} • ${inv.customerName}", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Saldo $${"%.2f".format(inv.balanceDueUsd)}",
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Text(
                text = "Emisión BCV Bs ${"%.2f".format(inv.frozenBcvRate)} → Actual BCV Bs ${"%.2f".format(currentBcvRate)}",
                fontFamily = JetBrainsMonoFamily,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onCollect,
                modifier = Modifier
                    .fillMaxWidth()
                    .desktopPointerHover()
            ) {
                Icon(Icons.Default.Payments, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Registrar Cobro + Retenciones / Dif. Cambiario")
            }
        }
    }
}

@Composable
private fun PaymentHistoryCard(pay: PaymentRecordDoc) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("${pay.receiptCode} (${pay.paymentKind})", fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                Text("$${"%.2f".format(pay.amountUsd)}", fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.tertiary)
            }
            Text("${pay.customerName} • Ref ${pay.referenceDocNumber}", style = MaterialTheme.typography.bodySmall)
            Text(
                text = "Dif. Cambiario: Bs ${"%.2f".format(pay.differentialVes)} | Ret. IVA: Bs ${"%.2f".format(pay.ivaWithheldVes)} | ISLR: Bs ${"%.2f".format(pay.islrWithheldVes)}",
                fontFamily = JetBrainsMonoFamily,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun JournalEntryCard(entry: JournalEntryDoc) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(entry.eventType, fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(6.dp)) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.Balance, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(12.dp))
                        Text("Debe = Haber", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                    }
                }
            }
            Text(entry.description, style = MaterialTheme.typography.titleSmall)
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = entry.linesSummary,
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(10.dp)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Total Debe: Bs ${"%.2f".format(entry.totalDebitVes)}", fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                Text("Total Haber: Bs ${"%.2f".format(entry.totalCreditVes)}", fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun TxtExportCard(
    txtExportContent: String,
    onCopy: () -> Unit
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Description, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Text("Exportación TXT Retenciones IVA", style = MaterialTheme.typography.titleMedium)
                }
                OutlinedButton(
                    onClick = onCopy,
                    modifier = Modifier.desktopPointerHover()
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copiar TXT")
                }
            }
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = txtExportContent,
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
    }
}

@Composable
private fun SqlExportCard(onCopy: () -> Unit) {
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
                Text(
                    text = "Esquema PostgreSQL 16+ & Trigger ACID",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = onCopy,
                    modifier = Modifier.desktopPointerHover()
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copiar SQL")
                }
            }
            HorizontalDivider()
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = PostgreSqlSchemaExporter.fullSchemaSql,
                    fontFamily = JetBrainsMonoFamily,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
    }
}

@Composable
private fun RegisterCollectionDialog(
    invoice: FiscalDocumentDoc,
    currentBcvRate: Double,
    onDismiss: () -> Unit,
    onConfirm: (Double, Double, String, Double, Double, String) -> Unit
) {
    var amountText by remember { mutableStateOf("%.2f".format(invoice.balanceDueUsd)) }
    var settleRateText by remember { mutableStateOf("%.2f".format(currentBcvRate)) }
    var ivaRetPct by remember { mutableStateOf("75") }
    var islrPct by remember { mutableStateOf("2") }
    var voucher by remember { mutableStateOf("202612000001") }

    val amt = amountText.replace(",", ".").toDoubleOrNull() ?: 0.0
    val settle = settleRateText.replace(",", ".").toDoubleOrNull() ?: currentBcvRate
    val diffPreview = if (amt > 0.0 && settle > 0.0) {
        FiscalMathEngine.calculateExchangeDifferential(
            amountUsd = BigDecimal.valueOf(amt),
            emissionBcvRate = BigDecimal.valueOf(invoice.frozenBcvRate),
            settlementBcvRate = BigDecimal.valueOf(settle)
        )
    } else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cobro CxC + Diferencial Cambiario") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${invoice.documentNumber} • Emisión BCV Bs ${"%.2f".format(invoice.frozenBcvRate)}", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = amountText, onValueChange = { amountText = it }, label = { Text("Cobro USD") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = settleRateText, onValueChange = { settleRateText = it }, label = { Text("BCV Cobro") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = ivaRetPct, onValueChange = { ivaRetPct = it }, label = { Text("Ret. IVA %") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = islrPct, onValueChange = { islrPct = it }, label = { Text("ISLR %") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
                OutlinedTextField(value = voucher, onValueChange = { voucher = it }, label = { Text("N° Comprobante Retención / Ref.") }, singleLine = true)
                diffPreview?.let { d ->
                    Surface(
                        color = if (d.isGain) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "${if (d.isGain) "Ganancia" else "Pérdida"} en Cambio: Bs ${d.differentialVes.toPlainString()}",
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = amt > 0.0 && settle > 0.0,
                onClick = {
                    onConfirm(
                        amt,
                        settle,
                        "Pago Móvil / Transf. VES",
                        ivaRetPct.replace(",", ".").toDoubleOrNull() ?: 0.0,
                        islrPct.replace(",", ".").toDoubleOrNull() ?: 0.0,
                        voucher
                    )
                }
            ) { Text("Registrar Cobro") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
