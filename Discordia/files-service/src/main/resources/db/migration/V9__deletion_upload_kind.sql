-- Tipo de carga de cada baja: fija las claves de la familia y el contrato que la confirma.
-- Las bajas anteriores son todas de avatares.
ALTER TABLE deletion_request
    ADD COLUMN upload_kind TEXT NOT NULL DEFAULT 'AVATAR'
        CHECK (upload_kind IN ('AVATAR', 'EMOJI'));
