-- Process generations invalidate only short-lived proof reuse, never established gameplay or durable safety work.
CREATE TABLE laslog.gateway_time_generation(singleton boolean PRIMARY KEY CHECK(singleton),generation uuid NOT NULL);
INSERT INTO laslog.gateway_time_generation VALUES(true,gen_random_uuid());
ALTER TABLE laslog.gateway_login_attempts ADD COLUMN time_generation uuid;
ALTER TABLE laslog.minecraft_binding_challenges ADD COLUMN time_generation uuid;
ALTER TABLE laslog.gateway_admission_decisions ADD COLUMN time_generation uuid;
-- Existing unstamped proofs intentionally cannot be reused. No connection/command/floor/closure/high-water is changed.
CREATE FUNCTION laslog.stamp_gateway_time_generation() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    SELECT generation INTO NEW.time_generation FROM laslog.gateway_time_generation WHERE singleton FOR SHARE;
    IF NEW.time_generation IS NULL THEN RAISE EXCEPTION 'Gateway time generation unavailable';END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER gateway_attempt_time_generation BEFORE INSERT ON laslog.gateway_login_attempts FOR EACH ROW EXECUTE FUNCTION laslog.stamp_gateway_time_generation();
CREATE TRIGGER gateway_challenge_time_generation BEFORE INSERT ON laslog.minecraft_binding_challenges FOR EACH ROW EXECUTE FUNCTION laslog.stamp_gateway_time_generation();
CREATE TRIGGER gateway_admission_time_generation BEFORE INSERT ON laslog.gateway_admission_decisions FOR EACH ROW EXECUTE FUNCTION laslog.stamp_gateway_time_generation();
