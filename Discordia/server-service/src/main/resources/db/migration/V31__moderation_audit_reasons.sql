-- Motivo opcional y reporte de origen para las acciones de moderación.
ALTER TABLE moderation_audit_log
    ADD COLUMN reason VARCHAR(280),
    ADD COLUMN report_id BIGINT;

ALTER TABLE moderation_audit_log
    ADD CONSTRAINT fk_moderation_audit_log_report
    FOREIGN KEY (report_id) REFERENCES server_reports(report_id) ON DELETE SET NULL;

CREATE INDEX idx_moderation_audit_log_report
    ON moderation_audit_log (report_id)
    WHERE report_id IS NOT NULL;
