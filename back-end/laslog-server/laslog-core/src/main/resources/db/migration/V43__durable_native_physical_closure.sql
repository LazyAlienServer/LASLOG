-- Exact accepted physical evidence is independent of business END and expiring operation details.
CREATE TABLE laslog.gateway_physical_closures (
    gateway_id uuid NOT NULL,native_handle uuid NOT NULL,accepted_at timestamptz NOT NULL,
    PRIMARY KEY(gateway_id,native_handle)
);
INSERT INTO laslog.gateway_physical_closures
    SELECT gateway_id,native_handle,min(received_at) FROM laslog.gateway_native_observations WHERE kind='CLOSED' GROUP BY gateway_id,native_handle;
-- Do not promote legacy end_reason alone:before V43 a business-end request could carry
-- NATIVE_CHANNEL_CLOSED without independent physical evidence. Only retained CLOSED is backfilled.
CREATE TRIGGER gateway_physical_closure_immutable BEFORE UPDATE OR DELETE ON laslog.gateway_physical_closures FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();

CREATE OR REPLACE FUNCTION laslog.complete_gateway_execution(gateway uuid,command uuid,ack_outcome text,active_target uuid,active_version bigint) RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE row laslog.gateway_execution_commands%ROWTYPE; affected integer; BEGIN
    SELECT * INTO row FROM laslog.gateway_execution_commands WHERE command_id=command AND gateway_id=gateway FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'Execution command owner absent';END IF;
    IF row.state='APPLIED' THEN
        IF row.outcome<>'NATIVE_CLOSED' AND (row.outcome,row.ack_active_target,row.ack_active_version) IS DISTINCT FROM (ack_outcome,active_target,active_version) THEN RAISE EXCEPTION 'Conflicting execution replay';END IF;
        RETURN true;
    END IF;
    IF ack_outcome='FENCED' THEN
        IF row.action<>'FENCE_TARGET' OR (active_target IS NULL)<>(active_version IS NULL) OR active_version<0 OR (active_target=row.target_id AND (active_version IS NULL OR active_version<row.execution_version)) THEN RAISE EXCEPTION 'Old target still active';END IF;
    ELSIF ack_outcome IN('PHYSICAL_CLOSED','NATIVE_CLOSED') THEN
        IF active_target IS NOT NULL OR active_version IS NOT NULL THEN RAISE EXCEPTION 'Closed owner cannot report active target';END IF;
        IF NOT EXISTS(SELECT 1 FROM laslog.gateway_physical_closures p WHERE p.gateway_id=row.gateway_id AND p.native_handle=row.native_handle) THEN RAISE EXCEPTION 'Physical close evidence absent';END IF;
    ELSE RAISE EXCEPTION 'Invalid execution outcome';END IF;
    INSERT INTO laslog.gateway_execution_ack_context VALUES(txid_current(),command,ack_outcome);
    UPDATE laslog.gateway_execution_commands SET state='APPLIED',outcome=ack_outcome,applied_at=clock_timestamp(),ack_active_target=active_target,ack_active_version=active_version WHERE command_id=command AND state='PENDING';
    GET DIAGNOSTICS affected=ROW_COUNT;IF affected<>1 THEN RAISE EXCEPTION 'Execution receipt write missing';END IF;
    DELETE FROM laslog.gateway_execution_ack_context WHERE transaction_id=txid_current() AND command_id=command;RETURN true;
END $$;
CREATE TRIGGER gateway_physical_closure_execution AFTER INSERT ON laslog.gateway_physical_closures FOR EACH ROW EXECUTE FUNCTION laslog.gateway_execution_physical_closure();
CREATE FUNCTION laslog.capture_gateway_physical_fact() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    INSERT INTO laslog.gateway_physical_closures VALUES(NEW.gateway_id,NEW.native_handle,NEW.received_at) ON CONFLICT DO NOTHING;
    IF NOT EXISTS(SELECT 1 FROM laslog.gateway_physical_closures WHERE gateway_id=NEW.gateway_id AND native_handle=NEW.native_handle) THEN RAISE EXCEPTION 'Physical evidence write absent';END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER gateway_physical_closed_fact AFTER INSERT ON laslog.gateway_native_observations FOR EACH ROW WHEN(NEW.kind='CLOSED') EXECUTE FUNCTION laslog.capture_gateway_physical_fact();
-- Independent endpoint writes the physical ledger before ending rows. Old reason-only triggers
-- cannot constitute evidence;retained CLOSED observations now reconcile via the ledger trigger.
DROP TRIGGER gateway_execution_closed_signal ON laslog.gateway_native_connections;
DROP TRIGGER gateway_execution_closed_fact ON laslog.gateway_native_observations;
