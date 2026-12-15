package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class TenantSettingsDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val companyName: String = "Confecciones Fernan2s C.A.",
    val rif: String = "J-50284910-4",
    val city: String = "Maturín",
    val state: String = "Monagas",
    val bcvRate: Double = 54.50,
    val fiscalMode: String = "IMPRENTA_DIGITAL",
    val nextSequence: Long = 1L,
    val periodClosed: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FiscalDocumentDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val idempotencyKey: String = "",
    val docType: String = "FACTURA",
    val status: String = "CERTIFIED",
    val providerMode: String = "IMPRENTA_DIGITAL",
    val documentNumber: String = "",
    val controlNumber: String = "",
    val linkedControlNumber: String? = null,
    val customerRif: String = "",
    val customerName: String = "",
    val itemsSummary: String = "",
    val paymentSummary: String = "",
    val frozenBcvRate: Double = 54.50,
    val exemptBaseVes: Double = 0.0,
    val taxableBaseVes: Double = 0.0,
    val ivaVes: Double = 0.0,
    val igtfBaseVes: Double = 0.0,
    val igtfVes: Double = 0.0,
    val grandTotalVes: Double = 0.0,
    val grandTotalUsd: Double = 0.0,
    val balanceDueUsd: Double = 0.0,
    val changeDueUsd: Double = 0.0,
    val qrPayload: String = "",
    val officialTimestampIso: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ProductionOrderDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val orderCode: String = "",
    val customerRif: String = "",
    val customerName: String = "",
    val garmentLine: String = "",
    val sizeMatrixSummary: String = "",
    val customizationNotes: String = "",
    val stage: String = "COTIZACION",
    val totalUnits: Long = 1L,
    val deliveredUnits: Long = 0L,
    val estimatedTotalUsd: Double = 0.0,
    val advancePaidUsd: Double = 0.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class InventoryItemDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sku: String = "",
    val name: String = "",
    val itemKind: String = "RAW_MATERIAL",
    val unitMeasure: String = "metros",
    val lotTone: String = "",
    val stockQty: Double = 0.0,
    val minStockQty: Double = 20.0,
    val weightedAvgCostUsd: Double = 0.0,
    val bomMetersPerUnit: Double = 1.5,
    val bomWastePercent: Double = 8.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PaymentRecordDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val receiptCode: String = "",
    val paymentKind: String = "COBRO_CXC",
    val referenceDocNumber: String = "",
    val customerRif: String = "",
    val customerName: String = "",
    val method: String = "PAGO_MOVIL_VES",
    val amountUsd: Double = 0.0,
    val emissionBcvRate: Double = 54.50,
    val settlementBcvRate: Double = 54.50,
    val differentialVes: Double = 0.0,
    val ivaWithheldVes: Double = 0.0,
    val islrWithheldVes: Double = 0.0,
    val voucherNumber: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class JournalEntryDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val eventType: String = "FACTURA_EMITIDA",
    val referenceNumber: String = "",
    val description: String = "",
    val linesSummary: String = "",
    val totalDebitVes: Double = 0.0,
    val totalCreditVes: Double = 0.0,
    val balanced: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

enum class ProductionStage(val label: String, val stepIndex: Int) {
    COTIZACION("Cotización", 0),
    PEDIDO_ANTICIPO("Pedido + Anticipo", 1),
    CORTE("Corte", 2),
    COSTURA("Costura", 3),
    BORDADO("Bordado / Estamp.", 4),
    CALIDAD("Control Calidad", 5),
    EMPAQUE("Empaque", 6),
    DESPACHO("Despacho", 7),
    FACTURADO("Facturado", 8);

    fun nextStage(): ProductionStage? = entries.firstOrNull { it.stepIndex == stepIndex + 1 }

    companion object {
        fun fromRaw(raw: String): ProductionStage =
            entries.firstOrNull { it.name == raw } ?: COTIZACION
    }
}
