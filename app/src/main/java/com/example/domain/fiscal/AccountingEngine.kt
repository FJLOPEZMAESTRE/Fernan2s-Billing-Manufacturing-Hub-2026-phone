package com.example.domain.fiscal

import java.math.BigDecimal

enum class AccountingEventType(val label: String) {
    FACTURA_EMITIDA("FacturaEmitida"),
    NOTA_CREDITO_EMITIDA("NotaCreditoEmitida"),
    ANTICIPO_REGISTRADO("AnticipoRegistrado"),
    CONSUMO_TALLER_BOM("OrdenProduccionActualizada (BOM)"),
    PAGO_REGISTRADO("PagoRegistrado");

    companion object {
        fun fromRaw(raw: String): AccountingEventType =
            entries.firstOrNull { it.name == raw } ?: FACTURA_EMITIDA
    }
}

data class JournalLineDraft(
    val accountCode: String,
    val accountName: String,
    val debitVes: BigDecimal,
    val creditVes: BigDecimal
)

data class JournalEntryDraft(
    val eventType: AccountingEventType,
    val referenceNumber: String,
    val description: String,
    val lines: List<JournalLineDraft>
) {
    val totalDebitVes: BigDecimal
        get() = FiscalMathEngine.roundMoney(lines.fold(BigDecimal.ZERO) { acc, l -> acc.add(l.debitVes) })

    val totalCreditVes: BigDecimal
        get() = FiscalMathEngine.roundMoney(lines.fold(BigDecimal.ZERO) { acc, l -> acc.add(l.creditVes) })

    val isBalanced: Boolean
        get() = totalDebitVes.compareTo(totalCreditVes) == 0 && totalDebitVes > BigDecimal.ZERO
}

/**
 * Motor de Contabilidad Automatizada orientada a eventos.
 * Garantiza matemáticamente el principio de partida doble (`Debe == Haber`) en cada asiento.
 */
object AccountingEngine {

    fun buildInvoiceEntry(
        documentNumber: String,
        customerName: String,
        calc: FiscalCalculationResult
    ): JournalEntryDraft {
        val lines = mutableListOf<JournalLineDraft>()

        // Débito: Cobro inmediato (Caja/Banco) y/o Cuentas por Cobrar
        val collectedAppliedVes = FiscalMathEngine.roundMoney(
            calc.grandTotalVes.subtract(calc.balanceDueVes).max(BigDecimal.ZERO)
        )
        if (collectedAppliedVes > BigDecimal.ZERO) {
            lines.add(
                JournalLineDraft(
                    accountCode = "1.1.01.01",
                    accountName = "Caja / Bancos POS Multimoneda",
                    debitVes = collectedAppliedVes,
                    creditVes = BigDecimal.ZERO
                )
            )
        }
        if (calc.balanceDueVes > BigDecimal.ZERO) {
            lines.add(
                JournalLineDraft(
                    accountCode = "1.1.02.01",
                    accountName = "Cuentas por Cobrar Clientes ($customerName)",
                    debitVes = calc.balanceDueVes,
                    creditVes = BigDecimal.ZERO
                )
            )
        }

        // Crédito: Ingresos por Ventas de Uniformes (Base Exenta + Gravadas)
        val salesBaseVes = FiscalMathEngine.roundMoney(
            calc.exemptBaseVes.add(calc.taxableBaseGeneralVes).add(calc.taxableBaseReducedVes)
        )
        if (salesBaseVes > BigDecimal.ZERO) {
            lines.add(
                JournalLineDraft(
                    accountCode = "4.1.01.01",
                    accountName = "Ingresos por Confección de Uniformes",
                    debitVes = BigDecimal.ZERO,
                    creditVes = salesBaseVes
                )
            )
        }

        // Crédito: IVA Débito Fiscal
        if (calc.totalTaxIvaVes > BigDecimal.ZERO) {
            lines.add(
                JournalLineDraft(
                    accountCode = "2.1.03.01",
                    accountName = "IVA Débito Fiscal por Pagar",
                    debitVes = BigDecimal.ZERO,
                    creditVes = calc.totalTaxIvaVes
                )
            )
        }

        // Crédito: IGTF Percibido 3%
        if (calc.igtfAmountVes > BigDecimal.ZERO) {
            lines.add(
                JournalLineDraft(
                    accountCode = "2.1.03.05",
                    accountName = "IGTF Percibido 3% por Enterar",
                    debitVes = BigDecimal.ZERO,
                    creditVes = calc.igtfAmountVes
                )
            )
        }

        return JournalEntryDraft(
            eventType = AccountingEventType.FACTURA_EMITIDA,
            referenceNumber = documentNumber,
            description = "Emisión Factura Fiscal $documentNumber - $customerName",
            lines = lines
        ).also { require(it.isBalanced) { "Asiento de factura desbalanceado: Debe=${it.totalDebitVes} Haber=${it.totalCreditVes}" } }
    }

