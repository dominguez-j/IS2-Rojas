-- El alcance público deja de contener versiones; la familia se conserva internamente.
ALTER TABLE deletion_request ADD COLUMN locations JSONB;
UPDATE deletion_request SET locations = (
  SELECT COALESCE(jsonb_agg(DISTINCT jsonb_build_object('bucket', item->>'bucket', 'object', item->>'object')), '[]'::jsonb)
  FROM jsonb_array_elements(scope) item
);
ALTER TABLE deletion_request ALTER COLUMN locations SET NOT NULL;
ALTER TABLE deletion_request ADD CONSTRAINT deletion_locations_array
  CHECK (jsonb_typeof(locations) = 'array');
-- Conservar el alcance histórico, sin exigirlo a las nuevas solicitudes v3.
ALTER TABLE deletion_request ALTER COLUMN scope DROP NOT NULL;
