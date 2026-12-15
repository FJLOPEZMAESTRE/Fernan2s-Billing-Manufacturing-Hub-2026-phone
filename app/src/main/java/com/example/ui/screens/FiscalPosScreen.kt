package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.FiscalDocumentDoc
import com.example.domain.fiscal.FiscalCalculationResult
import com.example.domain.fiscal.FiscalDocumentType
import com.example.domain.fiscal.FiscalLineInput
import com.example.domain.fiscal.FiscalMathEngine
import com.example.domain.fiscal.FiscalProviderMode
import com.example.domain.fiscal.PaymentMethodType
import com.example.domain.fiscal.PaymentTenderInput
import com.example.domain.fiscal.TaxRateType
import com.example.ui.components.AdaptiveContentFrame
import com.example.ui.components.HubWindowSize
import com.example.ui.components.desktopPointerHover
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.viewmodel.HubUiState
import com.example.ui.viewmodel.HubViewModel
import com.example.ui.viewmodel.PosCartState
import java.math.BigDecimal

@Composable
fun FiscalPosScreen(
    state: HubUiState.Ready,
    cart: PosCartState,
    isBusy: Boolean,
    windowSize: HubWindowSize = HubWindowSize.COMPACT,
    viewModel: HubViewModel
) {
    var showAddLineDialog by remember { mutableStateOf(false) }
    var showAddPaymentDialog by remember { mutableStateOf(false) }
    var creditNoteTarget by remember { mutableStateOf<FiscalDocumentDoc?>(null) }
    var qrPreviewDoc by remember { mutableStateOf<FiscalDocumentDoc?>(null) }

    val bcvRate = remember(state.tenant.bcvRate) { BigDecimal.valueOf(state.tenant.bcvRate) }
    val liveCalc = remember(cart.lines, cart.payments, bcvRate, cart.applyIgtf) {
        FiscalMathEngine.calculateDocument(
            items = cart.lines,
            payments = cart.payments,
            bcvRate = bcvRate,
            applyIgtf = cart.applyIgtf
        )
    }

    AdaptiveContentFrame {
        if (windowSize.isExpanded) {
            // EXPANDED DESKTOP POS WORKSTATION: Two independent panes
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = windowSize.horizontalPadding, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Left Pane (56%): Header, Customer, Line Items, Certified Ledger
                LazyColumn(
                    modifier = Modifier
                        .weight(0.56f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    item {
                        PosHeaderCard(state = state, cart = cart, viewModel = viewModel)
                    }
                    item {
                        PosItemsCard(
                            cart = cart,
                            liveCalc = liveCalc,
                            viewModel = viewModel,
                            onShowAddLine = { showAddLineDialog = true }
                        )
                    }
                    item {
                        Text(
                            text = "Documentos Certificados Inmutables (${state.fiscalDocs.size})",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    if (state.fiscalDocs.isEmpty()) {
                        item { EmptyCertifiedLedgerCard() }
                    } else {
                        items(state.fiscalDocs, key = { it.id.ifBlank { it.controlNumber } }) { doc ->
                            CertifiedFiscalDocCard(
                                doc = doc,
                                onShowQr = { qrPreviewDoc = doc },
                                onIssueCreditNote = { creditNoteTarget = doc }
                            )
                        }
                    }
                }

                // Right Pane (44%): Always-visible Checkout Register + IGTF 3% + Emit Button
                Column(
                    modifier = Modifier
                        .weight(0.44f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    PosPaymentsAndSummaryCard(
                        state = state,
                        cart = cart,
                        liveCalc = liveCalc,
                        isBusy = isBusy,
                        viewModel = viewModel,
                        onShowAddPayment = { showAddPaymentDialog = true }
                    )
                }
            }
        } else {
            // COMPACT & MEDIUM SINGLE-COLUMN FLOW
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    horizontal = windowSize.horizontalPadding,
                    vertical = 16.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item { PosHeaderCard(state = state, cart = cart, viewModel = viewModel) }
                item {
                    PosItemsCard(
                        cart = cart,
                        liveCalc = liveCalc,
                        viewModel = viewModel,
                        onShowAddLine = { showAddLineDialog = true }
                    )
                }
                item {
                    PosPaymentsAndSummaryCard(
                        state = state,
                        cart = cart,
                        liveCalc = liveCalc,
                        isBusy = isBusy,
                        viewModel = viewModel,
                        onShowAddPayment = { showAddPaymentDialog = true }
                    )
                }
                item {
                    Text(
                        text = "Documentos Certificados Inmutables (${state.fiscalDocs.size})",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                if (state.fiscalDocs.isEmpty()) {
                    item { EmptyCertifiedLedgerCard() }
                } else {
                    items(state.fiscalDocs, key = { it.id.ifBlank { it.controlNumber } }) { doc ->
                        CertifiedFiscalDocCard(
                            doc = doc,
                            onShowQr = { qrPreviewDoc = doc },
                            onIssueCreditNote = { creditNoteTarget = doc }
                        )
                    }
                }
            }
        }
    }

    if (showAddLineDialog) {
        AddPosLineDialog(
            onDismiss = { showAddLineDialog = false },
            onAdd = { line ->
                viewModel.addPosLine(line)
                showAddLineDialog = false
            }
        )
    }

    if (showAddPaymentDialog) {
        AddPosPaymentDialog(
            onDismiss = { showAddPaymentDialog = false },
            onAdd = { payment ->
                viewModel.addPosPayment(payment)
                showAddPaymentDialog = false
            }
        )
    }

    creditNoteTarget?.let { target ->
        PartialCreditNoteDialog(
            original = target,
            onDismiss = { creditNoteTarget = null },
            onConfirm = { refundUsd, reason ->
                viewModel.emitPartialCreditNoteFor(state.tenant, target, refundUsd, reason)
                creditNoteTarget = null
            }
        )
    }

    qrPreviewDoc?.let { doc ->
        AlertDialog(
            onDismissRequest = { qrPreviewDoc = null },
            title = { Text("Certificación Fiscal ${doc.documentNumber}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("N° Control: ${doc.controlNumber}", fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Bold)
                    Text("Idempotency Key: ${doc.idempotencyKey}", fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.labelSmall)
                    Text("Fecha Oficial: ${doc.officialTimestampIso}", style = MaterialTheme.typography.bodySmall)
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = doc.qrPayload,
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = { qrPreviewDoc = null }) { Text("Cerrar") }
            }
        )
    }
}

@Composable
private fun PosHeaderCard(
    state: HubUiState.Ready,
    cart: PosCartState,
    viewModel: HubViewModel
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(20.dp)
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
                Text("Emisión Fiscal POS", style = MaterialTheme.typography.titleLarge)
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "BCV Bs ${"%.2f".format(state.tenant.bcvRate)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FiscalDocumentType.entries.forEach { type ->
                    FilterChip(
                        selected = cart.docType == type,
                        onClick = { viewModel.updatePosDocType(type) },
                        label = { Text(type.label) },
                        modifier = Modifier.desktopPointerHover()
                    )
                }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FiscalProviderMode.entries.forEach { mode ->
                    FilterChip(
                        selected = cart.providerMode == mode,
                        onClick = { viewModel.updatePosProvider(mode) },
                        label = { Text(mode.shortLabel) },
                        modifier = Modifier.desktopPointerHover()
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = cart.customerRif,
                    onValueChange = { viewModel.updatePosCustomer(it, cart.customerName) },
                    label = { Text("RIF Receptor") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(0.42f)
                        .testTag("pos_customer_rif_input")
                )
                OutlinedTextField(
                    value = cart.customerName,
                    onValueChange = { viewModel.updatePosCustomer(cart.customerRif, it) },
                    label = { Text("Razón Social") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(0.58f)
                        .testTag("pos_customer_name_input")
                )
            }

            if (cart.providerMode == FiscalProviderMode.CONTINGENCIA) {
                OutlinedTextField(
                    value = cart.contingencyReason,
                    onValueChange = { viewModel.updatePosContingencyReason(it) },
                    label = { Text("Motivo de contingencia (ej. Falla eléctrica)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun PosItemsCard(
    cart: PosCartState,
    liveCalc: FiscalCalculationResult,
    viewModel: HubViewModel,
    onShowAddLine: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(20.dp)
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
                Text("Ítems de Uniformes & Personalización", style = MaterialTheme.typography.titleMedium)
                TextButton(
                    onClick = onShowAddLine,
                    modifier = Modifier
                        .desktopPointerHover()
                        .testTag("pos_add_line_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Agregar")
                }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = {
                        viewModel.addPosLine(
                            FiscalLineInput("ESC-CHEM-M", "Chemise Escolar (Exento)", BigDecimal("5"), BigDecimal("11.00"), taxType = TaxRateType.EXENTO)
                        )
                    },
                    label = { Text("+ Chemise Escolar (Exento)") },
                    modifier = Modifier.desktopPointerHover()
                )
                AssistChip(
                    onClick = {
                        viewModel.addPosLine(
                            FiscalLineInput("IND-BRAGA-XL", "Braga Drill + Recargo XL + Bordado", BigDecimal("4"), BigDecimal("28.00"), sizeSurchargeUsd = BigDecimal("3.00"), personalizationUsd = BigDecimal("2.50"), taxType = TaxRateType.GENERAL)
                        )
                    },
                    label = { Text("+ Braga Industrial XL") },
                    modifier = Modifier.desktopPointerHover()
                )
                AssistChip(
                    onClick = {
                        viewModel.addPosLine(
                            FiscalLineInput("MED-SCRUB-M", "Uniforme Médico Antifluido", BigDecimal("3"), BigDecimal("24.00"), personalizationUsd = BigDecimal("2.00"), taxType = TaxRateType.GENERAL)
                        )
                    },
                    label = { Text("+ Uniforme Médico") },
                    modifier = Modifier.desktopPointerHover()
                )
            }

            if (cart.lines.isEmpty()) {
                Text(
                    text = "Sin ítems en carrito. Usa los accesos rápidos o pulsa Agregar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                liveCalc.lines.forEachIndexed { idx, line ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${line.quantity.stripTrailingZeros().toPlainString()}x ${line.description}",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "${line.taxType.label} • Unit $${line.effectiveUnitPriceUsd} • IVA $${line.taxAmountUsd}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "$${line.totalLineUsd}",
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        IconButton(
                            onClick = { viewModel.removePosLine(idx) },
                            modifier = Modifier.desktopPointerHover()
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Quitar línea", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PosPaymentsAndSummaryCard(
    state: HubUiState.Ready,
    cart: PosCartState,
    liveCalc: FiscalCalculationResult,
    isBusy: Boolean,
    viewModel: HubViewModel,
    onShowAddPayment: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(20.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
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
                Text("Pagos Mixtos & Motor IGTF 3%", style = MaterialTheme.typography.titleMedium)
                TextButton(
                    onClick = onShowAddPayment,
                    modifier = Modifier
                        .desktopPointerHover()
                        .testTag("pos_add_payment_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Pago")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Aplicar IGTF 3% a divisas percibidas", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = cart.applyIgtf,
                    onCheckedChange = { viewModel.updatePosApplyIgtf(it) }
                )
            }

            cart.payments.forEachIndexed { idx, p ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(p.method.label, style = MaterialTheme.typography.titleSmall)
                        if (p.reference.isNotBlank()) {
                            Text("Ref: ${p.reference}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Text(
                        text = if (p.method.isForeignCurrency) "$${p.amountInTenderCurrency} USD" else "Bs ${p.amountInTenderCurrency}",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    IconButton(
                        onClick = { viewModel.removePosPayment(idx) },
                        modifier = Modifier.desktopPointerHover()
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Quitar pago", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }

            HorizontalDivider()

            FiscalSummaryRow("Base Exenta", "$${liveCalc.exemptBaseUsd}", "Bs ${liveCalc.exemptBaseVes}")
            FiscalSummaryRow("Base Gravada IVA", "$${liveCalc.taxableBaseGeneralUsd.add(liveCalc.taxableBaseReducedUsd)}", "Bs ${liveCalc.taxableBaseGeneralVes.add(liveCalc.taxableBaseReducedVes)}")
            FiscalSummaryRow("IVA Calculado", "$${liveCalc.totalTaxIvaUsd}", "Bs ${liveCalc.totalTaxIvaVes}")
            FiscalSummaryRow(
                label = "IGTF 3% (sobre $${liveCalc.appliedForeignBaseForIgtfUsd} div.)",
                usd = "$${liveCalc.igtfAmountUsd}",
                ves = "Bs ${liveCalc.igtfAmountVes}",
                highlight = liveCalc.igtfAmountUsd > BigDecimal.ZERO
            )
            HorizontalDivider()
            FiscalSummaryRow(
                label = "TOTAL FISCAL",
                usd = "$${liveCalc.grandTotalUsd}",
                ves = "Bs ${liveCalc.grandTotalVes}",
                bold = true
            )
            if (liveCalc.changeDueUsd > BigDecimal.ZERO) {
                FiscalSummaryRow("Vuelto Exacto (sin IGTF)", "$${liveCalc.changeDueUsd}", "Bs ${liveCalc.changeDueVes}", highlight = true)
            }
            if (liveCalc.balanceDueUsd > BigDecimal.ZERO) {
                FiscalSummaryRow("Saldo a Crédito (CxC)", "$${liveCalc.balanceDueUsd}", "Bs ${liveCalc.balanceDueVes}", isAlert = true)
            }

            Spacer(Modifier.height(6.dp))
            Button(
                onClick = { viewModel.emitCurrentPosDocument(state.tenant) },
                enabled = !isBusy && cart.lines.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .desktopPointerHover()
                    .testTag("emit_fiscal_document_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (state.offlinePosMode) "Emitir y Guardar Offline (ACID)"
                    else "Certificar ${cart.docType.label} Inmutable",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun EmptyCertifiedLedgerCard() {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(16.dp)
    ) {
        Text(
            text = "Sin documentos emitidos. Ninguna factura certificada puede editarse o eliminarse (solo vincular Notas de Crédito/Débito).",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(16.dp)
        )
    }
}

@Composable
private fun CertifiedFiscalDocCard(
    doc: FiscalDocumentDoc,
    onShowQr: () -> Unit,
    onIssueCreditNote: () -> Unit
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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        Icons.Default.Lock,
                        contentDescription = "Documento inmutable",
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "${doc.documentNumber} • Ctrl ${doc.controlNumber}",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                Text(
                    text = "$${"%.2f".format(doc.grandTotalUsd)}",
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    color = if (doc.docType == "NOTA_CREDITO") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = "${doc.customerName} (${doc.customerRif})",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = "Bs ${"%.2f".format(doc.grandTotalVes)} | IVA Bs ${"%.2f".format(doc.ivaVes)} | IGTF Bs ${"%.2f".format(doc.igtfVes)} | Tasa ${"%.2f".format(doc.frozenBcvRate)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (doc.linkedControlNumber != null) {
                Text(
                    text = "Vinculado a Control: ${doc.linkedControlNumber}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onShowQr,
                    modifier = Modifier
                        .weight(1f)
                        .desktopPointerHover()
                ) {
                    Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("QR / Control")
                }
                if (doc.docType == "FACTURA") {
                    OutlinedButton(
                        onClick = onIssueCreditNote,
                        modifier = Modifier
                            .weight(1f)
                            .desktopPointerHover()
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Nota Crédito")
                    }
                }
            }
        }
    }
}

@Composable
private fun FiscalSummaryRow(
    label: String,
    usd: String,
    ves: String,
    bold: Boolean = false,
    highlight: Boolean = false,
    isAlert: Boolean = false
) {
    val color = when {
        isAlert -> MaterialTheme.colorScheme.error
        highlight -> MaterialTheme.colorScheme.secondary
        bold -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = color
        )
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = usd,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold,
                style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                color = color
            )
            Text(
                text = ves,
                fontFamily = JetBrainsMonoFamily,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AddPosLineDialog(
    onDismiss: () -> Unit,
    onAdd: (FiscalLineInput) -> Unit
) {
    var desc by remember { mutableStateOf("Pantalón Gabardina Corporativo") }
    var qty by remember { mutableStateOf("5") }
    var price by remember { mutableStateOf("22.00") }
    var surcharge by remember { mutableStateOf("0.00") }
    var embroidery by remember { mutableStateOf("2.00") }
    var taxType by remember { mutableStateOf(TaxRateType.GENERAL) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Agregar Ítem de Confección") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Descripción") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = qty, onValueChange = { qty = it }, label = { Text("Cant.") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = price, onValueChange = { price = it }, label = { Text("Precio USD") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = surcharge, onValueChange = { surcharge = it }, label = { Text("Rec. Talla") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = embroidery, onValueChange = { embroidery = it }, label = { Text("Bordado USD") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TaxRateType.entries.forEach { t ->
                        FilterChip(selected = taxType == t, onClick = { taxType = t }, label = { Text(t.label) })
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val q = qty.toBigDecimalOrNull() ?: BigDecimal.ONE
                val p = price.toBigDecimalOrNull() ?: BigDecimal.ZERO
                val s = surcharge.toBigDecimalOrNull() ?: BigDecimal.ZERO
                val e = embroidery.toBigDecimalOrNull() ?: BigDecimal.ZERO
                if (desc.isNotBlank() && q > BigDecimal.ZERO) {
                    onAdd(FiscalLineInput("CUSTOM", desc.trim(), q, p, s, e, BigDecimal.ZERO, taxType))
                }
            }) { Text("Agregar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun AddPosPaymentDialog(
    onDismiss: () -> Unit,
    onAdd: (PaymentTenderInput) -> Unit
) {
    var method by remember { mutableStateOf(PaymentMethodType.USD_CASH) }
    var amount by remember { mutableStateOf("100.00") }
    var ref by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Registrar Forma de Pago") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PaymentMethodType.entries.forEach { m ->
                        FilterChip(selected = method == m, onClick = { method = m }, label = { Text(m.label) })
                    }
                }
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text(if (method.isForeignCurrency) "Monto en USD" else "Monto en Bolívares (VES)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = ref,
                    onValueChange = { ref = it },
                    label = { Text("Referencia / Lote (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val amt = amount.toBigDecimalOrNull() ?: BigDecimal.ZERO
                if (amt > BigDecimal.ZERO) onAdd(PaymentTenderInput(method, amt, ref.trim()))
            }) { Text("Añadir Pago") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun PartialCreditNoteDialog(
    original: FiscalDocumentDoc,
    onDismiss: () -> Unit,
    onConfirm: (Double, String) -> Unit
) {
    var amountText by remember { mutableStateOf("%.2f".format(original.grandTotalUsd / 2.0)) }
    var reason by remember { mutableStateOf("Ajuste de talla / devolución parcial") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nota de Crédito Parcial") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Vinculada a ${original.documentNumber} (Ctrl ${original.controlNumber}) usando tasa BCV histórica Bs ${"%.2f".format(original.frozenBcvRate)}.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Monto devolución USD (máx $${"%.2f".format(original.grandTotalUsd)})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Motivo fiscal") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val amt = amountText.replace(",", ".").toDoubleOrNull() ?: 0.0
                if (amt > 0.0 && reason.isNotBlank()) onConfirm(amt, reason)
            }) { Text("Emitir NC") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
