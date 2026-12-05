CREATE TABLE public.two_factor_settings (
    username CHARACTER VARYING(22) PRIMARY KEY,
    secret_ciphertext CHARACTER VARYING(255) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    last_used_step BIGINT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    enabled_at TIMESTAMP WITH TIME ZONE,
    updated_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT fk_two_factor_user
        FOREIGN KEY (username) REFERENCES public.users(username),
    CONSTRAINT two_factor_enabled_at_check
        CHECK (NOT enabled OR enabled_at IS NOT NULL)
);

CREATE TABLE public.two_factor_recovery_codes (
    code_id UUID PRIMARY KEY,
    username CHARACTER VARYING(22) NOT NULL,
    code_hash CHARACTER VARYING(72) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    used_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT fk_two_factor_recovery_code_user
        FOREIGN KEY (username) REFERENCES public.users(username)
);

CREATE INDEX idx_two_factor_recovery_codes_username
    ON public.two_factor_recovery_codes (username);
