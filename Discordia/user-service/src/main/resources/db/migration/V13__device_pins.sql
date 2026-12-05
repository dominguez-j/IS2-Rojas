CREATE TABLE public.device_pins (
    pin_id UUID PRIMARY KEY,
    username CHARACTER VARYING(22) NOT NULL,
    device_id CHARACTER VARYING(64) NOT NULL,
    pin_hash CHARACTER VARYING(72) NOT NULL,
    device_secret_hash CHARACTER VARYING(64) NOT NULL,
    failed_attempts INTEGER NOT NULL DEFAULT 0,
    locked_until TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT fk_device_pin_user
        FOREIGN KEY (username) REFERENCES public.users(username),
    CONSTRAINT uq_device_pin_user_device
        UNIQUE (username, device_id),
    CONSTRAINT uq_device_pin_secret_hash
        UNIQUE (device_secret_hash),
    CONSTRAINT device_pins_failed_attempts_check
        CHECK (failed_attempts >= 0)
);
