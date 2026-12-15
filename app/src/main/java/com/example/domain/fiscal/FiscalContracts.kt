package com.example.domain.fiscal

import java.math.BigDecimal

/**
 * Enums fiscales y contratos canónicos alineados con Providencia SNAT/2026/00093 (Venezuela).
 */
enum class FiscalDocumentType(val code: String, val label: String) {
    FACTURA("FAC", "Factura Fiscal"),
    NOTA_CREDITO("NC", "Nota de Crédito"),
    NOTA_DEBITO("ND", "Nota de Débito");

    companion object {
        fun fromRaw(raw: String): FiscalDocumentType =
            entries.firstOrNull { it.name == raw || it.code == raw } ?: FACTURA
    }
}

enum class FiscalProviderMode(val label: String, val shortLabel: String) {
    IMPRENTA_DIGITAL("Imprenta Digital Autorizada (SNAT/2026/00093)", "Imprenta Digital"),
    MAQUINA_FISCAL("Máquina Fiscal Local (Puente WS)", "Máquina Fiscal"),
    CONTINGENCIA("Talonario de Contingencia Manual", "Contingencia");

    companion object {
        fun fromRaw(raw: String): FiscalProviderMode =
            entries.firstOrNull { it.name == raw } ?: IMPRENTA_DIGITAL
    }
}

enum class FiscalDocumentStatus(val label: String) {
    PENDING_OFFLINE("Pendiente Offline"),
    CERTIFIED("Certificado Inmutable"),
    CONTINGENCY_RECORDED("Contingencia Registrada");

    companion object {
        fun fromRaw(raw: String): FiscalDocumentStatus =
            entries.firstOrNull { it.name == raw } ?: CERTIFIED
    }
}

enum class TaxRateType(val label: String, val rate: BigDecimal) {
    EXENTO("Exento 0%", BigDecimal.ZERO),
    REDUCIDO("Reducido 8%", BigDecimal("0.08")),
    GENERAL("General 16%", BigDecimal("0.16")),
    LUJO("Adicional 31%", BigDecimal("0.31"));

    companion object {
        fun fromRaw(raw: String): TaxRateType =
            entries.firstOrNull { it.name == raw } ?: GENERAL
    }
}

enum class PaymentMethodType(
    val label: String,
    val isForeignCurrency: Boolean,
    val subjectToIgtf: Boolean
) {
    USD_CASH("Divisas Efectivo (USD)", true, true),
    ZELLE("Zelle / Transf. USD", true, true),
    PAGO_MOVIL_VES("Pago Móvil (VES)", false, false),
    TRANSFERENCIA_VES("Transferencia Bancaria (VES)", false, false),
    POS_DEBIT_VES("Punto de Venta (VES)", false, false),
    ANTICIPO_APLICADO("Anticipo de Cliente", false, false),
    NOTA_CREDITO_APLICADA("Nota de Crédito", false, false);

    companion object {
        fun fromRaw(raw: String): PaymentMethodType =
            entries.firstOrNull { it.name == raw } ?: PAGO_MOVIL_VES
    }
}

data class FiscalLineInput(
    val sku: String,
    val description: String,
    val quantity: BigDecimal,
    val unitPriceUsd: BigDecimal,
    val sizeSurchargeUsd: BigDecimal = BigDecimal.ZERO,
    val personalizationUsd: BigDecimal = BigDecimal.ZERO,
    val discountPercent: BigDecimal = BigDecimal.ZERO,
    val taxType: TaxRateType = TaxRateType.GENERAL
)

data class FiscalLineBreakdown(
    val sku: String,
    val description: String,
    val quantity: BigDecimal,
    val effectiveUnitPriceUsd: BigDecimal,
    val netSubtotalUsd: BigDecimal,
    val netSubtotalVes: BigDecimal,
    val taxType: TaxRateType,
    val taxAmountUsd: BigDecimal,
    val taxAmountVes: BigDecimal,
    val totalLineUsd: BigDecimal,
    val totalLineVes: BigDecimal
)

data class PaymentTenderInput(
    val method: PaymentMethodType,
    val amountInTenderCurrency: BigDecimal, // USD if method.isForeignCurrency else VES
    val reference: String = ""
)

data class FiscalCalculationResult(
    val bcvRate: BigDecimal,
    val lines: List<FiscalLineBreakdown>,
    val exemptBaseUsd: BigDecimal,
    val exemptBaseVes: BigDecimal,
    val taxableBaseGeneralUsd: BigDecimal,
    val taxableBaseGeneralVes: BigDecimal,
    val taxableBaseReducedUsd: BigDecimal,
    val taxableBaseReducedVes: BigDecimal,
    val totalTaxIvaUsd: BigDecimal,
    val totalTaxIvaVes: BigDecimal,
    val totalBeforeIgtfUsd: BigDecimal,
    val totalBeforeIgtfVes: BigDecimal,
    val tenderedForeignUsd: BigDecimal,
    val appliedForeignBaseForIgtfUsd: BigDecimal,
    val appliedForeignBaseForIgtfVes: BigDecimal,
    val igtfRate: BigDecimal,
    val igtfAmountUsd: BigDecimal,
    val igtfAmountVes: BigDecimal,
    val grandTotalUsd: BigDecimal,
    val grandTotalVes: BigDecimal,
    val totalPaidUsd: BigDecimal,
    val totalPaidVes: BigDecimal,
    val changeDueUsd: BigDecimal,
    val changeDueVes: BigDecimal,
    val balanceDueUsd: BigDecimal,
    val balanceDueVes: BigDecimal
)

data class ExchangeDifferentialResult(
    val emissionRate: BigDecimal,
    val settlementRate: BigDecimal,
    val amountUsd: BigDecimal,
    val originalVes: BigDecimal,
    val settledVes: BigDecimal,
    val differentialVes: BigDecimal, // Positive = Ganancia en cambio, Negative = Pérdida en cambio
    val isGain: Boolean
)

data class WithholdingResult(
    val ivaTaxVes: BigDecimal,
    val ivaWithholdingPercent: BigDecimal,
    val ivaWithheldVes: BigDecimal,
    val taxableBaseVes: BigDecimal,
    val islrPercent: BigDecimal,
    val islrWithheldVes: BigDecimal,
    val netPayableVes: BigDecimal
)
