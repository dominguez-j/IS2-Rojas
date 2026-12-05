ALTER TABLE public.users
    ALTER COLUMN password DROP NOT NULL;

ALTER TABLE public.users
    ALTER COLUMN email TYPE character varying(320);

CREATE TABLE public.user_identities (
    identity_id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    provider VARCHAR(32) NOT NULL,
    provider_subject VARCHAR(255) NOT NULL,
    email VARCHAR(320) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT fk_user_identity_user
        FOREIGN KEY (user_id) REFERENCES public.users(user_id),
    CONSTRAINT uq_user_identity_provider_subject
        UNIQUE (provider, provider_subject),
    CONSTRAINT uq_user_identity_user_provider
        UNIQUE (user_id, provider)
);

CREATE INDEX idx_user_identity_user
    ON public.user_identities (user_id);
