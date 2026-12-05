CREATE OR REPLACE FUNCTION push_reset_legacy_and_enable_multicuenta(target_environment VARCHAR)
RETURNS INTEGER AS $$
DECLARE
    removed INTEGER;
BEGIN
    IF target_environment IS NULL OR length(btrim(target_environment)) = 0 THEN
        RAISE EXCEPTION 'A target environment is required';
    END IF;

    PERFORM pg_advisory_xact_lock(18188, hashtext(target_environment));
    IF EXISTS (
        SELECT 1 FROM push_multicuenta_environments WHERE environment = target_environment
    ) THEN
        RETURN 0;
    END IF;

    DELETE FROM push_installations WHERE environment = target_environment;
    GET DIAGNOSTICS removed = ROW_COUNT;
    -- Remove unclaimed backfill copies along with their account rows.
    DELETE FROM push_destinations
    WHERE environment = target_environment AND legacy_installation_id IS NOT NULL
      AND gateway_installation_id IS NULL;

    INSERT INTO push_multicuenta_environments VALUES (target_environment);
    RETURN removed;
END;
$$ LANGUAGE plpgsql;
