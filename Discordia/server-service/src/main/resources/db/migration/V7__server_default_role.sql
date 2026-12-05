-- Añadir rol por defecto configurable para nuevos miembros.
-- Permite a cada servidor definir qué rol reciben automáticamente al unirse.

ALTER TABLE servers
    ADD COLUMN default_role_id BIGINT,
    ADD CONSTRAINT fk_servers_default_role
        FOREIGN KEY (default_role_id)
        REFERENCES roles (role_id);