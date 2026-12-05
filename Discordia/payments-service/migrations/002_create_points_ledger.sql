-- Libro de movimientos de puntos: cada acreditación o débito es una fila inmutable.
--
-- El saldo de un usuario es la suma de `points`; no se guarda un total que se pise, así el
-- historial y el saldo nunca se contradicen. `username` es la identidad del access token
-- (sin foreign key a User Service, ADR-002).
CREATE TABLE IF NOT EXISTS points_ledger (
    id UUID PRIMARY KEY,
    username VARCHAR(22) NOT NULL,
    points INTEGER NOT NULL,
    reason VARCHAR(32) NOT NULL,
    package_id VARCHAR(32) REFERENCES point_packages (id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_points_ledger_points CHECK (points <> 0)
);

CREATE INDEX IF NOT EXISTS idx_points_ledger_username_created
    ON points_ledger (username, created_at DESC, id DESC);
