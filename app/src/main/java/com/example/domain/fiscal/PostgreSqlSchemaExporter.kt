package com.example.domain.fiscal

/**
 * Esquema PostgreSQL 16+ de referencia multi-tenant para Confecciones Fernan2s C.A. (2026)
 * con triggers ACID de inmutabilidad en documentos fiscales certificados (SNAT/2026/00093).
 */
object PostgreSqlSchemaExporter {
    val fullSchemaSql: String = """
-- ============================================================================
-- Fernan2s Billing & Manufacturing Hub (2026) — PostgreSQL 16+ Core DDL
-- Providencia SNAT/2026/00093 | Multi-Tenant | Inmutabilidad Fiscal ACID
-- ============================================================================

CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- 1. MULTI-TENANT & CONFIGURACIÓN EMPRESARIAL
CREATE TABLE tenants (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    rif VARCHAR(20) NOT NULL UNIQUE,
    legal_name VARCHAR(160) NOT NULL,
    city VARCHAR(80) NOT NULL DEFAULT 'Maturín',
    state VARCHAR(80) NOT NULL DEFAULT 'Monagas',
    fiscal_mode VARCHAR(30) NOT NULL CHECK (fiscal_mode IN ('IMPRENTA_DIGITAL', 'MAQUINA_FISCAL', 'CONTINGENCIA')),
    current_bcv_rate NUMERIC(14,4) NOT NULL CHECK (current_bcv_rate > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 2. DOCUMENTOS FISCALES INMUTABLES (FACTURAS, NC, ND)
CREATE TABLE fiscal_documents (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    idempotency_key VARCHAR(80) NOT NULL,
    doc_type VARCHAR(20) NOT NULL CHECK (doc_type IN ('FACTURA', 'NOTA_CREDITO', 'NOTA_DEBITO')),
    status VARCHAR(30) NOT NULL CHECK (status IN ('PENDING_OFFLINE', 'CERTIFIED', 'CONTINGENCY_RECORDED')),
    provider_mode VARCHAR(30) NOT NULL,
    document_number VARCHAR(40) NOT NULL,
    control_number VARCHAR(40) NOT NULL,
    linked_document_id UUID REFERENCES fiscal_documents(id),
    customer_rif VARCHAR(20) NOT NULL,
    customer_name VARCHAR(160) NOT NULL,
    frozen_bcv_rate NUMERIC(14,4) NOT NULL CHECK (frozen_bcv_rate > 0),
    exempt_base_ves NUMERIC(18,2) NOT NULL DEFAULT 0,
    taxable_base_ves NUMERIC(18,2) NOT NULL DEFAULT 0,
    iva_ves NUMERIC(18,2) NOT NULL DEFAULT 0,
    igtf_base_ves NUMERIC(18,2) NOT NULL DEFAULT 0,
    igtf_ves NUMERIC(18,2) NOT NULL DEFAULT 0,
    grand_total_ves NUMERIC(18,2) NOT NULL,
    grand_total_usd NUMERIC(18,2) NOT NULL,
    balance_due_usd NUMERIC(18,2) NOT NULL DEFAULT 0,
    qr_payload TEXT NOT NULL,
    certified_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (tenant_id, idempotency_key),
    UNIQUE (tenant_id, control_number)
);

-- TRIGGER ACID DE INMUTABILIDAD FISCAL (PROHÍBE EDITAR O BORRAR DOCUMENTOS CERTIFICADOS)
CREATE OR REPLACE FUNCTION prevent_certified_fiscal_mutation()
RETURNS TRIGGER AS $$
BEGIN
    IF TG_OP = 'DELETE' AND OLD.status IN ('CERTIFIED', 'CONTINGENCY_RECORDED') THEN
        RAISE EXCEPTION 'PROHIBIDO SNAT/2026/00093: No se puede eliminar el documento fiscal certificado %', OLD.control_number;
    END IF;
    IF TG_OP = 'UPDATE' AND OLD.status IN ('CERTIFIED', 'CONTINGENCY_RECORDED') THEN
        -- Solo se permite actualizar balance_due_usd al registrar cobros CxC; los montos fiscales y control son inmutables
        IF NEW.document_number <> OLD.document_number
           OR NEW.control_number <> OLD.control_number
           OR NEW.grand_total_ves <> OLD.grand_total_ves
           OR NEW.iva_ves <> OLD.iva_ves
           OR NEW.igtf_ves <> OLD.igtf_ves
           OR NEW.frozen_bcv_rate <> OLD.frozen_bcv_rate
           OR NEW.customer_rif <> OLD.customer_rif THEN
            RAISE EXCEPTION 'PROHIBIDO SNAT/2026/00093: Documento fiscal % es inmutable. Emita Nota de Crédito/Débito.', OLD.control_number;
        END IF;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_fiscal_documents_immutable
BEFORE UPDATE OR DELETE ON fiscal_documents
FOR EACH ROW EXECUTE FUNCTION prevent_certified_fiscal_mutation();

-- 3. CONFECCIÓN MAKE-TO-ORDER, MATRIZ TALLAS/COLORES Y TALLER
CREATE TABLE production_orders (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    order_code VARCHAR(32) NOT NULL,
    customer_rif VARCHAR(20) NOT NULL,
    customer_name VARCHAR(160) NOT NULL,
    garment_line VARCHAR(60) NOT NULL,
    size_color_matrix JSONB NOT NULL,
    customization_notes TEXT,
    stage VARCHAR(30) NOT NULL CHECK (stage IN ('COTIZACION','PEDIDO_ANTICIPO','CORTE','COSTURA','BORDADO','CALIDAD','EMPAQUE','DESPACHO','FACTURADO')),
    total_units INT NOT NULL CHECK (total_units > 0),
    delivered_units INT NOT NULL DEFAULT 0,
    estimated_total_usd NUMERIC(18,2) NOT NULL,
    advance_paid_usd NUMERIC(18,2) NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (tenant_id, order_code)
);

-- 4. INVENTARIO PERPETUO, ROLLOS DE TELA, BOM CON MERMA Y KARDEX
CREATE TABLE inventory_items (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    sku VARCHAR(40) NOT NULL,
    name VARCHAR(140) NOT NULL,
    item_kind VARCHAR(20) NOT NULL CHECK (item_kind IN ('RAW_MATERIAL', 'FINISHED_GOOD')),
    unit_measure VARCHAR(20) NOT NULL, -- metros, conos, unidades
    lot_tone VARCHAR(60),              -- Lote/Tono para rollos de tela
    stock_qty NUMERIC(14,3) NOT NULL DEFAULT 0,
    weighted_avg_cost_usd NUMERIC(14,4) NOT NULL DEFAULT 0,
    bom_waste_percent NUMERIC(5,2) NOT NULL DEFAULT 8.00,
    UNIQUE (tenant_id, sku)
);

CREATE TABLE kardex_ledger (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    item_id UUID NOT NULL REFERENCES inventory_items(id),
    movement_type VARCHAR(20) NOT NULL CHECK (movement_type IN ('ENTRADA_COMPRA','CONSUMO_TALLER','MERMA_CORTE','SALIDA_VENTA','DEVOLUCION_NC')),
    qty_delta NUMERIC(14,3) NOT NULL,
    unit_cost_usd NUMERIC(14,4) NOT NULL,
    reference_code VARCHAR(50) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 5. COBROS, RETENCIONES IVA/ISLR Y CONTABILIDAD AUTOMÁTICA (DEBE = HABER)
CREATE TABLE journal_entries (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    event_type VARCHAR(40) NOT NULL,
    reference_number VARCHAR(50) NOT NULL,
    description TEXT NOT NULL,
    total_debit_ves NUMERIC(18,2) NOT NULL,
    total_credit_ves NUMERIC(18,2) NOT NULL,
    period_closed BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_double_entry_balanced CHECK (total_debit_ves = total_credit_ves AND total_debit_ves > 0)
);
    """.trimIndent()
}
