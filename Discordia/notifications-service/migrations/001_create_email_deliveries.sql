CREATE TABLE IF NOT EXISTS email_deliveries (
    delivery_id UUID PRIMARY KEY,
    message_id UUID NOT NULL UNIQUE,
    correlation_id UUID NOT NULL,
    recipient VARCHAR(320) NOT NULL,
    template_id VARCHAR(100) NOT NULL,
    template_version INTEGER NOT NULL,
    status VARCHAR(32) NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 1,
    provider_message_id VARCHAR(255),
    last_error_code VARCHAR(100),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    sent_at TIMESTAMP WITH TIME ZONE
);
