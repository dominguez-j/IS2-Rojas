-- Compras de paquetes de puntos pagadas con el proveedor externo (Mercado Pago).
--
-- `id` viaja como `external_reference`: es lo que vincula un pago del proveedor con la compra.
-- Puntos y precio se copian del paquete al crearla, así cambiar el catálogo no altera compras en
-- curso. `(username, idempotency_key)` hace que reintentar el mismo pedido devuelva la misma
-- compra en lugar de crear otra.
CREATE TABLE IF NOT EXISTS point_purchases (
    id UUID PRIMARY KEY,
    username VARCHAR(22) NOT NULL,
    idempotency_key VARCHAR(64) NOT NULL,
    package_id VARCHAR(32) NOT NULL REFERENCES point_packages (id),
    points INTEGER NOT NULL,
    price_cents BIGINT NOT NULL,
    currency CHAR(3) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'pending',
    checkout_url TEXT,
    provider_payment_id VARCHAR(64),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_point_purchases_idempotency UNIQUE (username, idempotency_key),
    CONSTRAINT chk_point_purchases_status CHECK (status IN ('pending', 'approved', 'rejected'))
);

-- Un pago del proveedor corresponde a una sola compra.
CREATE UNIQUE INDEX IF NOT EXISTS uq_point_purchases_provider_payment
    ON point_purchases (provider_payment_id)
    WHERE provider_payment_id IS NOT NULL;

-- Garantía de "se acredita una sola vez": aunque el proveedor notifique el mismo pago varias
-- veces o en paralelo, una compra genera como máximo un movimiento en el libro.
ALTER TABLE points_ledger ADD COLUMN IF NOT EXISTS purchase_id UUID REFERENCES point_purchases (id);

CREATE UNIQUE INDEX IF NOT EXISTS uq_points_ledger_purchase
    ON points_ledger (purchase_id)
    WHERE purchase_id IS NOT NULL;
