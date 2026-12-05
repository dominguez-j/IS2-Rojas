ALTER TABLE public.user_identities
    ADD COLUMN username CHARACTER VARYING(22);

UPDATE public.user_identities identity
SET username = LOWER(TRIM(users.username))
FROM public.users users
WHERE identity.user_id = users.user_id;

ALTER TABLE public.user_identities
    ALTER COLUMN username SET NOT NULL,
    DROP CONSTRAINT fk_user_identity_user,
    DROP COLUMN user_id;

ALTER TABLE public.users
    ADD COLUMN updated_by_username CHARACTER VARYING(22),
    ADD COLUMN deleted_by_username CHARACTER VARYING(22);

UPDATE public.users target
SET updated_by_username = LOWER(TRIM(actor.username))
FROM public.users actor
WHERE target.updated_by = actor.user_id;

UPDATE public.users target
SET deleted_by_username = LOWER(TRIM(actor.username))
FROM public.users actor
WHERE target.deleted_by = actor.user_id;

ALTER TABLE public.password_recovery_requests
    ADD COLUMN username CHARACTER VARYING(22);

UPDATE public.password_recovery_requests recovery
SET username = LOWER(TRIM(users.username))
FROM public.users users
WHERE recovery.user_id = users.user_id;

ALTER TABLE public.password_recovery_requests
    ALTER COLUMN username SET NOT NULL,
    DROP CONSTRAINT fk_password_recovery_user,
    DROP COLUMN user_id;

ALTER TABLE public.users
    DROP CONSTRAINT fk_user_updated_by,
    DROP CONSTRAINT fk_user_deleted_by,
    DROP CONSTRAINT users_pkey;

UPDATE public.users
SET username = LOWER(TRIM(username));

ALTER TABLE public.users
    ALTER COLUMN username SET NOT NULL,
    ADD CONSTRAINT users_pkey PRIMARY KEY (username),
    DROP COLUMN updated_by,
    DROP COLUMN deleted_by,
    DROP COLUMN user_id;

DROP INDEX public.users_username_key;

ALTER TABLE public.users
    RENAME COLUMN updated_by_username TO updated_by;

ALTER TABLE public.users
    RENAME COLUMN deleted_by_username TO deleted_by;

ALTER TABLE public.users
    ADD CONSTRAINT fk_user_updated_by FOREIGN KEY (updated_by) REFERENCES public.users(username),
    ADD CONSTRAINT fk_user_deleted_by FOREIGN KEY (deleted_by) REFERENCES public.users(username);

ALTER TABLE public.password_recovery_requests
    ADD CONSTRAINT fk_password_recovery_user
        FOREIGN KEY (username) REFERENCES public.users(username);

CREATE INDEX idx_password_recovery_username
    ON public.password_recovery_requests (username);

CLUSTER public.users USING users_pkey;

ALTER TABLE public.user_identities
    ADD CONSTRAINT fk_user_identity_user FOREIGN KEY (username) REFERENCES public.users(username),
    ADD CONSTRAINT uq_user_identity_user_provider UNIQUE (username, provider);

CREATE INDEX idx_user_identity_user ON public.user_identities (username);
