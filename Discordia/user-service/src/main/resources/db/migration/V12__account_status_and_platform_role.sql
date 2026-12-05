ALTER TABLE public.users
    ADD COLUMN account_status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    ADD COLUMN platform_role VARCHAR(16) NOT NULL DEFAULT 'USER',
    ADD CONSTRAINT users_account_status_check
        CHECK (account_status IN ('ACTIVE', 'SUSPENDED')),
    ADD CONSTRAINT users_platform_role_check
        CHECK (platform_role IN ('USER', 'STAFF'));

CREATE INDEX idx_users_admin_search
    ON public.users (account_status, LOWER(username));

-- El primer usuario de staff se habilita fuera de la interfaz normal:
-- UPDATE public.users SET platform_role = 'STAFF' WHERE username = '<username>';
