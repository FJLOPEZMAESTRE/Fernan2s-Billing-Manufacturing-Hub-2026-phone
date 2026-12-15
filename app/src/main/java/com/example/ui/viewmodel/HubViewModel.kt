package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.OfflineFiscalEntity
import com.example.data.model.FiscalDocumentDoc
import com.example.data.model.InventoryItemDoc
import com.example.data.model.JournalEntryDoc
import com.example.data.model.PaymentRecordDoc
import com.example.data.model.ProductionOrderDoc
import com.example.data.model.ProductionStage
import com.example.data.model.TenantSettingsDoc
import com.example.data.repository.Fernan2sRepository
import com.example.domain.fiscal.FiscalCalculationResult
import com.example.domain.fiscal.FiscalDocumentType
import com.example.domain.fiscal.FiscalLineInput
import com.example.domain.fiscal.FiscalMathEngine
import com.example.domain.fiscal.FiscalProviderMode
import com.example.domain.fiscal.PaymentMethodType
import com.example.domain.fiscal.PaymentTenderInput
import com.example.domain.fiscal.TaxRateType
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal

sealed interface HubUiState {
    data object Loading : HubUiState
    data class Ready(
        val tenant: TenantSettingsDoc,
        val fiscalDocs: List<FiscalDocumentDoc>,
        val productionOrders: List<ProductionOrderDoc>,
        val inventoryItems: List<InventoryItemDoc>,
        val payments: List<PaymentRecordDoc>,
        val journalEntries: List<JournalEntryDoc>,
        val offlineQueue: List<OfflineFiscalEntity>,
        val offlinePosMode: Boolean
    ) : HubUiState
    data class Error(val message: String) : HubUiState
}

data class PosCartState(
    val customerRif: String = "J-30112233-4",
    val customerName: String = "Colegio Bolívar Maturín",
    val docType: FiscalDocumentType = FiscalDocumentType.FACTURA,
    val providerMode: FiscalProviderMode = FiscalProviderMode.IMPRENTA_DIGITAL,
    val lines: List<FiscalLineInput> = listOf(
        FiscalLineInput(
            sku = "UNI-CAM-OXF",
            description = "Camisa Oxford Corporativa (Bordado Pecho)",
            quantity = BigDecimal("10"),
            unitPriceUsd = BigDecimal("20.00"),
            personalizationUsd = BigDecimal("2.50"),
            taxType = TaxRateType.GENERAL
        )
    ),
    val payments: List<PaymentTenderInput> = listOf(
        PaymentTenderInput(PaymentMethodType.PAGO_MOVIL_VES, BigDecimal("6500.00"), "PM-2026"),
        PaymentTenderInput(PaymentMethodType.USD_CASH, BigDecimal("150.00"), "EFECTIVO")
    ),
    val applyIgtf: Boolean = true,
    val contingencyReason: String = "",
    val linkedControlNumber: String? = null
)

