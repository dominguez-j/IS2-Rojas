-- Relaciones de bloqueo entre cuentas. La política de contacto es bidireccional:
-- si existe una fila en cualquier dirección, ninguna de las dos partes puede
-- iniciar un DM o una llamada privada. El historial existente no se elimina.
CREATE TABLE IF NOT EXISTS public.user_blocks (
    blocker_username VARCHAR(22) NOT NULL,
    blocked_username VARCHAR(22) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT user_blocks_pkey PRIMARY KEY (blocker_username, blocked_username),
    CONSTRAINT chk_user_blocks_not_self CHECK (blocker_username <> blocked_username),
    CONSTRAINT fk_user_blocks_blocker
        FOREIGN KEY (blocker_username) REFERENCES public.users (username) ON DELETE CASCADE,
    CONSTRAINT fk_user_blocks_blocked
        FOREIGN KEY (blocked_username) REFERENCES public.users (username) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_user_blocks_blocked
    ON public.user_blocks (blocked_username);
