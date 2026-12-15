package com.example

import com.example.domain.fiscal.AccountingEngine
import com.example.domain.fiscal.FiscalDocumentStatus
import com.example.domain.fiscal.FiscalDocumentType
import com.example.domain.fiscal.FiscalEmitRequest
import com.example.domain.fiscal.FiscalLineInput
import com.example.domain.fiscal.FiscalMathEngine
import com.example.domain.fiscal.FiscalProviderFactory
import com.example.domain.fiscal.FiscalProviderMode
import com.example.domain.fiscal.PaymentMethodType
import com.example.domain.fiscal.PaymentTenderInput
import com.example.domain.fiscal.TaxRateType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class FiscalMathEngineTest {

    private val bcvRate = BigDecimal("54.5000")

    @Test
    fun `mixed payment applies 3 percent IGTF strictly to applied foreign currency portion`() {
        // 10 Camisas Corporativas @ $20.00 + $2.00 bordado = $220.00 base + 16% IVA ($35.20) = $255.20 total before IGTF
        val items = listOf(
            FiscalLineInput(
                sku = "UNI-CAM-01",
                description = "Camisa Oxford Corporativa Bordada",
                quantity = BigDecimal("10"),
                unitPriceUsd = BigDecimal("20.00"),
                personalizationUsd = BigDecimal("2.00"),
                taxType = TaxRateType.GENERAL
            )
        )
        // Pago mixto: Pago Móvil VES por equivalente de $155.20 (8458.40 VES) + $100.00 USD efectivo + $3.00 USD IGTF
        val payments = listOf(
            PaymentTenderInput(PaymentMethodType.PAGO_MOVIL_VES, BigDecimal("8458.40")),
            PaymentTenderInput(PaymentMethodType.USD_CASH, BigDecimal("103.00"))
        )

        val result = FiscalMathEngine.calculateDocument(items, payments, bcvRate)

        assertEquals(BigDecimal("220.00"), result.taxableBaseGeneralUsd)
        assertEquals(BigDecimal("35.20"), result.totalTaxIvaUsd)
        assertEquals(BigDecimal("255.20"), result.totalBeforeIgtfUsd)
        // Solo $100.00 del saldo remanente tras Pago Móvil causan IGTF 3% = $3.00 (no $103.00!)
        assertEquals(BigDecimal("100.00"), result.appliedForeignBaseForIgtfUsd)
        assertEquals(BigDecimal("3.00"), result.igtfAmountUsd)
        assertEquals(BigDecimal("258.20"), result.grandTotalUsd)
        assertEquals(BigDecimal("0.00"), result.changeDueUsd)
        assertEquals(BigDecimal("0.00"), result.balanceDueUsd)
    }

    @Test
    fun `foreign currency overpayment caps IGTF base at invoice total and computes exact change`() {
        // Factura exenta escolar $80.00; cliente entrega billete de $100.00 USD
        val items = listOf(
            FiscalLineInput(
                sku = "ESC-CHEM-M",
                description = "Chemise Escolar Algodón",
                quantity = BigDecimal("8"),
                unitPriceUsd = BigDecimal("10.00"),
                taxType = TaxRateType.EXENTO
            )
        )
        val payments = listOf(
            PaymentTenderInput(PaymentMethodType.USD_CASH, BigDecimal("100.00"))
        )

        val result = FiscalMathEngine.calculateDocument(items, payments, bcvRate)

        assertEquals(BigDecimal("80.00"), result.exemptBaseUsd)
        assertEquals(BigDecimal("0.00"), result.totalTaxIvaUsd)
        // IGTF 3% sobre $80.00 aplicados = $2.40 (NO sobre $100.00 entregados!)
        assertEquals(BigDecimal("80.00"), result.appliedForeignBaseForIgtfUsd)
        assertEquals(BigDecimal("2.40"), result.igtfAmountUsd)
        assertEquals(BigDecimal("82.40"), result.grandTotalUsd)
        // Vuelto exacto: $100.00 - $82.40 = $17.60
        assertEquals(BigDecimal("17.60"), result.changeDueUsd)
        assertEquals(BigDecimal("0.00"), result.balanceDueUsd)
    }

    @Test
    fun `partial credit note prorates IVA and IGTF using frozen historical BCV rate`() {
        val originalItems = listOf(
            FiscalLineInput("IND-BRAGA-L", "Braga Industrial Drill", BigDecimal("4"), BigDecimal("25.00"), taxType = TaxRateType.GENERAL)
        )
        // Original: $100 base + $16 IVA = $116 -> Pagado 100% USD -> IGTF 3% = $3.48 -> Grand $119.48
        val originalInvoice = FiscalMathEngine.calculateDocument(
            items = originalItems,
            payments = listOf(PaymentTenderInput(PaymentMethodType.ZELLE, BigDecimal("119.48"))),
            bcvRate = bcvRate
        )
        assertEquals(BigDecimal("3.48"), originalInvoice.igtfAmountUsd)

        // Devolución parcial de 1 braga (25% de la factura)
        val returned = listOf(
            FiscalLineInput("IND-BRAGA-L", "Braga Industrial Drill", BigDecimal("1"), BigDecimal("25.00"), taxType = TaxRateType.GENERAL)
        )
        val creditNote = FiscalMathEngine.calculatePartialCreditNote(
            originalInvoice = originalInvoice,
            returnedItems = returned,
            refundInForeignCurrency = true
        )

        assertEquals(bcvRate, creditNote.bcvRate)
        assertEquals(BigDecimal("25.00"), creditNote.taxableBaseGeneralUsd)
        assertEquals(BigDecimal("4.00"), creditNote.totalTaxIvaUsd)
        // 25% del IGTF original ($3.48 * 0.25 = $0.87)
        assertEquals(BigDecimal("0.87"), creditNote.igtfAmountUsd)
        assertEquals(BigDecimal("29.87"), creditNote.grandTotalUsd)
    }

    @Test
    fun `exchange differential computes gain when BCV rate rises and loss when rate drops`() {
        val gain = FiscalMathEngine.calculateExchangeDifferential(
            amountUsd = BigDecimal("500.00"),
            emissionBcvRate = BigDecimal("54.0000"),
            settlementBcvRate = BigDecimal("56.5000")
        )
        assertTrue(gain.isGain)
        assertEquals(BigDecimal("27000.00"), gain.originalVes)
        assertEquals(BigDecimal("28250.00"), gain.settledVes)
        assertEquals(BigDecimal("1250.00"), gain.differentialVes)

        val loss = FiscalMathEngine.calculateExchangeDifferential(
            amountUsd = BigDecimal("200.00"),
            emissionBcvRate = BigDecimal("55.0000"),
            settlementBcvRate = BigDecimal("54.0000")
        )
        assertFalse(loss.isGain)
        assertEquals(BigDecimal("-200.00"), loss.differentialVes)
    }

    @Test
    fun `withholdings and TXT formatting compute 75 percent IVA and ISLR cleanly`() {
        val wh = FiscalMathEngine.calculateWithholdings(
            taxableBaseVes = BigDecimal("10000.00"),
            ivaTaxVes = BigDecimal("1600.00"),
            ivaWithholdingPercent = BigDecimal("75"),
            islrPercent = BigDecimal("2")
        )
        assertEquals(BigDecimal("1200.00"), wh.ivaWithheldVes)
        assertEquals(BigDecimal("200.00"), wh.islrWithheldVes)
        assertEquals(BigDecimal("10200.00"), wh.netPayableVes)

        val txtLine = FiscalMathEngine.formatIvaWithholdingTxtLine(
            agentRif = "J-30112233-4",
            periodYyyyMm = "202612",
            invoiceDateYyyyMmDd = "2026-12-15",
            subjectRif = "J-50284910-4",
            documentNumber = "FAC-00000042",
            controlNumber = "00-20260042",
            totalWithIvaVes = BigDecimal("11600.00"),
            taxableBaseVes = BigDecimal("10000.00"),
            ivaWithheldVes = wh.ivaWithheldVes,
            voucherNumber = "20261200000001",
            exemptVes = BigDecimal.ZERO
        )
        assertTrue(txtLine.startsWith("J301122334\t202612\t2026-12-15\tV\t01\tJ502849104"))
        assertTrue(txtLine.contains("1200.00"))
    }

    @Test
    fun `idempotency key is deterministic and polymorphic fiscal providers emit valid control numbers`() {
        val key1 = FiscalMathEngine.generateIdempotencyKey("J-50284910-4", FiscalDocumentType.FACTURA, "ORD-01", BigDecimal("5450.00"), bcvRate)
        val key2 = FiscalMathEngine.generateIdempotencyKey("j-50284910-4", FiscalDocumentType.FACTURA, "ORD-01", BigDecimal("5450.00"), bcvRate)
        val key3 = FiscalMathEngine.generateIdempotencyKey("J-50284910-4", FiscalDocumentType.FACTURA, "ORD-02", BigDecimal("5450.00"), bcvRate)
        assertEquals(key1, key2)
        assertNotEquals(key1, key3)

        val calc = FiscalMathEngine.calculateDocument(
            items = listOf(FiscalLineInput("MED-SCRUB", "Uniforme Médico Antifluido", BigDecimal("2"), BigDecimal("30.00"))),
            payments = listOf(PaymentTenderInput(PaymentMethodType.PAGO_MOVIL_VES, BigDecimal("3793.20"))),
            bcvRate = bcvRate
        )
        val req = FiscalEmitRequest(
            idempotencyKey = key1,
            tenantRif = "J-50284910-4",
            tenantLegalName = "Confecciones Fernan2s C.A.",
            tenantAddress = "Maturín, Edo. Monagas",
            customerRif = "J-40123456-7",
            customerName = "Clínica Oriente C.A.",
            documentType = FiscalDocumentType.FACTURA,
            calculation = calc,
            sequenceNumber = 42L
        )
        val digital = FiscalProviderFactory.get(FiscalProviderMode.IMPRENTA_DIGITAL).emit(req)
        assertEquals(FiscalDocumentStatus.CERTIFIED, digital.status)
        assertTrue(digital.controlNumber.startsWith("00-"))

        val contingency = FiscalProviderFactory.get(FiscalProviderMode.CONTINGENCIA).emit(req)
        assertEquals(FiscalDocumentStatus.CONTINGENCY_RECORDED, contingency.status)
        assertTrue(contingency.controlNumber.startsWith("TAL-"))
    }

    @Test
    fun `automated accounting entries always satisfy double entry balance Debe equals Haber`() {
        val calc = FiscalMathEngine.calculateDocument(
            items = listOf(FiscalLineInput("DEP-KIT", "Uniforme Deportivo Sublimado", BigDecimal("5"), BigDecimal("18.00"))),
            payments = listOf(PaymentTenderInput(PaymentMethodType.USD_CASH, BigDecimal("50.00"))),
            bcvRate = bcvRate
        )
        val invoiceEntry = AccountingEngine.buildInvoiceEntry("FAC-00000101", "Club Monagas FC", calc)
        assertTrue(invoiceEntry.isBalanced)
        assertEquals(invoiceEntry.totalDebitVes, invoiceEntry.totalCreditVes)

        val advanceEntry = AccountingEngine.buildAdvancePaymentEntry("OP-2026-09", "Colegio Bolívar", BigDecimal("12500.00"))
        assertTrue(advanceEntry.isBalanced)

        val bomEntry = AccountingEngine.buildWorkshopBomConsumptionEntry("OP-2026-09", "Gabardina Azul Marino", BigDecimal("6840.50"))
        assertTrue(bomEntry.isBalanced)

        val diff = FiscalMathEngine.calculateExchangeDifferential(BigDecimal("55.90"), BigDecimal("54.5000"), BigDecimal("56.2000"))
        val paymentEntry = AccountingEngine.buildReceivableCollectionEntry("REC-99", "Club Monagas FC", diff, ivaWithheldVes = BigDecimal("400.00"))
        assertTrue(paymentEntry.isBalanced)
    }
}
