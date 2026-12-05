CREATE TABLE public.users (
    user_id bigint NOT NULL,
    username character varying(22),
    email character varying(40),
    password text,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone,
    deleted_at timestamp with time zone,
    updated_by bigint,
    deleted_by bigint
);
ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_email_key UNIQUE (email);
ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_pkey PRIMARY KEY (user_id);
ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_username_key UNIQUE (username);
ALTER TABLE ONLY public.users
    ADD CONSTRAINT fk_user_deleted_by FOREIGN KEY (deleted_by) REFERENCES public.users(user_id);
ALTER TABLE ONLY public.users
    ADD CONSTRAINT fk_user_updated_by FOREIGN KEY (updated_by) REFERENCES public.users(user_id);

