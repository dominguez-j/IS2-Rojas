-- Las categorias pasan a pertenecer a un servidor y a tener un orden.
-- La tabla previa era global y no era utilizada por ningun caso de uso.
ALTER TABLE channels DROP CONSTRAINT fk_channels_category;

UPDATE channels SET category_id = NULL;

DROP TABLE categories;

CREATE TABLE categories (
    category_id UUID PRIMARY KEY DEFAULT uuidv7(),
    server_id UUID NOT NULL,
    name VARCHAR(30) NOT NULL,
    position INTEGER NOT NULL DEFAULT 0,
    created_by VARCHAR(22) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_by VARCHAR(22) NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    deleted_by VARCHAR(22),
    deleted_at TIMESTAMP,

    CONSTRAINT fk_categories_server
    FOREIGN KEY (server_id)
    REFERENCES servers(server_id),

    CONSTRAINT chk_categories_created_by
        CHECK (char_length(created_by) BETWEEN 3 AND 22 AND created_by = lower(btrim(created_by))),
    CONSTRAINT chk_categories_updated_by
        CHECK (char_length(updated_by) BETWEEN 3 AND 22 AND updated_by = lower(btrim(updated_by))),
    CONSTRAINT chk_categories_deleted_by
        CHECK (deleted_by IS NULL OR (char_length(deleted_by) BETWEEN 3 AND 22 AND deleted_by = lower(btrim(deleted_by))))
);

CREATE UNIQUE INDEX categories_server_name_unique_idx
    ON categories (server_id, LOWER(name))
    WHERE deleted_at IS NULL;

CREATE INDEX idx_categories_server
    ON categories (server_id);

ALTER TABLE channels ADD COLUMN position INTEGER NOT NULL DEFAULT 0;

ALTER TABLE channels
    ADD CONSTRAINT fk_channels_category
    FOREIGN KEY (category_id)
    REFERENCES categories(category_id);
