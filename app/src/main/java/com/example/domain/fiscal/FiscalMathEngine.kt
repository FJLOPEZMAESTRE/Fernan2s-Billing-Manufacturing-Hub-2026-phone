package com.example.domain.fiscal

import java.math.BigDecimal
import java.math.RoundingMode
import java.security.MessageDigest

/**
 * Motor matemático fiscal puro de alta precisión decimal (sin `Double` ni `Float`).
 * Reutilizable en POS Offline-First, Notas de Crédito, CxC, Retenciones y Contabilidad.
 */
object FiscalMathEngine {

    private const val INTERNAL_SCALE = 6
    private const val MONEY_SCALE = 2
    private val ROUNDING = RoundingMode.HALF_UP
    private val HUNDRED = BigDecimal("100")

    val IGTF_RATE: BigDecimal = BigDecimal("0.03")

    fun roundMoney(value: BigDecimal): BigDecimal = value.setScale(MONEY_SCALE, ROUNDING)

    fun usdToVes(usd: BigDecimal, bcvRate: BigDecimal): BigDecimal {
        require(bcvRate > BigDecimal.ZERO) { "La tasa BCV debe ser mayor a cero" }
        return roundMoney(usd.multiply(bcvRate))
    }

    fun vesToUsd(ves: BigDecimal, bcvRate: BigDecimal): BigDecimal {
        require(bcvRate > BigDecimal.ZERO) { "La tasa BCV debe ser mayor a cero" }
        return roundMoney(ves.divide(bcvRate, INTERNAL_SCALE, ROUNDING))
    }