class HubViewModel(
    private val repository: Fernan2sRepository,
    private val currentUserId: String
) : ViewModel() {

    private val _offlinePosMode = MutableStateFlow(false)
    val offlinePosMode: StateFlow<Boolean> = _offlinePosMode.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _posCart = MutableStateFlow(PosCartState())
    val posCart: StateFlow<PosCartState> = _posCart.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureTenantInitialized(currentUserId)
                .onFailure { err ->
                    _snackbarMessage.value = "Error inicializando empresa: ${err.localizedMessage ?: "verifica conexión"}"
                }
        }
    }

    // Two-Tier Flow error unwrapping: unwraps CancellationException cause down to FirebaseFirestoreException
    private val baseDataFlow = combine(
        repository.observeTenantSettings(currentUserId),
        repository.observeFiscalDocuments(currentUserId),
        repository.observeProductionOrders(currentUserId),
        repository.observeInventoryItems(currentUserId),
        repository.observePayments(currentUserId)
    ) { tenant, docs, orders, inv, pays ->
        Quintuple(tenant ?: TenantSettingsDoc(userId = currentUserId), docs, orders, inv, pays)
    }

    val uiState: StateFlow<HubUiState> = combine(
        baseDataFlow,
        repository.observeJournalEntries(currentUserId),
        repository.observeOfflineFiscalQueue(currentUserId),
        _offlinePosMode
    ) { core, journals, offlineQueue, offlineMode ->
        HubUiState.Ready(
            tenant = core.first,
            fiscalDocs = core.second,
            productionOrders = core.third,
            inventoryItems = core.fourth,
            payments = core.fifth,
            journalEntries = journals,
            offlineQueue = offlineQueue,
            offlinePosMode = offlineMode
        ) as HubUiState
    }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing Fernan2s Hub streams", rootError)
            emit(HubUiState.Error(rootError.message ?: "Error al sincronizar datos con Firestore"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = HubUiState.Loading
        )

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun toggleOfflinePosMode() {
        _offlinePosMode.update { !it }
        _snackbarMessage.value = if (_offlinePosMode.value) {
            "Modo POS Offline-First activado (cola local ACID SQLite)"
        } else {
            "Modo Online + Sync Cloud activado"
        }
    }

    fun updateBcvAndFiscalMode(bcvRate: Double, mode: FiscalProviderMode, periodClosed: Boolean) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateTenantConfig(currentUserId, bcvRate, mode, periodClosed)
                .onSuccess {
                    _posCart.update { it.copy(providerMode = mode) }
                    _snackbarMessage.value = "Configuración actualizada: BCV Bs ${"%.2f".format(bcvRate)} • ${mode.shortLabel}"
                }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "No se pudo actualizar configuración" }
            _isBusy.value = false
        }
    }

    // --- POS Cart Actions ---

    fun updatePosCustomer(rif: String, name: String) {
        _posCart.update { it.copy(customerRif = rif, customerName = name) }
    }

    fun updatePosDocType(type: FiscalDocumentType) {
        _posCart.update { it.copy(docType = type) }
    }

    fun updatePosProvider(mode: FiscalProviderMode) {
        _posCart.update { it.copy(providerMode = mode) }
    }

    fun updatePosApplyIgtf(enabled: Boolean) {
        _posCart.update { it.copy(applyIgtf = enabled) }
    }

    fun updatePosContingencyReason(reason: String) {
        _posCart.update { it.copy(contingencyReason = reason) }
    }

    fun addPosLine(line: FiscalLineInput) {
        _posCart.update { it.copy(lines = it.lines + line) }
    }

    fun removePosLine(index: Int) {
        _posCart.update { cart ->
            if (index in cart.lines.indices) cart.copy(lines = cart.lines.toMutableList().apply { removeAt(index) })
            else cart
        }
    }

    fun addPosPayment(payment: PaymentTenderInput) {
        _posCart.update { it.copy(payments = it.payments + payment) }
    }

    fun removePosPayment(index: Int) {
        _posCart.update { cart ->
            if (index in cart.payments.indices) cart.copy(payments = cart.payments.toMutableList().apply { removeAt(index) })
            else cart
        }
    }

    fun emitCurrentPosDocument(tenant: TenantSettingsDoc) {
        val cart = _posCart.value
        if (cart.lines.isEmpty()) {
            _snackbarMessage.value = "Agrega al menos una línea de uniforme o servicio"
            return
        }
        val bcv = BigDecimal.valueOf(tenant.bcvRate)
        val calc: FiscalCalculationResult = FiscalMathEngine.calculateDocument(
            items = cart.lines,
            payments = cart.payments,
            bcvRate = bcv,
            applyIgtf = cart.applyIgtf
        )
        val itemsSummary = cart.lines.joinToString("; ") { "${it.quantity.stripTrailingZeros().toPlainString()}x ${it.description}" }
        val paymentSummary = if (cart.payments.isEmpty()) {
            "Crédito CxC (100%)"
        } else {
            cart.payments.joinToString(" + ") { p ->
                val cur = if (p.method.isForeignCurrency) "USD" else "VES"
                "${p.method.label}: ${p.amountInTenderCurrency} $cur"
            }
        }

        viewModelScope.launch {
            _isBusy.value = true
            repository.emitFiscalDocument(
                userId = currentUserId,
                tenant = tenant,
                docType = cart.docType,
                providerMode = cart.providerMode,
                customerRif = cart.customerRif,
                customerName = cart.customerName,
                itemsSummary = itemsSummary,
                paymentSummary = paymentSummary,
                calc = calc,
                linkedControlNumber = cart.linkedControlNumber,
                contingencyReason = cart.contingencyReason.takeIf { it.isNotBlank() },
                forceOfflineMode = _offlinePosMode.value
            )
                .onSuccess { emitted ->
                    _snackbarMessage.value = if (_offlinePosMode.value) {
                        "Guardado Offline ACID: ${emitted.documentNumber} (pendiente de sync)"
                    } else {
                        "Certificado ${emitted.documentNumber} | Ctrl ${emitted.controlNumber} + Asiento contable"
                    }
                    _posCart.update { it.copy(linkedControlNumber = null, contingencyReason = "") }
                }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Error al emitir documento fiscal" }
            _isBusy.value = false
        }
    }

    fun emitPartialCreditNoteFor(
        tenant: TenantSettingsDoc,
        original: FiscalDocumentDoc,
        refundUsd: Double,
        reason: String
    ) {
        if (refundUsd <= 0.0 || refundUsd > original.grandTotalUsd + 0.01) {
            _snackbarMessage.value = "El monto de la Nota de Crédito debe estar entre $0.01 y $${"%.2f".format(original.grandTotalUsd)}"
            return
        }
        val bcv = BigDecimal.valueOf(original.frozenBcvRate)
        val origHasIva = original.ivaVes > 0.0
        val taxType = if (origHasIva) TaxRateType.GENERAL else TaxRateType.EXENTO
        val baseUsd = if (origHasIva) {
            BigDecimal.valueOf(refundUsd).divide(BigDecimal("1.16"), 4, java.math.RoundingMode.HALF_UP)
        } else {
            BigDecimal.valueOf(refundUsd)
        }
        val items = listOf(
            FiscalLineInput(
                sku = "NC-DEV",
                description = "Devolución/Ajuste NC ($reason) ref ${original.documentNumber}",
                quantity = BigDecimal.ONE,
                unitPriceUsd = FiscalMathEngine.roundMoney(baseUsd),
                taxType = taxType
            )
        )
        val origCalc = FiscalMathEngine.calculateDocument(
            items = listOf(
                FiscalLineInput(
                    sku = "ORIG",
                    description = original.itemsSummary.take(80),
                    quantity = BigDecimal.ONE,
                    unitPriceUsd = if (origHasIva) {
                        BigDecimal.valueOf(original.taxableBaseVes).divide(bcv, 2, java.math.RoundingMode.HALF_UP)
                    } else {
                        BigDecimal.valueOf(original.exemptBaseVes).divide(bcv, 2, java.math.RoundingMode.HALF_UP)
                    },
                    taxType = taxType
                )
            ),
            payments = if (original.igtfVes > 0.0) {
                listOf(PaymentTenderInput(PaymentMethodType.USD_CASH, BigDecimal.valueOf(original.igtfBaseVes).divide(bcv, 2, java.math.RoundingMode.HALF_UP)))
            } else emptyList(),
            bcvRate = bcv,
            applyIgtf = original.igtfVes > 0.0
        )
        val ncCalc = try {
            FiscalMathEngine.calculatePartialCreditNote(origCalc, items, refundInForeignCurrency = original.igtfVes > 0.0)
        } catch (_: Exception) {
            FiscalMathEngine.calculateDocument(items, emptyList(), bcv, applyIgtf = false)
        }

        viewModelScope.launch {
            _isBusy.value = true
            repository.emitFiscalDocument(
                userId = currentUserId,
                tenant = tenant,
                docType = FiscalDocumentType.NOTA_CREDITO,
                providerMode = FiscalProviderMode.fromRaw(original.providerMode),
                customerRif = original.customerRif,
                customerName = original.customerName,
                itemsSummary = "NC Parcial: $reason (Ref: ${original.controlNumber})",
                paymentSummary = "Crédito a favor cliente",
                calc = ncCalc,
                linkedControlNumber = original.controlNumber
            )
                .onSuccess { nc ->
                    _snackbarMessage.value = "Nota de Crédito ${nc.documentNumber} vinculada a ${original.controlNumber}"
                }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "No se pudo emitir la Nota de Crédito" }
            _isBusy.value = false
        }
    }

    fun syncOfflineQueue() {
        viewModelScope.launch {
            _isBusy.value = true
            repository.syncPendingOfflineDocuments(currentUserId)
                .onSuccess { synced ->
                    _snackbarMessage.value = if (synced > 0) {
                        "Sincronizados $synced documentos fiscales offline con la nube"
                    } else {
                        "No hay documentos offline pendientes por sincronizar"
                    }
                }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Error al sincronizar cola offline" }
            _isBusy.value = false
        }
    }

    // --- Taller de Confección ---

    fun createProductionOrder(
        customerRif: String,
        customerName: String,
        garmentLine: String,
        sizeMatrix: String,
        customization: String,
        totalUnits: Long,
        estimatedTotalUsd: Double,
        advancePaidUsd: Double,
        bcvRate: Double
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.createProductionOrder(
                userId = currentUserId,
                customerRif = customerRif,
                customerName = customerName,
                garmentLine = garmentLine,
                sizeMatrixSummary = sizeMatrix,
                customizationNotes = customization,
                totalUnits = totalUnits,
                estimatedTotalUsd = estimatedTotalUsd,
                advancePaidUsd = advancePaidUsd,
                bcvRate = bcvRate
            )
                .onSuccess { _snackbarMessage.value = "Orden de confección registrada en taller" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Error al crear orden" }
            _isBusy.value = false
        }
    }

    fun advanceOrderStage(
        order: ProductionOrderDoc,
        additionalDelivered: Long = 0L,
        additionalAdvanceUsd: Double = 0.0,
        bcvRate: Double = 54.50
    ) {
        val current = ProductionStage.fromRaw(order.stage)
        val next = current.nextStage() ?: return
        viewModelScope.launch {
            _isBusy.value = true
            repository.advanceProductionOrder(
                userId = currentUserId,
                order = order,
                newStage = next,
                additionalDeliveredUnits = additionalDelivered,
                additionalAdvanceUsd = additionalAdvanceUsd,
                bcvRate = bcvRate
            )
                .onSuccess { _snackbarMessage.value = "${order.orderCode} avanzó a ${next.label}" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "No se pudo avanzar la orden" }
            _isBusy.value = false
        }
    }

    // --- Inventario & BOM ---

    fun addInventoryItem(
        sku: String,
        name: String,
        itemKind: String,
        unitMeasure: String,
        lotTone: String,
        stockQty: Double,
        minStockQty: Double,
        avgCostUsd: Double,
        bomMeters: Double,
        bomWastePct: Double
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.addInventoryItem(
                userId = currentUserId,
                sku = sku,
                name = name,
                itemKind = itemKind,
                unitMeasure = unitMeasure,
                lotTone = lotTone,
                stockQty = stockQty,
                minStockQty = minStockQty,
                weightedAvgCostUsd = avgCostUsd,
                bomMetersPerUnit = bomMeters,
                bomWastePercent = bomWastePct
            )
                .onSuccess { _snackbarMessage.value = "Ítem $sku agregado al inventario perpetuo" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Error al agregar ítem" }
            _isBusy.value = false
        }
    }

    fun consumeBomMaterial(item: InventoryItemDoc, garmentUnits: Int, orderCode: String, bcvRate: Double) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.consumeBomForWorkshop(currentUserId, item, garmentUnits, orderCode, bcvRate)
                .onSuccess { consumed ->
                    _snackbarMessage.value = "BOM aplicado: -${"%.2f".format(consumed)} ${item.unitMeasure} (incl. merma ${item.bomWastePercent}%) + Asiento contable"
                }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Error al descontar BOM" }
            _isBusy.value = false
        }
    }

    // --- Cobros CxC & Retenciones ---

    fun registerCollection(
        invoice: FiscalDocumentDoc,
        amountUsd: Double,
        settlementBcvRate: Double,
        methodLabel: String,
        ivaWithholdingPct: Double,
        islrPct: Double,
        voucherNumber: String
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.registerReceivableCollection(
                userId = currentUserId,
                invoice = invoice,
                amountUsd = amountUsd,
                settlementBcvRate = settlementBcvRate,
                methodLabel = methodLabel,
                ivaWithholdingPct = ivaWithholdingPct,
                islrPct = islrPct,
                voucherNumber = voucherNumber
            )
                .onSuccess {
                    _snackbarMessage.value = "Cobro registrado con diferencial cambiario y asiento automático"
                }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "Error al registrar cobro" }
            _isBusy.value = false
        }
    }

    private data class Quintuple<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E
    )

    private companion object {
        const val TAG = "HubViewModel"
    }
}
