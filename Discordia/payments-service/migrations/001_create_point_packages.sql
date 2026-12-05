-- Catálogo de paquetes de puntos a la venta.
--
-- El precio lo define siempre el backend: el cliente elige un `id` y nunca envía un monto.
-- `price_cents` está en centavos de `currency` para no operar con decimales binarios.
-- Las migraciones se aplican en cada arranque, así que la carga inicial no pisa cambios manuales.
CREATE TABLE IF NOT EXISTS point_packages (
    id VARCHAR(32) PRIMARY KEY,
    points INTEGER NOT NULL,
    price_cents BIGINT NOT NULL,
    currency CHAR(3) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT chk_point_packages_points CHECK (points > 0),
    CONSTRAINT chk_point_packages_price CHECK (price_cents > 0)
);

INSERT INTO point_packages (id, points, price_cents, currency, sort_order) VALUES
    ('points-100', 100, 100000, 'ARS', 1),
    ('points-550', 550, 500000, 'ARS', 2),
    ('points-1200', 1200, 1000000, 'ARS', 3)
ON CONFLICT (id) DO NOTHING;
