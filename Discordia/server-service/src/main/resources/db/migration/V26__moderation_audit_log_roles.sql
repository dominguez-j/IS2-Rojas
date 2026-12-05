-- Acciones sobre roles en el registro de auditoria de moderacion.
-- `target_username` pasa a ser opcional: crear/actualizar/eliminar un rol no tiene
-- un miembro objetivo. `role_name` guarda el nombre del rol involucrado.

ALTER TABLE moderation_audit_log ALTER COLUMN target_username DROP NOT NULL;
ALTER TABLE moderation_audit_log ADD COLUMN role_name VARCHAR(30);

ALTER TABLE moderation_audit_log
    ADD CONSTRAINT chk_moderation_audit_log_role
    CHECK (
        role_name IS NULL
        OR (char_length(role_name) BETWEEN 1 AND 30 AND role_name = btrim(role_name))
    );

-- Toda entrada tiene al menos un sujeto: un miembro, un rol, o ambos.
ALTER TABLE moderation_audit_log
    ADD CONSTRAINT chk_moderation_audit_log_subject
    CHECK (target_username IS NOT NULL OR role_name IS NOT NULL);