    fun buildCreditNoteEntry(
        creditNoteNumber: String,
        originalDocNumber: String,
        customerName: String,
        calc: FiscalCalculationResult
    ): JournalEntryDraft {
        val lines = mutableListOf<JournalLineDraft>()
        val salesBaseVes = FiscalMathEngine.roundMoney(
            calc.exemptBaseVes.add(calc.taxableBaseGeneralVes).add(calc.taxableBaseReducedVes)
        )
        if (salesBaseVes > BigDecimal.ZERO) {
            lines.add(
                JournalLineDraft(
                    accountCode = "4.1.02.01",
                    accountName = "Devoluciones y Rebajas en Ventas",
                    debitVes = salesBaseVes,
                    creditVes = BigDecimal.ZERO
                )
            )
        }
        if (calc.totalTaxIvaVes > BigDecimal.ZERO) {
            lines.add(
                JournalLineDraft(
                    accountCode = "2.1.03.01",
                    accountName = "IVA Débito Fiscal (Reverso NC)",
                    debitVes = calc.totalTaxIvaVes,
                    creditVes = BigDecimal.ZERO
                )
            )
        }
        if (calc.igtfAmountVes > BigDecimal.ZERO) {
            lines.add(
                JournalLineDraft(
                    accountCode = "2.1.03.05",
                    accountName = "IGTF Percibido 3% (Reverso NC)",
                    debitVes = calc.igtfAmountVes,
                    creditVes = BigDecimal.ZERO
                )
            )
        }
        lines.add(
            JournalLineDraft(
                accountCode = "1.1.02.01",
                accountName = "Cuentas por Cobrar / Saldo a Favor ($customerName)",
                debitVes = BigDecimal.ZERO,
                creditVes = calc.grandTotalVes
            )
        )

        return JournalEntryDraft(
            eventType = AccountingEventType.NOTA_CREDITO_EMITIDA,
            referenceNumber = creditNoteNumber,
            description = "Nota de Crédito $creditNoteNumber vinculada a $originalDocNumber",
            lines = lines
        ).also { require(it.isBalanced) { "Asiento NC desbalanceado" } }
    }

    fun buildAdvancePaymentEntry(
        orderCode: String,
        customerName: String,
        amountVes: BigDecimal
    ): JournalEntryDraft {
        val rounded = FiscalMathEngine.roundMoney(amountVes)
        return JournalEntryDraft(
            eventType = AccountingEventType.ANTICIPO_REGISTRADO,
            referenceNumber = orderCode,
            description = "Anticipo de confección $orderCode - $customerName",
            lines = listOf(
                JournalLineDraft("1.1.01.02", "Bancos / Caja Anticipos", rounded, BigDecimal.ZERO),
                JournalLineDraft("2.1.04.01", "Anticipos Recibidos de Clientes", BigDecimal.ZERO, rounded)
            )
        ).also { require(it.isBalanced) { "Asiento de anticipo desbalanceado" } }
    }

    fun buildWorkshopBomConsumptionEntry(
        orderCode: String,
        materialName: String,
        totalCostVes: BigDecimal
    ): JournalEntryDraft {
        val rounded = FiscalMathEngine.roundMoney(totalCostVes)
        return JournalEntryDraft(
            eventType = AccountingEventType.CONSUMO_TALLER_BOM,
            referenceNumber = orderCode,
            description = "Consumo BOM + merma de corte ($materialName) en $orderCode",
            lines = listOf(
                JournalLineDraft("1.1.04.02", "Inventario Producción en Proceso (Taller)", rounded, BigDecimal.ZERO),
                JournalLineDraft("1.1.04.01", "Inventario Materia Prima Textil", BigDecimal.ZERO, rounded)
            )
        ).also { require(it.isBalanced) { "Asiento BOM desbalanceado" } }
    }

    fun buildReceivableCollectionEntry(
        receiptRef: String,
        customerName: String,
        differential: ExchangeDifferentialResult,
        ivaWithheldVes: BigDecimal = BigDecimal.ZERO,
        islrWithheldVes: BigDecimal = BigDecimal.ZERO
    ): JournalEntryDraft {
        val lines = mutableListOf<JournalLineDraft>()
        val netCashInVes = FiscalMathEngine.roundMoney(
            differential.settledVes.subtract(ivaWithheldVes).subtract(islrWithheldVes).max(BigDecimal.ZERO)
        )

        if (netCashInVes > BigDecimal.ZERO) {
            lines.add(JournalLineDraft("1.1.01.01", "Caja / Bancos Cobranza", netCashInVes, BigDecimal.ZERO))
        }
        if (ivaWithheldVes > BigDecimal.ZERO) {
            lines.add(JournalLineDraft("1.1.05.01", "IVA Retenido por Clientes (Crédito)", FiscalMathEngine.roundMoney(ivaWithheldVes), BigDecimal.ZERO))
        }
        if (islrWithheldVes > BigDecimal.ZERO) {
            lines.add(JournalLineDraft("1.1.05.02", "ISLR Retenido por Clientes", FiscalMathEngine.roundMoney(islrWithheldVes), BigDecimal.ZERO))
        }

        // Baja de CxC al valor histórico en VES
        lines.add(JournalLineDraft("1.1.02.01", "Cuentas por Cobrar ($customerName)", BigDecimal.ZERO, differential.originalVes))

        // Diferencial cambiario (Ganancia = Crédito, Pérdida = Débito)
        val diffAbs = differential.differentialVes.abs()
        if (diffAbs > BigDecimal.ZERO) {
            if (differential.isGain) {
                lines.add(JournalLineDraft("4.2.01.01", "Ganancia en Diferencial Cambiario", BigDecimal.ZERO, diffAbs))
            } else {
                lines.add(JournalLineDraft("5.2.01.01", "Pérdida en Diferencial Cambiario", diffAbs, BigDecimal.ZERO))
            }
        }

        return JournalEntryDraft(
            eventType = AccountingEventType.PAGO_REGISTRADO,
            referenceNumber = receiptRef,
            description = "Cobro CxC $receiptRef ($customerName) BCV ${differential.emissionRate}→${differential.settlementRate}",
            lines = lines
        ).also { require(it.isBalanced) { "Asiento de cobro desbalanceado: Debe=${it.totalDebitVes} Haber=${it.totalCreditVes}" } }
    }
}
