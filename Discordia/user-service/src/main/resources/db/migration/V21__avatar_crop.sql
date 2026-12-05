-- Datos de presentación declarados por el cliente. No son dimensiones verificadas por BIS.
ALTER TABLE avatar_uploads
    ADD COLUMN crop_width INTEGER,
    ADD COLUMN crop_height INTEGER,
    ADD COLUMN crop_center_x INTEGER,
    ADD COLUMN crop_center_y INTEGER,
    ADD COLUMN crop_radius INTEGER;

ALTER TABLE avatar_uploads ADD CONSTRAINT avatar_crop_valid CHECK (
    (crop_width IS NULL AND crop_height IS NULL AND crop_center_x IS NULL
        AND crop_center_y IS NULL AND crop_radius IS NULL)
    OR
    (crop_width IS NOT NULL AND crop_height IS NOT NULL AND crop_center_x IS NOT NULL
        AND crop_center_y IS NOT NULL AND crop_radius IS NOT NULL
        AND crop_width BETWEEN 1 AND 100000 AND crop_height BETWEEN 1 AND 100000
        AND crop_center_x BETWEEN 0 AND 10000 AND crop_center_y BETWEEN 0 AND 10000
        AND crop_radius BETWEEN 1 AND 10000
        AND crop_radius::BIGINT * LEAST(crop_width, crop_height) <= 2::BIGINT * crop_width * crop_center_x
        AND crop_radius::BIGINT * LEAST(crop_width, crop_height) <= 2::BIGINT * crop_width * (10000 - crop_center_x)
        AND crop_radius::BIGINT * LEAST(crop_width, crop_height) <= 2::BIGINT * crop_height * crop_center_y
        AND crop_radius::BIGINT * LEAST(crop_width, crop_height) <= 2::BIGINT * crop_height * (10000 - crop_center_y))
);
