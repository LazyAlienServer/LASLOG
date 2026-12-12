-- Opaque subject ownership survives private connection retention. No credential/name/SSO subject
-- is copied and no FK may erase pending execution with domain/root details.
CREATE TABLE laslog.gateway_execution_subjects (
    connection_id uuid PRIMARY KEY,principal_id uuid NOT NULL
);
INSERT INTO laslog.gateway_execution_subjects
    SELECT DISTINCT x.connection_id,c.principal_id FROM laslog.gateway_execution_commands x
    JOIN laslog.gateway_game_connections c USING(connection_id) WHERE c.principal_id IS NOT NULL;
CREATE INDEX gateway_execution_subject_owner ON laslog.gateway_execution_subjects(principal_id,connection_id);
CREATE TRIGGER gateway_execution_subject_immutable BEFORE UPDATE OR DELETE ON laslog.gateway_execution_subjects FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE FUNCTION laslog.capture_gateway_execution_subject() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE principal uuid; BEGIN
    SELECT principal_id INTO principal FROM laslog.gateway_game_connections WHERE connection_id=NEW.connection_id;
    IF principal IS NULL THEN RAISE EXCEPTION 'Execution subject owner absent';END IF;
    INSERT INTO laslog.gateway_execution_subjects VALUES(NEW.connection_id,principal) ON CONFLICT(connection_id) DO NOTHING;
    IF NOT EXISTS(SELECT 1 FROM laslog.gateway_execution_subjects WHERE connection_id=NEW.connection_id AND principal_id=principal) THEN RAISE EXCEPTION 'Execution subject write absent/conflicting';END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER gateway_execution_subject_capture BEFORE INSERT ON laslog.gateway_execution_commands FOR EACH ROW EXECUTE FUNCTION laslog.capture_gateway_execution_subject();

-- Unknown historical owners cannot be reconstructed after detail purge. They stay visible in
-- an internal unattributed pending count;subject views fail unavailable instead of clean.
CREATE INDEX gateway_execution_target_status ON laslog.gateway_execution_commands(target_id,state);
