package com.example.domain.fiscal

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Contrato canónico equivalente a `POST /api/v1/fiscal/documents/emit`.
 */
data class FiscalEmitRequest(
    val idempotencyKey: String,
    val tenantRif: String,
    val tenantLegalName: String,
    val tenantAddress: String,
    val customerRif: String,
    val customerName: String,
    val documentType: FiscalDocumentType,
    val referenceControlNumber: String? = null,
    val calculation: FiscalCalculationResult,
    val sequenceNumber: Long,
    val contingencyReason: String? = null
)

data class FiscalEmitResponse(
    val idempotencyKey: String,
    val providerMode: FiscalProviderMode,
    val documentNumber: String,
    val controlNumber: String,
    val officialTimestampIso: String,
    val qrPayload: String,
    val pdfUrl: String,
    val xmlUrl: String,
    val status: FiscalDocumentStatus
)

/**
 * Puerto polimórfico de emisión fiscal (Imprenta Digital, Máquina Fiscal, Contingencia).
 */
interface FiscalProviderPort {
    val mode: FiscalProviderMode
    fun emit(request: FiscalEmitRequest): FiscalEmitResponse
}

class ImprentaDigitalAdapter : FiscalProviderPort {
    override val mode: FiscalProviderMode = FiscalProviderMode.IMPRENTA_DIGITAL

    override fun emit(request: FiscalEmitRequest): FiscalEmitResponse {
        val docNo = "${request.documentType.code}-${request.sequenceNumber.toString().padStart(8, '0')}"
        val controlNo = "00-${(20260000L + request.sequenceNumber).toString().padStart(8, '0')}"
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date())
        val qr = "SNAT2026|RIF:${request.tenantRif}|CTRL:$controlNo|DOC:$docNo|TOT:${request.calculation.grandTotalVes}VES|BCV:${request.calculation.bcvRate}|IDEM:${request.idempotencyKey}"
        return FiscalEmitResponse(
            idempotencyKey = request.idempotencyKey,
            providerMode = mode,
            documentNumber = docNo,
            controlNumber = controlNo,
            officialTimestampIso = iso,
            qrPayload = qr,
            pdfUrl = "https://imprenta.fernan2s.ve/docs/$controlNo.pdf",
            xmlUrl = "https://imprenta.fernan2s.ve/docs/$controlNo.xml",
            status = FiscalDocumentStatus.CERTIFIED
        )
    }
}

class MaquinaFiscalAdapter(private val serialNumber: String = "Z1F-FERN2026") : FiscalProviderPort {
    override val mode: FiscalProviderMode = FiscalProviderMode.MAQUINA_FISCAL

    override fun emit(request: FiscalEmitRequest): FiscalEmitResponse {
        val docNo = "MF-${request.sequenceNumber.toString().padStart(8, '0')}"
        val controlNo = "$serialNumber-${request.sequenceNumber.toString().padStart(6, '0')}"
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date())
        val qr = "MFISCAL|SER:$serialNumber|RIF:${request.tenantRif}|DOC:$docNo|TOT:${request.calculation.grandTotalVes}VES"
        return FiscalEmitResponse(
            idempotencyKey = request.idempotencyKey,
            providerMode = mode,
            documentNumber = docNo,
            controlNumber = controlNo,
            officialTimestampIso = iso,
            qrPayload = qr,
            pdfUrl = "local://fiscal-agent/tickets/$docNo.pdf",
            xmlUrl = "local://fiscal-agent/audit/$docNo.xml",
            status = FiscalDocumentStatus.CERTIFIED
        )
    }
}

class ContingenciaManualAdapter : FiscalProviderPort {
    override val mode: FiscalProviderMode = FiscalProviderMode.CONTINGENCIA

    override fun emit(request: FiscalEmitRequest): FiscalEmitResponse {
        val docNo = "CONT-${request.sequenceNumber.toString().padStart(6, '0')}"
        val controlNo = "TAL-${(900000L + request.sequenceNumber)}"
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date())
        val reason = request.contingencyReason?.takeIf { it.isNotBlank() } ?: "Falla eléctrica / enlace"
        val qr = "CONTINGENCIA|RIF:${request.tenantRif}|CTRL:$controlNo|MOTIVO:$reason"
        return FiscalEmitResponse(
            idempotencyKey = request.idempotencyKey,
            providerMode = mode,
            documentNumber = docNo,
            controlNumber = controlNo,
            officialTimestampIso = iso,
            qrPayload = qr,
            pdfUrl = "local://contingencia/$controlNo.pdf",
            xmlUrl = "local://contingencia/$controlNo.xml",
            status = FiscalDocumentStatus.CONTINGENCY_RECORDED
        )
    }
}

object FiscalProviderFactory {
    fun get(mode: FiscalProviderMode): FiscalProviderPort = when (mode) {
        FiscalProviderMode.IMPRENTA_DIGITAL -> ImprentaDigitalAdapter()
        FiscalProviderMode.MAQUINA_FISCAL -> MaquinaFiscalAdapter()
        FiscalProviderMode.CONTINGENCIA -> ContingenciaManualAdapter()
    }
}