    /**
     * Calcula bases imponibles, IVA multi-alícuota, porción exacta gravada con IGTF 3%
     * (con tope en el monto efectivamente aplicado de la factura descontando vueltos),
     * vuelto final y saldo pendiente por cobrar (CxC).
     */
    fun calculateDocument(
        items: List<FiscalLineInput>,
        payments: List<PaymentTenderInput>,
        bcvRate: BigDecimal,
        applyIgtf: Boolean = true
    ): FiscalCalculationResult {
        require(bcvRate > BigDecimal.ZERO) { "La tasa BCV debe ser positiva" }

        var exemptBaseUsd = BigDecimal.ZERO
        var taxableGeneralUsd = BigDecimal.ZERO
        var taxableReducedUsd = BigDecimal.ZERO
        var totalIvaUsd = BigDecimal.ZERO

        val breakdowns = items.map { item ->
            require(item.quantity >= BigDecimal.ZERO) { "Cantidad no puede ser negativa" }
            require(item.unitPriceUsd >= BigDecimal.ZERO) { "Precio unitario no puede ser negativo" }
            require(item.discountPercent in BigDecimal.ZERO..HUNDRED) { "Descuento fuera de rango [0..100]" }

            val grossUnitUsd = item.unitPriceUsd
                .add(item.sizeSurchargeUsd)
                .add(item.personalizationUsd)
            val discountFactor = BigDecimal.ONE.subtract(
                item.discountPercent.divide(HUNDRED, INTERNAL_SCALE, ROUNDING)
            )
            val effectiveUnitUsd = grossUnitUsd.multiply(discountFactor).setScale(4, ROUNDING)
            val netSubtotalUsd = roundMoney(effectiveUnitUsd.multiply(item.quantity))
            val netSubtotalVes = usdToVes(netSubtotalUsd, bcvRate)

            val taxUsd = roundMoney(netSubtotalUsd.multiply(item.taxType.rate))
            val taxVes = usdToVes(taxUsd, bcvRate)

            when (item.taxType) {
                TaxRateType.EXENTO -> exemptBaseUsd = exemptBaseUsd.add(netSubtotalUsd)
                TaxRateType.REDUCIDO -> taxableReducedUsd = taxableReducedUsd.add(netSubtotalUsd)
                TaxRateType.GENERAL, TaxRateType.LUJO -> taxableGeneralUsd = taxableGeneralUsd.add(netSubtotalUsd)
            }
            totalIvaUsd = totalIvaUsd.add(taxUsd)

            FiscalLineBreakdown(
                sku = item.sku,
                description = item.description,
                quantity = item.quantity,
                effectiveUnitPriceUsd = roundMoney(effectiveUnitUsd),
                netSubtotalUsd = netSubtotalUsd,
                netSubtotalVes = netSubtotalVes,
                taxType = item.taxType,
                taxAmountUsd = taxUsd,
                taxAmountVes = taxVes,
                totalLineUsd = roundMoney(netSubtotalUsd.add(taxUsd)),
                totalLineVes = roundMoney(netSubtotalVes.add(taxVes))
            )
        }

        val exemptVes = usdToVes(exemptBaseUsd, bcvRate)
        val taxableGeneralVes = usdToVes(taxableGeneralUsd, bcvRate)
        val taxableReducedVes = usdToVes(taxableReducedUsd, bcvRate)
        val totalIvaVes = usdToVes(totalIvaUsd, bcvRate)

        val totalBeforeIgtfUsd = roundMoney(
            exemptBaseUsd.add(taxableGeneralUsd).add(taxableReducedUsd).add(totalIvaUsd)
        )
        val totalBeforeIgtfVes = roundMoney(
            exemptVes.add(taxableGeneralVes).add(taxableReducedVes).add(totalIvaVes)
        )

        // Separar pagos en moneda nacional (no gravados IGTF) vs divisas (gravados IGTF 3%)
        var localPaidUsdEquiv = BigDecimal.ZERO
        var foreignTenderedUsd = BigDecimal.ZERO
        var foreignIgtfTenderedUsd = BigDecimal.ZERO

        payments.forEach { p ->
            require(p.amountInTenderCurrency >= BigDecimal.ZERO) { "Monto de pago no puede ser negativo" }
            if (p.method.isForeignCurrency) {
                val usdAmt = roundMoney(p.amountInTenderCurrency)
                foreignTenderedUsd = foreignTenderedUsd.add(usdAmt)
                if (p.method.subjectToIgtf) {
                    foreignIgtfTenderedUsd = foreignIgtfTenderedUsd.add(usdAmt)
                }
            } else {
                val usdEquiv = vesToUsd(p.amountInTenderCurrency, bcvRate)
                localPaidUsdEquiv = localPaidUsdEquiv.add(usdEquiv)
            }
        }

        // Regla fiscal venezolana IGTF 3% con pagos mixtos y vueltos:
        // 1. Primero se imputa el pago en moneda nacional/anticipos al total antes de IGTF.
        // 2. El remanente a cubrir con divisas tiene tope en `remainingAfterLocalUsd`.
        // 3. Si el cliente entrega divisas para cubrir base + su propio 3% de IGTF:
        //    - Si el pago en divisas excede el remanente * 1.03, la base IGTF es exactamente el remanente
        //      (el excedente es VUELTO y NO genera IGTF).
        //    - Si es un pago parcial en divisas sin exceder el remanente * 1.03, se extrae la base
        //      aplicada = min(remanente, divisaEntregada / 1.03) cuando cubre parcial o exacta,
        //      o directamente `min(remanente, foreignIgtfTenderedUsd)` si el IGTF se adiciona al total.
        //    En facturación POS venezolana estándar, el monto en divisas recibido que se aplica a la deuda
        //    hasta el tope del remanente genera 3% de IGTF adicional (o si el cliente paga exactamente
        //    el monto con IGTF incluido, el tope sigue siendo el remanente de la factura antes de IGTF).
        val remainingAfterLocalUsd = totalBeforeIgtfUsd.subtract(localPaidUsdEquiv).max(BigDecimal.ZERO)
        val appliedForeignBaseUsd = if (applyIgtf && foreignIgtfTenderedUsd > BigDecimal.ZERO) {
            roundMoney(foreignIgtfTenderedUsd.min(remainingAfterLocalUsd))
        } else {
            roundMoney(BigDecimal.ZERO)
        }
        val appliedForeignBaseVes = usdToVes(appliedForeignBaseUsd, bcvRate)

        val igtfUsd = if (applyIgtf) roundMoney(appliedForeignBaseUsd.multiply(IGTF_RATE)) else roundMoney(BigDecimal.ZERO)
        val igtfVes = usdToVes(igtfUsd, bcvRate)

        val grandTotalUsd = roundMoney(totalBeforeIgtfUsd.add(igtfUsd))
        val grandTotalVes = roundMoney(totalBeforeIgtfVes.add(igtfVes))

        val totalPaidUsd = roundMoney(localPaidUsdEquiv.add(foreignTenderedUsd))
        val totalPaidVes = usdToVes(totalPaidUsd, bcvRate)

        val diffUsd = totalPaidUsd.subtract(grandTotalUsd)
        val changeDueUsd = if (diffUsd > BigDecimal.ZERO) roundMoney(diffUsd) else roundMoney(BigDecimal.ZERO)
        val balanceDueUsd = if (diffUsd < BigDecimal.ZERO) roundMoney(diffUsd.abs()) else roundMoney(BigDecimal.ZERO)

        return FiscalCalculationResult(
            bcvRate = bcvRate,
            lines = breakdowns,
            exemptBaseUsd = roundMoney(exemptBaseUsd),
            exemptBaseVes = exemptVes,
            taxableBaseGeneralUsd = roundMoney(taxableGeneralUsd),
            taxableBaseGeneralVes = taxableGeneralVes,
            taxableBaseReducedUsd = roundMoney(taxableReducedUsd),
            taxableBaseReducedVes = taxableReducedVes,
            totalTaxIvaUsd = roundMoney(totalIvaUsd),
            totalTaxIvaVes = totalIvaVes,
            totalBeforeIgtfUsd = totalBeforeIgtfUsd,
            totalBeforeIgtfVes = totalBeforeIgtfVes,
            tenderedForeignUsd = roundMoney(foreignTenderedUsd),
            appliedForeignBaseForIgtfUsd = roundMoney(appliedForeignBaseUsd),
            appliedForeignBaseForIgtfVes = appliedForeignBaseVes,
            igtfRate = if (applyIgtf) IGTF_RATE else BigDecimal.ZERO,
            igtfAmountUsd = igtfUsd,
            igtfAmountVes = igtfVes,
            grandTotalUsd = grandTotalUsd,
            grandTotalVes = grandTotalVes,
            totalPaidUsd = totalPaidUsd,
            totalPaidVes = totalPaidVes,
            changeDueUsd = changeDueUsd,
            changeDueVes = usdToVes(changeDueUsd, bcvRate),
            balanceDueUsd = balanceDueUsd,
            balanceDueVes = usdToVes(balanceDueUsd, bcvRate)
        )
    }

