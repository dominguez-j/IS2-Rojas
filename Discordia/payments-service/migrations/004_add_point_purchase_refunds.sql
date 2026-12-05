-- Reembolso de compras de puntos.
--
-- Una compra aprobada puede pasar a `refund_pending` (ya se descontaron los puntos y falta que
-- Mercado Pago confirme la devolución) y de ahí a `refunded`, o volver a `approved` si el
-- reembolso se rechaza y se devuelven los puntos.
--
-- Las migraciones corren en cada arranque y la 003 vuelve a declarar su constraint y su índice
-- con `IF NOT EXISTS`: por eso se reemplazan conservando el nombre y solo si siguen con la
-- definición vieja.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conname = 'chk_point_purchases_status'
          AND pg_get_constraintdef(oid) NOT LIKE '%refunded%'
    ) THEN
        ALTER TABLE point_purchases DROP CONSTRAINT chk_point_purchases_status;
        ALTER TABLE point_purchases ADD CONSTRAINT chk_point_purchases_status
            CHECK (status IN ('pending', 'approved', 'rejected', 'refund_pending', 'refunded'));
    END IF;
END $$;

-- El reembolso y su compensación también se registran en el libro con el `purchase_id` de la
-- compra, así que el "se acredita una sola vez" pasa a valer solo para la acreditación.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM pg_indexes
        WHERE indexname = 'uq_points_ledger_purchase'
          AND indexdef NOT LIKE '%reason%'
    ) THEN
        DROP INDEX uq_points_ledger_purchase;
        CREATE UNIQUE INDEX uq_points_ledger_purchase
            ON points_ledger (purchase_id)
            WHERE purchase_id IS NOT NULL AND reason = 'purchase';
    END IF;
END $$;
