-- La baja exige marcadores válidos del upload, no continuidad de una generación de marcador.
-- Se conservan obligaciones, estados, fechas, inbox y outbox; no se modifican migraciones aplicadas.
ALTER TABLE deletion_request DROP COLUMN fence_generation;