    /**
     * Nota de Crédito Parcial vinculada a una factura certificada (prorratea IVA e IGTF proporcionalmente
     * usando estrictamente la tasa BCV histórica congelada de la factura original).
     */
    fun calculatePartialCreditNote(
        originalInvoice: FiscalCalculationResult,
        returnedItems: List<FiscalLineInput>,
        refundInForeignCurrency: Boolean
    ): FiscalCalculationResult {
        val baseReturnCalc = calculateDocument(
            items = returnedItems,
            payments = emptyList(),
            bcvRate = originalInvoice.bcvRate,
            applyIgtf = false
        )
        require(baseReturnCalc.totalBeforeIgtfUsd <= originalInvoice.totalBeforeIgtfUsd) {
            "La Nota de Crédito no puede exceder el monto original de la factura"
        }

        val proportionalIgtfUsd = if (
            refundInForeignCurrency &&
            originalInvoice.igtfAmountUsd > BigDecimal.ZERO &&
            originalInvoice.totalBeforeIgtfUsd > BigDecimal.ZERO
        ) {
            val ratio = baseReturnCalc.totalBeforeIgtfUsd.divide(
                originalInvoice.totalBeforeIgtfUsd,
                INTERNAL_SCALE,
                ROUNDING
            )
            roundMoney(originalInvoice.igtfAmountUsd.multiply(ratio))
        } else {
            BigDecimal.ZERO
        }

        val proportionalIgtfVes = usdToVes(proportionalIgtfUsd, originalInvoice.bcvRate)
        val appliedBaseForIgtfUsd = if (proportionalIgtfUsd > BigDecimal.ZERO) {
            roundMoney(proportionalIgtfUsd.divide(IGTF_RATE, INTERNAL_SCALE, ROUNDING))
        } else {
            BigDecimal.ZERO
        }

        val grandUsd = roundMoney(baseReturnCalc.totalBeforeIgtfUsd.add(proportionalIgtfUsd))
        val grandVes = roundMoney(baseReturnCalc.totalBeforeIgtfVes.add(proportionalIgtfVes))

        return baseReturnCalc.copy(
            appliedForeignBaseForIgtfUsd = appliedBaseForIgtfUsd,
            appliedForeignBaseForIgtfVes = usdToVes(appliedBaseForIgtfUsd, originalInvoice.bcvRate),
            igtfRate = if (proportionalIgtfUsd > BigDecimal.ZERO) IGTF_RATE else BigDecimal.ZERO,
            igtfAmountUsd = proportionalIgtfUsd,
            igtfAmountVes = proportionalIgtfVes,
            grandTotalUsd = grandUsd,
            grandTotalVes = grandVes,
            balanceDueUsd = BigDecimal.ZERO,
            balanceDueVes = BigDecimal.ZERO
        )
    }

