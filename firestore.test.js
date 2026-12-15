const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_fernan2s";
const BOB_UID = "bob_other_tenant";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

function validFiscalDoc(uid, overrides = {}) {
  const ts = new Date(Date.now() - 2000);
  return {
    userId: uid,
    idempotencyKey: "IDEM-AABBCC112233",
    docType: "FACTURA",
    status: "CERTIFIED",
    providerMode: "IMPRENTA_DIGITAL",
    documentNumber: "FAC-00000001",
    controlNumber: "00-20260001",
    customerRif: "J-30112233-4",
    customerName: "Colegio Bolívar Maturín",
    itemsSummary: "10x Chemise Escolar",
    paymentSummary: "USD Efectivo + Pago Móvil",
    frozenBcvRate: 54.5,
    exemptBaseVes: 5450.0,
    taxableBaseVes: 0.0,
    ivaVes: 0.0,
    igtfBaseVes: 2725.0,
    igtfVes: 81.75,
    grandTotalVes: 5531.75,
    grandTotalUsd: 101.5,
    balanceDueUsd: 50.0,
    changeDueUsd: 0.0,
    qrPayload: "SNAT2026|RIF:J-50284910-4|CTRL:00-20260001",
    officialTimestampIso: "2026-12-15T12:00:00Z",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

test("Unauthenticated user cannot read or write any Fernan2s collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("fiscal_documents").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("fiscal_documents").doc("doc_1").set(validFiscalDoc(ALICE_UID))
  );
});

test("Cross-user tenant isolation blocks Bob from reading or writing Alice's documents", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("fiscal_documents").doc("doc_1").set(validFiscalDoc(ALICE_UID))
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("fiscal_documents").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("fiscal_documents").doc("doc_1").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("fiscal_documents").doc("doc_2").set(validFiscalDoc(BOB_UID))
  );
});

test("Certified fiscal document enforces SNAT/2026/00093 immutability and forbids delete or fiscal mutation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const docRef = aliceDb.collection("users").doc(ALICE_UID).collection("fiscal_documents").doc("fac_01");

  await assertSucceeds(docRef.set(validFiscalDoc(ALICE_UID)));

  // Allowed: reducing balanceDueUsd on CxC collection
  await assertSucceeds(
    docRef.update({
      balanceDueUsd: 10.0,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Forbidden: mutating grandTotalVes or controlNumber
  await assertFails(
    docRef.update({
      grandTotalVes: 1.0,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    docRef.update({
      controlNumber: "00-99999999",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Forbidden: deleting certified fiscal document
  await assertFails(docRef.delete());

  // Forbidden: shadow field injection or @DocumentId `id` in payload
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("fiscal_documents").doc("fac_02").set(
      validFiscalDoc(ALICE_UID, { id: "fac_02" })
    )
  );
});

test("Journal entries enforce double-entry balance (Debe == Haber) and immutability", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("journal_entries").doc("je_1").set({
      userId: ALICE_UID,
      eventType: "FACTURA_EMITIDA",
      referenceNumber: "FAC-00000001",
      description: "Emisión Factura Fiscal",
      linesSummary: "1.1.01.01 Debe 5531.75 | 4.1.01.01 Haber 5531.75",
      totalDebitVes: 5531.75,
      totalCreditVes: 5531.75,
      balanced: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Unbalanced entry must be rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("journal_entries").doc("je_bad").set({
      userId: ALICE_UID,
      eventType: "FACTURA_EMITIDA",
      referenceNumber: "FAC-00000002",
      description: "Asiento desbalanceado",
      linesSummary: "Debe != Haber",
      totalDebitVes: 5000.0,
      totalCreditVes: 4999.0,
      balanced: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Updating or deleting posted journal entry is forbidden
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("journal_entries").doc("je_1").update({
      description: "Alterado",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("journal_entries").doc("je_1").delete()
  );
});

test("Production order allows stage transitions until FACTURADO terminal state lock", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = new Date(Date.now() - 2000);
  const orderRef = aliceDb.collection("users").doc(ALICE_UID).collection("production_orders").doc("op_1");

  await assertSucceeds(
    orderRef.set({
      userId: ALICE_UID,
      orderCode: "OP-2026-001",
      customerRif: "J-30112233-4",
      customerName: "PDVSA Monagas",
      garmentLine: "Bragas Industriales Drill",
      sizeMatrixSummary: "M:20, L:30, XL:10",
      customizationNotes: "Bordado pecho + reflectivo",
      stage: "CORTE",
      totalUnits: 60,
      deliveredUnits: 0,
      estimatedTotalUsd: 1800.0,
      advancePaidUsd: 900.0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    orderRef.update({
      stage: "FACTURADO",
      deliveredUnits: 60,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Terminal state lock prevents post-FACTURADO edits
  await assertFails(
    orderRef.update({
      stage: "COSTURA",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Tenant settings, inventory items, and payment records validate exact Kotlin payloads", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("tenant_settings").doc("default").set({
      userId: ALICE_UID,
      companyName: "Confecciones Fernan2s C.A.",
      rif: "J-50284910-4",
      city: "Maturín",
      state: "Monagas",
      bcvRate: 54.5,
      fiscalMode: "IMPRENTA_DIGITAL",
      nextSequence: 1,
      periodClosed: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("inventory_items").doc("inv_1").set({
      userId: ALICE_UID,
      sku: "TEL-GAB-AZM",
      name: "Gabardina Azul Marino 65/35",
      itemKind: "RAW_MATERIAL",
      unitMeasure: "metros",
      lotTone: "Lote G26-04 / Tono A",
      stockQty: 240.5,
      minStockQty: 50.0,
      weightedAvgCostUsd: 4.85,
      bomMetersPerUnit: 1.65,
      bomWastePercent: 8.0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("payments").doc("pay_1").set({
      userId: ALICE_UID,
      receiptCode: "REC-2026-001",
      paymentKind: "COBRO_CXC",
      referenceDocNumber: "FAC-00000001",
      customerRif: "J-30112233-4",
      customerName: "Colegio Bolívar Maturín",
      method: "PAGO_MOVIL_VES",
      amountUsd: 40.0,
      emissionBcvRate: 54.5,
      settlementBcvRate: 55.2,
      differentialVes: 28.0,
      ivaWithheldVes: 0.0,
      islrWithheldVes: 0.0,
      voucherNumber: "PM-884122",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Verify future timestamp tampering is rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("inventory_items").doc("inv_future").set({
      userId: ALICE_UID,
      sku: "TEL-BAD",
      name: "Future Timestamp",
      itemKind: "RAW_MATERIAL",
      unitMeasure: "metros",
      lotTone: "Lote X",
      stockQty: 10.0,
      minStockQty: 5.0,
      weightedAvgCostUsd: 3.0,
      bomMetersPerUnit: 1.0,
      bomWastePercent: 5.0,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});
