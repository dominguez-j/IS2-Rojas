CREATE TABLE public.user_profiles (
    profile_id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    username CHARACTER VARYING(22) NOT NULL,
    alias CHARACTER VARYING(22) NOT NULL,
    description CHARACTER VARYING(2000) NOT NULL DEFAULT '',
    state CHARACTER VARYING(32) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE,
    deleted_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT fk_user_profiles_user FOREIGN KEY (user_id) REFERENCES public.users(user_id),
    CONSTRAINT user_profiles_user_id_key UNIQUE (user_id)
);

INSERT INTO public.user_profiles (
    profile_id, user_id, username, alias, description, state, created_at, updated_at, deleted_at
)
SELECT
    uuidv7(), user_id, LOWER(TRIM(username)), TRIM(username), '', 'ONLINE', created_at, updated_at, deleted_at
FROM public.users
WHERE username IS NOT NULL;

CREATE UNIQUE INDEX user_profiles_username_key ON public.user_profiles (LOWER(username));