    /**
     * Diferencial Cambiario entre tasa BCV de emisión y tasa BCV de cobro real.
     */
    fun calculateExchangeDifferential(
        amountUsd: BigDecimal,
        emissionBcvRate: BigDecimal,
        settlementBcvRate: BigDecimal
    ): ExchangeDifferentialResult {
        require(amountUsd >= BigDecimal.ZERO) { "Monto USD debe ser >= 0" }
        require(emissionBcvRate > BigDecimal.ZERO && settlementBcvRate > BigDecimal.ZERO) {
            "Las tasas BCV deben ser positivas"
        }
        val originalVes = usdToVes(amountUsd, emissionBcvRate)
        val settledVes = usdToVes(amountUsd, settlementBcvRate)
        val diffVes = roundMoney(settledVes.subtract(originalVes))
        return ExchangeDifferentialResult(
            emissionRate = emissionBcvRate,
            settlementRate = settlementBcvRate,
            amountUsd = roundMoney(amountUsd),
            originalVes = originalVes,
            settledVes = settledVes,
            differentialVes = diffVes,
            isGain = diffVes >= BigDecimal.ZERO
        )
    }

    /**
     * Retenciones de IVA (75% o 100% Contribuyentes Especiales) e ISLR.
     */
    fun calculateWithholdings(
        taxableBaseVes: BigDecimal,
        ivaTaxVes: BigDecimal,
        ivaWithholdingPercent: BigDecimal, // 75 or 100
        islrPercent: BigDecimal // e.g., 1, 2, 3, 5
    ): WithholdingResult {
        val ivaRet = roundMoney(ivaTaxVes.multiply(ivaWithholdingPercent).divide(HUNDRED, INTERNAL_SCALE, ROUNDING))
        val islrRet = roundMoney(taxableBaseVes.multiply(islrPercent).divide(HUNDRED, INTERNAL_SCALE, ROUNDING))
        val gross = taxableBaseVes.add(ivaTaxVes)
        val net = roundMoney(gross.subtract(ivaRet).subtract(islrRet).max(BigDecimal.ZERO))
        return WithholdingResult(
            ivaTaxVes = roundMoney(ivaTaxVes),
            ivaWithholdingPercent = ivaWithholdingPercent,
            ivaWithheldVes = ivaRet,
            taxableBaseVes = roundMoney(taxableBaseVes),
            islrPercent = islrPercent,
            islrWithheldVes = islrRet,
            netPayableVes = net
        )
    }

    /**
     * Genera línea TXT formato estándar de declaración de Retenciones IVA (separado por tabulación).
     */
    fun formatIvaWithholdingTxtLine(
        agentRif: String,
        periodYyyyMm: String,
        invoiceDateYyyyMmDd: String,
        subjectRif: String,
        documentNumber: String,
        controlNumber: String,
        totalWithIvaVes: BigDecimal,
        taxableBaseVes: BigDecimal,
        ivaWithheldVes: BigDecimal,
        voucherNumber: String,
        exemptVes: BigDecimal,
        ivaAliquotPercent: BigDecimal = BigDecimal("16.00")
    ): String {
        val cleanAgent = agentRif.replace("-", "").uppercase()
        val cleanSubject = subjectRif.replace("-", "").uppercase()
        return listOf(
            cleanAgent,
            periodYyyyMm,
            invoiceDateYyyyMmDd,
            "V",
            "01",
            cleanSubject,
            documentNumber,
            controlNumber,
            roundMoney(totalWithIvaVes).toPlainString(),
            roundMoney(taxableBaseVes).toPlainString(),
            roundMoney(ivaWithheldVes).toPlainString(),
            "0",
            voucherNumber,
            roundMoney(exemptVes).toPlainString(),
            roundMoney(ivaAliquotPercent).toPlainString(),
            "0"
        ).joinToString("\t")
    }

    /**
     * Clave de idempotencia determinista SHA-256 para evitar duplicación de emisión fiscal
     * en reintentos Offline-First o fallas eléctricas.
     */
    fun generateIdempotencyKey(
        tenantRif: String,
        documentType: FiscalDocumentType,
        localOrderId: String,
        totalVes: BigDecimal,
        bcvRate: BigDecimal
    ): String {
        val raw = "${tenantRif.uppercase()}|${documentType.code}|$localOrderId|${roundMoney(totalVes).toPlainString()}|${bcvRate.setScale(4, ROUNDING).toPlainString()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return "IDEM-" + digest.take(12).joinToString("") { "%02X".format(it) }
    }
}
