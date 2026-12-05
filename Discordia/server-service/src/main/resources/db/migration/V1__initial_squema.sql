CREATE TABLE servers (
    server_id UUID PRIMARY KEY DEFAULT uuidv7(),
    name VARCHAR(100) NOT NULL,
    description VARCHAR(1024),
    owner_id UUID NOT NULL,
    created_by UUID NOT NULL,
    created_at TIMESTAMP,
    updated_by UUID,
    updated_at TIMESTAMP,
    deleted_by UUID,
    deleted_at TIMESTAMP
);

CREATE TABLE categories (
    category_id UUID PRIMARY KEY DEFAULT uuidv7(),
    description VARCHAR(40) NOT NULL
);

CREATE UNIQUE INDEX categories_description_unique_idx
    ON categories (LOWER(description));

-- CREATE TABLE channel_types (
--     channel_type_id UUID PRIMARY KEY DEFAULT uuidv7(),
--     description VARCHAR(20) NOT NULL
-- );

-- CREATE UNIQUE INDEX channel_types_description_unique_idx
--     ON channel_types (LOWER(description));

CREATE TABLE channels (
    channel_id UUID PRIMARY KEY DEFAULT uuidv7(),
    server_id UUID NOT NULL,
    category_id UUID,
    name VARCHAR(30) NOT NULL,
    topic VARCHAR(30),
    type VARCHAR(20) NOT NULL,
    created_by UUID NOT NULL,
    created_at TIMESTAMP,
    updated_by UUID,
    updated_at TIMESTAMP,
    deleted_by UUID,
    deleted_at TIMESTAMP,

    CONSTRAINT fk_channels_server
    FOREIGN KEY (server_id)
    REFERENCES servers(server_id),

    CONSTRAINT fk_channels_category
    FOREIGN KEY (category_id)
    REFERENCES categories(category_id)
);

CREATE TABLE server_members (
    server_id UUID NOT NULL,
    user_id UUID NOT NULL,
    joined_at TIMESTAMP NOT NULL,

    PRIMARY KEY (server_id, user_id),

    CONSTRAINT fk_server_members_server
    FOREIGN KEY (server_id)
    REFERENCES servers(server_id)
);

CREATE INDEX idx_server_members_user
ON server_members (user_id);
