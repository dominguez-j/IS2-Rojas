UPDATE public.users
SET email = LOWER(TRIM(email))
WHERE email IS NOT NULL AND email <> LOWER(TRIM(email));

ALTER TABLE public.users DROP CONSTRAINT users_email_key;

CREATE UNIQUE INDEX users_email_key ON public.users (LOWER(email));

ALTER TABLE public.users
    ALTER COLUMN email TYPE character varying(40);

ALTER TABLE public.user_identities
    ALTER COLUMN email TYPE character varying(40);
