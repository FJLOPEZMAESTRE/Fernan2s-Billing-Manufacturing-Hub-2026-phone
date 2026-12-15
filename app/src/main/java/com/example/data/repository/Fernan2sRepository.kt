package com.example.data.repository

import com.example.data.local.OfflineFiscalDao
import com.example.data.local.OfflineFiscalEntity
import com.example.data.model.FiscalDocumentDoc
import com.example.data.model.InventoryItemDoc
import com.example.data.model.JournalEntryDoc
import com.example.data.model.PaymentRecordDoc
import com.example.data.model.ProductionOrderDoc
import com.example.data.model.ProductionStage
import com.example.data.model.TenantSettingsDoc
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.domain.fiscal.AccountingEngine
import com.example.domain.fiscal.FiscalCalculationResult
import com.example.domain.fiscal.FiscalDocumentStatus
import com.example.domain.fiscal.FiscalDocumentType
import com.example.domain.fiscal.FiscalEmitRequest
import com.example.domain.fiscal.FiscalMathEngine
import com.example.domain.fiscal.FiscalProviderFactory
import com.example.domain.fiscal.FiscalProviderMode
import com.example.domain.fiscal.JournalEntryDraft
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.math.BigDecimal
import java.util.UUID

/**
 * Repositorio unificado Offline-First (Room SQLite ACID) + Cloud Sync (Firebase Firestore Enterprise).
 * Todas las colecciones viven estrictamente bajo /users/{uid}/... para aislamiento multi-tenant.
 */
