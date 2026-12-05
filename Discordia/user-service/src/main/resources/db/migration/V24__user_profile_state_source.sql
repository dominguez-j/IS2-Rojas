-- Origen del estado del perfil. INACTIVITY marca el ausente automático que pone el cliente por
-- inactividad, para poder deshacerlo con actividad sin pisar un ausente elegido a mano. Solo se
-- conserva junto con IDLE; los perfiles existentes quedan como elección manual.
ALTER TABLE user_profiles
    ADD COLUMN state_source VARCHAR(16) NOT NULL DEFAULT 'MANUAL';

ALTER TABLE user_profiles
    ADD CONSTRAINT chk_user_profiles_state_source
    CHECK (state_source IN ('MANUAL', 'INACTIVITY')
        AND (state_source = 'MANUAL' OR state = 'IDLE'));
