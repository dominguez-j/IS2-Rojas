-- La auditoría persistida se reemplaza por eventos estructurados en el log de la aplicación.
-- El permiso view_audit_log se conserva: ahora autoriza la consulta del registro que
-- server-service obtiene desde Loki. Las migraciones históricas se mantienen para que las
-- instalaciones existentes puedan avanzar.

DROP TABLE IF EXISTS moderation_audit_log;
