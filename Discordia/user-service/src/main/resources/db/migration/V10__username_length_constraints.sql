-- Regla única de usuario: username entre 3 y 22 caracteres, email hasta 40.
-- Los máximos ya los imponen las columnas varchar(22) y varchar(40); acá se agrega el mínimo.
ALTER TABLE public.users
    ADD CONSTRAINT users_username_length_check CHECK (char_length(username) BETWEEN 3 AND 22);

ALTER TABLE public.user_profiles
    ADD CONSTRAINT user_profiles_username_length_check CHECK (char_length(username) BETWEEN 3 AND 22);
