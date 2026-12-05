-- Reportes de moderacion: un miembro reporta un mensaje o un usuario para que
-- los moderadores lo revisen. El permiso manage_reports habilita ver y resolver
-- los reportes; reportar no exige permiso, solo ser miembro.

INSERT INTO permissions (code)
VALUES ('manage_reports');

CREATE TABLE server_reports (
    report_id BIGSERIAL PRIMARY KEY,
    server_id UUID NOT NULL,
    reporter VARCHAR(22) NOT NULL,
    target_type VARCHAR(8) NOT NULL,
    target_ref VARCHAR(255) NOT NULL,
    reason VARCHAR(512) NOT NULL,
    context VARCHAR(280),
    status VARCHAR(16) NOT NULL DEFAULT 'pending',
    created_at TIMESTAMP NOT NULL,

    CONSTRAINT fk_server_reports_server
    FOREIGN KEY (server_id)
    REFERENCES servers(server_id) ON DELETE CASCADE,

    CONSTRAINT chk_server_reports_reporter
    CHECK (char_length(reporter) BETWEEN 3 AND 22 AND reporter = lower(btrim(reporter))),
    CONSTRAINT chk_server_reports_target_type
    CHECK (target_type IN ('message', 'user')),
    CONSTRAINT chk_server_reports_reason
    CHECK (char_length(reason) BETWEEN 1 AND 512),
    CONSTRAINT chk_server_reports_status
    CHECK (status IN ('pending', 'resolved', 'dismissed'))
);

-- CA2: un reporte pendiente por reporter sobre el mismo contenido se rechaza.
-- Al resolverlo/descartarlo deja de contar, asi se puede volver a reportar.
CREATE UNIQUE INDEX uq_server_reports_pending
ON server_reports (server_id, reporter, target_type, target_ref)
WHERE status = 'pending';

-- La consulta pide los reportes de un servidor de mas reciente a mas viejo.
CREATE INDEX idx_server_reports_server_time
ON server_reports (server_id, created_at DESC, report_id DESC);