class Fernan2sRepository(
    private val db: FirebaseFirestore,
    private val offlineDao: OfflineFiscalDao,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("El operador debe iniciar sesión con Google antes de acceder a Firestore.")
    }

    private fun userRoot(uid: String) = db.collection("users").document(uid)

    // --- Observadores Realtime con ServerTimestampBehavior.ESTIMATE ---

    fun observeTenantSettings(userId: String): Flow<TenantSettingsDoc?> = flow {
        val path = "users/$userId/tenant_settings/default"
        emitAll(
            userRoot(userId).collection("tenant_settings").document("default")
                .snapshots()
                .map { snap ->
                    if (snap.exists()) snap.toObject(TenantSettingsDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    else null
                }
                .catch { error -> logFlowError(error, OperationType.GET, path, userId); throw error }
        )
    }

    fun observeFiscalDocuments(userId: String): Flow<List<FiscalDocumentDoc>> = flow {
        val path = "users/$userId/fiscal_documents"
        emitAll(
            userRoot(userId).collection("fiscal_documents")
                .snapshots()
                .map { snap ->
                    snap.toObjects(FiscalDocumentDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, userId); throw error }
        )
    }

    fun observeProductionOrders(userId: String): Flow<List<ProductionOrderDoc>> = flow {
        val path = "users/$userId/production_orders"
        emitAll(
            userRoot(userId).collection("production_orders")
                .snapshots()
                .map { snap ->
                    snap.toObjects(ProductionOrderDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, userId); throw error }
        )
    }

    fun observeInventoryItems(userId: String): Flow<List<InventoryItemDoc>> = flow {
        val path = "users/$userId/inventory_items"
        emitAll(
            userRoot(userId).collection("inventory_items")
                .snapshots()
                .map { snap ->
                    snap.toObjects(InventoryItemDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.sku }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, userId); throw error }
        )
    }

    fun observePayments(userId: String): Flow<List<PaymentRecordDoc>> = flow {
        val path = "users/$userId/payments"
        emitAll(
            userRoot(userId).collection("payments")
                .snapshots()
                .map { snap ->
                    snap.toObjects(PaymentRecordDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, userId); throw error }
        )
    }

    fun observeJournalEntries(userId: String): Flow<List<JournalEntryDoc>> = flow {
        val path = "users/$userId/journal_entries"
        emitAll(
            userRoot(userId).collection("journal_entries")
                .snapshots()
                .map { snap ->
                    snap.toObjects(JournalEntryDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error -> logFlowError(error, OperationType.LIST, path, userId); throw error }
        )
    }

    fun observeOfflineFiscalQueue(userId: String): Flow<List<OfflineFiscalEntity>> =
        offlineDao.observeAllForUser(userId)

    private fun logFlowError(error: Throwable, op: OperationType, path: String, uid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val ex = firestoreError ?: (error as? Exception)
        if (ex != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(ex, op, path)
        }
    }

    // --- Inicialización de Empresa Fernan2s (Idempotente) ---

    suspend fun ensureTenantInitialized(userId: String): Result<Unit> {
        val path = "users/$userId/tenant_settings/default"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Sesión de usuario inconsistente" }
            val ref = userRoot(uid).collection("tenant_settings").document("default")
            val snap = ref.get().await()
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "companyName" to "Confecciones Fernan2s C.A.",
                    "rif" to "J-50284910-4",
                    "city" to "Maturín",
                    "state" to "Monagas",
                    "bcvRate" to 54.50,
                    "fiscalMode" to FiscalProviderMode.IMPRENTA_DIGITAL.name,
                    "nextSequence" to 1L,
                    "periodClosed" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateTenantConfig(
        userId: String,
        bcvRate: Double,
        fiscalMode: FiscalProviderMode,
        periodClosed: Boolean
    ): Result<Unit> {
        val path = "users/$userId/tenant_settings/default"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            require(bcvRate > 0.0 && bcvRate <= 10_000_000.0) { "Tasa BCV inválida" }
            userRoot(uid).collection("tenant_settings").document("default")
                .update(
                    mapOf(
                        "bcvRate" to bcvRate,
                        "fiscalMode" to fiscalMode.name,
                        "periodClosed" to periodClosed,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Emisión Fiscal (Online Cloud Sync + Offline-First Room ACID Queue) ---

    suspend fun emitFiscalDocument(
        userId: String,
        tenant: TenantSettingsDoc,
        docType: FiscalDocumentType,
        providerMode: FiscalProviderMode,
        customerRif: String,
        customerName: String,
        itemsSummary: String,
        paymentSummary: String,
        calc: FiscalCalculationResult,
        linkedControlNumber: String? = null,
        contingencyReason: String? = null,
        forceOfflineMode: Boolean = false
    ): Result<FiscalDocumentDoc> {
        val path = "users/$userId/fiscal_documents"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            require(customerRif.trim().length in 5..24) { "RIF del cliente debe tener entre 5 y 24 caracteres" }
            require(customerName.trim().length in 2..160) { "Razón social del cliente inválida" }

            val seq = tenant.nextSequence.coerceAtLeast(1L)
            val localOrderId = "POS-${seq}-${UUID.randomUUID().toString().take(6).uppercase()}"
            val idempotencyKey = FiscalMathEngine.generateIdempotencyKey(
                tenantRif = tenant.rif,
                documentType = docType,
                localOrderId = localOrderId,
                totalVes = calc.grandTotalVes,
                bcvRate = calc.bcvRate
            )

            val request = FiscalEmitRequest(
                idempotencyKey = idempotencyKey,
                tenantRif = tenant.rif,
                tenantLegalName = tenant.companyName,
                tenantAddress = "${tenant.city}, ${tenant.state}",
                customerRif = customerRif.trim().uppercase(),
                customerName = customerName.trim(),
                documentType = docType,
                referenceControlNumber = linkedControlNumber,
                calculation = calc,
                sequenceNumber = seq,
                contingencyReason = contingencyReason
            )

            val adapter = FiscalProviderFactory.get(providerMode)
            val response = adapter.emit(request)
            val finalStatus = if (forceOfflineMode) FiscalDocumentStatus.PENDING_OFFLINE else response.status

            // 1. Persistencia ACID local inmediata en Room SQLite (protegida por triggers de inmutabilidad)
            val offlineEntity = OfflineFiscalEntity(
                idempotencyKey = response.idempotencyKey,
                userId = uid,
                docType = docType.name,
                status = finalStatus.name,
                providerMode = providerMode.name,
                documentNumber = response.documentNumber,
                controlNumber = response.controlNumber,
                customerRif = customerRif.trim().uppercase(),
                customerName = customerName.trim(),
                itemsSummary = itemsSummary.take(1500),
                paymentSummary = paymentSummary.take(500),
                frozenBcvRate = calc.bcvRate.toDouble(),
                exemptBaseVes = calc.exemptBaseVes.toDouble(),
                taxableBaseVes = calc.taxableBaseGeneralVes.add(calc.taxableBaseReducedVes).toDouble(),
                ivaVes = calc.totalTaxIvaVes.toDouble(),
                igtfBaseVes = calc.appliedForeignBaseForIgtfVes.toDouble(),
                igtfVes = calc.igtfAmountVes.toDouble(),
                grandTotalVes = calc.grandTotalVes.toDouble(),
                grandTotalUsd = calc.grandTotalUsd.toDouble(),
                balanceDueUsd = calc.balanceDueUsd.toDouble(),
                changeDueUsd = calc.changeDueUsd.toDouble(),
                qrPayload = response.qrPayload.take(600),
                officialTimestampIso = response.officialTimestampIso,
                syncedToCloud = !forceOfflineMode
            )
            offlineDao.insertImmutable(offlineEntity)

            if (!forceOfflineMode) {
                // 2. Sincronizar a Firestore con ID basado en idempotencyKey (evita duplicados)
                val docId = idempotencyKey.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                val docMap = buildFiscalPayloadMap(uid, offlineEntity, linkedControlNumber)
                userRoot(uid).collection("fiscal_documents").document(docId).set(docMap).await()

                // 3. Incrementar correlativo fiscal
                userRoot(uid).collection("tenant_settings").document("default")
                    .update(
                        mapOf(
                            "nextSequence" to (seq + 1L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()

                // 4. Evento Contable Automático Balanceado (Debe == Haber)
                val entryDraft = if (docType == FiscalDocumentType.NOTA_CREDITO) {
                    AccountingEngine.buildCreditNoteEntry(
                        creditNoteNumber = response.documentNumber,
                        originalDocNumber = linkedControlNumber ?: "N/A",
                        customerName = customerName.trim(),
                        calc = calc
                    )
                } else {
                    AccountingEngine.buildInvoiceEntry(
                        documentNumber = response.documentNumber,
                        customerName = customerName.trim(),
                        calc = calc
                    )
                }
                postJournalEntry(uid, entryDraft)
            }

            val resultDoc = FiscalDocumentDoc(
                id = idempotencyKey,
                userId = uid,
                idempotencyKey = idempotencyKey,
                docType = docType.name,
                status = finalStatus.name,
                providerMode = providerMode.name,
                documentNumber = response.documentNumber,
                controlNumber = response.controlNumber,
                linkedControlNumber = linkedControlNumber,
                customerRif = customerRif.trim().uppercase(),
                customerName = customerName.trim(),
                itemsSummary = itemsSummary,
                paymentSummary = paymentSummary,
                frozenBcvRate = calc.bcvRate.toDouble(),
                exemptBaseVes = calc.exemptBaseVes.toDouble(),
                taxableBaseVes = calc.taxableBaseGeneralVes.add(calc.taxableBaseReducedVes).toDouble(),
                ivaVes = calc.totalTaxIvaVes.toDouble(),
                igtfBaseVes = calc.appliedForeignBaseForIgtfVes.toDouble(),
                igtfVes = calc.igtfAmountVes.toDouble(),
                grandTotalVes = calc.grandTotalVes.toDouble(),
                grandTotalUsd = calc.grandTotalUsd.toDouble(),
                balanceDueUsd = calc.balanceDueUsd.toDouble(),
                changeDueUsd = calc.changeDueUsd.toDouble(),
                qrPayload = response.qrPayload,
                officialTimestampIso = response.officialTimestampIso
            )
            Result.success(resultDoc)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun syncPendingOfflineDocuments(userId: String): Result<Int> {
        val path = "users/$userId/fiscal_documents"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val pending = offlineDao.getPendingSync(uid)
            var count = 0
            for (item in pending) {
                val docId = item.idempotencyKey.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                val certifiedCopy = item.copy(status = FiscalDocumentStatus.CERTIFIED.name)
                val map = buildFiscalPayloadMap(uid, certifiedCopy, null)
                userRoot(uid).collection("fiscal_documents").document(docId).set(map).await()
                offlineDao.markSynced(item.idempotencyKey)
                count++
            }
            Result.success(count)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private fun buildFiscalPayloadMap(
        uid: String,
        entity: OfflineFiscalEntity,
        linkedControlNumber: String?
    ): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "userId" to uid,
            "idempotencyKey" to entity.idempotencyKey,
            "docType" to entity.docType,
            "status" to entity.status,
            "providerMode" to entity.providerMode,
            "documentNumber" to entity.documentNumber,
            "controlNumber" to entity.controlNumber,
            "linkedControlNumber" to linkedControlNumber?.takeIf { it.isNotBlank() },
            "customerRif" to entity.customerRif,
            "customerName" to entity.customerName,
            "itemsSummary" to entity.itemsSummary,
            "paymentSummary" to entity.paymentSummary,
            "frozenBcvRate" to entity.frozenBcvRate,
            "exemptBaseVes" to entity.exemptBaseVes,
            "taxableBaseVes" to entity.taxableBaseVes,
            "ivaVes" to entity.ivaVes,
            "igtfBaseVes" to entity.igtfBaseVes,
            "igtfVes" to entity.igtfVes,
            "grandTotalVes" to entity.grandTotalVes,
            "grandTotalUsd" to entity.grandTotalUsd,
            "balanceDueUsd" to entity.balanceDueUsd,
            "changeDueUsd" to entity.changeDueUsd,
            "qrPayload" to entity.qrPayload,
            "officialTimestampIso" to entity.officialTimestampIso,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }

    // --- Taller de Confección Make-to-Order ---

    suspend fun createProductionOrder(
        userId: String,
        customerRif: String,
        customerName: String,
        garmentLine: String,
        sizeMatrixSummary: String,
        customizationNotes: String,
        totalUnits: Long,
        estimatedTotalUsd: Double,
        advancePaidUsd: Double,
        bcvRate: Double
    ): Result<Unit> {
        val path = "users/$userId/production_orders"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val orderCode = "OP-2026-${(100..999).random()}"
            val docId = "op_${System.currentTimeMillis()}"
            val initialStage = if (advancePaidUsd > 0.0) ProductionStage.PEDIDO_ANTICIPO else ProductionStage.COTIZACION
            val payload = mapOf(
                "userId" to uid,
                "orderCode" to orderCode,
                "customerRif" to customerRif.trim().uppercase(),
                "customerName" to customerName.trim(),
                "garmentLine" to garmentLine.trim(),
                "sizeMatrixSummary" to sizeMatrixSummary.trim(),
                "customizationNotes" to customizationNotes.trim(),
                "stage" to initialStage.name,
                "totalUnits" to totalUnits.coerceAtLeast(1L),
                "deliveredUnits" to 0L,
                "estimatedTotalUsd" to estimatedTotalUsd.coerceAtLeast(0.0),
                "advancePaidUsd" to advancePaidUsd.coerceAtLeast(0.0),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            userRoot(uid).collection("production_orders").document(docId).set(payload).await()

            // Si hubo anticipo inicial, registrar cobro + asiento contable automático
            if (advancePaidUsd > 0.0) {
                val amountVes = FiscalMathEngine.usdToVes(BigDecimal.valueOf(advancePaidUsd), BigDecimal.valueOf(bcvRate))
                val payId = "pay_${System.currentTimeMillis()}"
                val payPayload = mapOf(
                    "userId" to uid,
                    "receiptCode" to "ANT-${(1000..9999).random()}",
                    "paymentKind" to "ANTICIPO",
                    "referenceDocNumber" to orderCode,
                    "customerRif" to customerRif.trim().uppercase(),
                    "customerName" to customerName.trim(),
                    "method" to "ANTICIPO_CONFECCION",
                    "amountUsd" to advancePaidUsd,
                    "emissionBcvRate" to bcvRate,
                    "settlementBcvRate" to bcvRate,
                    "differentialVes" to 0.0,
                    "ivaWithheldVes" to 0.0,
                    "islrWithheldVes" to 0.0,
                    "voucherNumber" to orderCode,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                userRoot(uid).collection("payments").document(payId).set(payPayload).await()
                postJournalEntry(uid, AccountingEngine.buildAdvancePaymentEntry(orderCode, customerName.trim(), amountVes))
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun advanceProductionOrder(
        userId: String,
        order: ProductionOrderDoc,
        newStage: ProductionStage,
        additionalDeliveredUnits: Long = 0L,
        additionalAdvanceUsd: Double = 0.0,
        bcvRate: Double = 54.50
    ): Result<Unit> {
        val path = "users/$userId/production_orders/${order.id}"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            require(order.id.isNotBlank())
            require(order.stage != ProductionStage.FACTURADO.name) { "Orden ya facturada (estado terminal)" }
            val updatedDelivered = (order.deliveredUnits + additionalDeliveredUnits).coerceIn(0L, order.totalUnits)
            val updatedAdvance = (order.advancePaidUsd + additionalAdvanceUsd).coerceAtLeast(0.0)
            userRoot(uid).collection("production_orders").document(order.id)
                .update(
                    mapOf(
                        "stage" to newStage.name,
                        "deliveredUnits" to updatedDelivered,
                        "advancePaidUsd" to updatedAdvance,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

            if (additionalAdvanceUsd > 0.0) {
                val amountVes = FiscalMathEngine.usdToVes(BigDecimal.valueOf(additionalAdvanceUsd), BigDecimal.valueOf(bcvRate))
                postJournalEntry(uid, AccountingEngine.buildAdvancePaymentEntry(order.orderCode, order.customerName, amountVes))
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Inventario Perpetuo & BOM con Merma de Corte ---

    suspend fun addInventoryItem(
        userId: String,
        sku: String,
        name: String,
        itemKind: String,
        unitMeasure: String,
        lotTone: String,
        stockQty: Double,
        minStockQty: Double,
        weightedAvgCostUsd: Double,
        bomMetersPerUnit: Double,
        bomWastePercent: Double
    ): Result<Unit> {
        val path = "users/$userId/inventory_items"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val docId = "inv_${System.currentTimeMillis()}"
            val payload = mapOf(
                "userId" to uid,
                "sku" to sku.trim().uppercase(),
                "name" to name.trim(),
                "itemKind" to itemKind,
                "unitMeasure" to unitMeasure.trim(),
                "lotTone" to lotTone.trim(),
                "stockQty" to stockQty.coerceAtLeast(0.0),
                "minStockQty" to minStockQty.coerceAtLeast(0.0),
                "weightedAvgCostUsd" to weightedAvgCostUsd.coerceAtLeast(0.0),
                "bomMetersPerUnit" to bomMetersPerUnit.coerceAtLeast(0.0),
                "bomWastePercent" to bomWastePercent.coerceIn(0.0, 60.0),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            userRoot(uid).collection("inventory_items").document(docId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun consumeBomForWorkshop(
        userId: String,
        item: InventoryItemDoc,
        garmentUnits: Int,
        orderCode: String,
        bcvRate: Double
    ): Result<Double> {
        val path = "users/$userId/inventory_items/${item.id}"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            require(garmentUnits > 0) { "Cantidad de prendas debe ser mayor a cero" }
            val netMeters = item.bomMetersPerUnit * garmentUnits
            val totalWithWaste = netMeters * (1.0 + item.bomWastePercent / 100.0)
            require(item.stockQty >= totalWithWaste) {
                "Stock insuficiente: requiere ${"%.2f".format(totalWithWaste)} ${item.unitMeasure} (incl. merma ${item.bomWastePercent}%)"
            }
            val newStock = (item.stockQty - totalWithWaste).coerceAtLeast(0.0)
            userRoot(uid).collection("inventory_items").document(item.id)
                .update(
                    mapOf(
                        "stockQty" to newStock,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

            val totalCostUsd = BigDecimal.valueOf(totalWithWaste).multiply(BigDecimal.valueOf(item.weightedAvgCostUsd))
            val totalCostVes = FiscalMathEngine.usdToVes(totalCostUsd, BigDecimal.valueOf(bcvRate))
            if (totalCostVes > BigDecimal.ZERO) {
                postJournalEntry(
                    uid,
                    AccountingEngine.buildWorkshopBomConsumptionEntry(orderCode, item.name, totalCostVes)
                )
            }
            Result.success(totalWithWaste)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Cobros CxC, Diferencial Cambiario & Retenciones IVA/ISLR ---

    suspend fun registerReceivableCollection(
        userId: String,
        invoice: FiscalDocumentDoc,
        amountUsd: Double,
        settlementBcvRate: Double,
        methodLabel: String,
        ivaWithholdingPct: Double,
        islrPct: Double,
        voucherNumber: String
    ): Result<Unit> {
        val path = "users/$userId/payments"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            require(amountUsd > 0.0 && amountUsd <= invoice.balanceDueUsd + 0.01) {
                "Monto de cobro excede el saldo pendiente"
            }

            val diff = FiscalMathEngine.calculateExchangeDifferential(
                amountUsd = BigDecimal.valueOf(amountUsd),
                emissionBcvRate = BigDecimal.valueOf(invoice.frozenBcvRate),
                settlementBcvRate = BigDecimal.valueOf(settlementBcvRate)
            )

            // Prorrateo proporcional de base e IVA para retenciones
            val ratio = if (invoice.grandTotalUsd > 0.0) (amountUsd / invoice.grandTotalUsd).coerceIn(0.0, 1.0) else 0.0
            val wh = FiscalMathEngine.calculateWithholdings(
                taxableBaseVes = BigDecimal.valueOf(invoice.taxableBaseVes * ratio),
                ivaTaxVes = BigDecimal.valueOf(invoice.ivaVes * ratio),
                ivaWithholdingPercent = BigDecimal.valueOf(ivaWithholdingPct),
                islrPercent = BigDecimal.valueOf(islrPct)
            )

            val payId = "pay_${System.currentTimeMillis()}"
            val receiptCode = "REC-2026-${(1000..9999).random()}"
            val payPayload = mapOf(
                "userId" to uid,
                "receiptCode" to receiptCode,
                "paymentKind" to if (wh.ivaWithheldVes > BigDecimal.ZERO || wh.islrWithheldVes > BigDecimal.ZERO) "RETENCION" else "COBRO_CXC",
                "referenceDocNumber" to invoice.documentNumber,
                "customerRif" to invoice.customerRif,
                "customerName" to invoice.customerName,
                "method" to methodLabel.take(60),
                "amountUsd" to amountUsd,
                "emissionBcvRate" to invoice.frozenBcvRate,
                "settlementBcvRate" to settlementBcvRate,
                "differentialVes" to diff.differentialVes.toDouble(),
                "ivaWithheldVes" to wh.ivaWithheldVes.toDouble(),
                "islrWithheldVes" to wh.islrWithheldVes.toDouble(),
                "voucherNumber" to voucherNumber.trim().take(40),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            userRoot(uid).collection("payments").document(payId).set(payPayload).await()

            // Rebajar balanceDueUsd en la factura (único campo mutable permitido por firestore.rules)
            val newBalance = (invoice.balanceDueUsd - amountUsd).coerceAtLeast(0.0)
            userRoot(uid).collection("fiscal_documents").document(invoice.id)
                .update(
                    mapOf(
                        "balanceDueUsd" to FiscalMathEngine.roundMoney(BigDecimal.valueOf(newBalance)).toDouble(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

            // Asiento Contable Automático con Diferencial Cambiario y Retenciones
            val entry = AccountingEngine.buildReceivableCollectionEntry(
                receiptRef = receiptCode,
                customerName = invoice.customerName,
                differential = diff,
                ivaWithheldVes = wh.ivaWithheldVes,
                islrWithheldVes = wh.islrWithheldVes
            )
            postJournalEntry(uid, entry)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    private suspend fun postJournalEntry(uid: String, draft: JournalEntryDraft) {
        require(draft.isBalanced) { "No se permite publicar un asiento contable desbalanceado" }
        val summary = draft.lines.joinToString("\n") { line ->
            val d = if (line.debitVes > BigDecimal.ZERO) "Debe Bs ${line.debitVes.toPlainString()}" else ""
            val c = if (line.creditVes > BigDecimal.ZERO) "Haber Bs ${line.creditVes.toPlainString()}" else ""
            "${line.accountCode} ${line.accountName}: $d$c"
        }
        val entryId = "je_${System.currentTimeMillis()}_${(10..99).random()}"
        val payload = mapOf(
            "userId" to uid,
            "eventType" to draft.eventType.name,
            "referenceNumber" to draft.referenceNumber.take(50),
            "description" to draft.description.take(300),
            "linesSummary" to summary.take(2000),
            "totalDebitVes" to draft.totalDebitVes.toDouble(),
            "totalCreditVes" to draft.totalCreditVes.toDouble(),
            "balanced" to true,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        userRoot(uid).collection("journal_entries").document(entryId).set(payload).await()
    }
}
