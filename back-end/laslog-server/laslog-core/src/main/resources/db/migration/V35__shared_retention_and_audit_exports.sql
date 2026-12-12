ALTER TABLE laslog.platform_notifications ADD COLUMN retention_anchor_at timestamptz;
ALTER TABLE laslog.platform_notifications ADD CONSTRAINT notification_retention_anchor CHECK(retention_anchor_at IS NULL OR retention_anchor_at>=created_at);
CREATE INDEX notification_retention_due ON laslog.platform_notifications(retention_anchor_at,notification_id) WHERE retention_anchor_at IS NOT NULL;
CREATE INDEX platform_audit_retention_due ON laslog.platform_audit_events(retain_until,event_id);
CREATE INDEX platform_audit_export_range ON laslog.platform_audit_events(occurred_at,event_id);
CREATE INDEX platform_audit_export_action ON laslog.platform_audit_events(action,occurred_at,event_id);
CREATE INDEX ended_login_retention_due ON laslog.local_login_sessions(ended_at,login_id) WHERE state='ENDED';
CREATE INDEX refresh_retention_due ON laslog.session_token_refresh_intents(resolved_at,attempt_id) WHERE state<>'PENDING';
CREATE TABLE laslog.audit_export_receipts (
    export_id uuid PRIMARY KEY,actor_issuer varchar(2048) NOT NULL,actor_subject uuid NOT NULL,
    from_at timestamptz NOT NULL,until_at timestamptz NOT NULL,action_filter varchar(48),
    reason varchar(512) NOT NULL CHECK(length(btrim(reason))>0),row_count integer NOT NULL CHECK(row_count BETWEEN 0 AND 1000),
    result_sha256 varchar(64) NOT NULL CHECK(result_sha256 ~ '^[0-9a-f]{64}$'),created_at timestamptz NOT NULL,retain_until timestamptz NOT NULL,
    CHECK(until_at>from_at AND until_at<=from_at+interval '744 hours'),CHECK(retain_until>created_at)
);
CREATE TABLE laslog.retention_progress (
    lane varchar(16) PRIMARY KEY CHECK(lane IN('SHARED','SECURITY')),
    completed_at timestamptz,deleted_count bigint NOT NULL DEFAULT 0 CHECK(deleted_count>=0),anchored_count bigint NOT NULL DEFAULT 0 CHECK(anchored_count>=0),
    last_failed_at timestamptz
);
INSERT INTO laslog.retention_progress(lane) VALUES('SHARED'),('SECURITY');
CREATE TABLE laslog.retention_purge_context(transaction_id bigint PRIMARY KEY,cutoff_at timestamptz NOT NULL);
REVOKE ALL ON laslog.retention_purge_context FROM PUBLIC;
CREATE FUNCTION laslog.retention_delete_allowed(row_data jsonb) RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
    SELECT EXISTS(SELECT 1 FROM laslog.retention_purge_context c WHERE c.transaction_id=txid_current() AND (row_data->>'retain_until')::timestamptz<=c.cutoff_at)
$$;
DROP TRIGGER platform_audit_append_only ON laslog.platform_audit_events;
CREATE TRIGGER platform_audit_append_only BEFORE UPDATE OR DELETE ON laslog.platform_audit_events FOR EACH ROW
    WHEN(NOT laslog.retention_delete_allowed(to_jsonb(OLD))) EXECUTE FUNCTION laslog.reject_platform_audit_change();
DROP TRIGGER platform_administrator_reasons_append_only ON laslog.platform_administrator_change_reasons;
CREATE TRIGGER platform_administrator_reasons_append_only BEFORE UPDATE OR DELETE ON laslog.platform_administrator_change_reasons FOR EACH ROW
    WHEN(NOT laslog.retention_delete_allowed(to_jsonb(OLD))) EXECUTE FUNCTION laslog.reject_platform_audit_change();
DROP TRIGGER platform_host_audit_append_only ON laslog.platform_host_security_audit;
CREATE TRIGGER platform_host_audit_append_only BEFORE UPDATE OR DELETE ON laslog.platform_host_security_audit FOR EACH ROW
    WHEN(NOT laslog.retention_delete_allowed(to_jsonb(OLD))) EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TRIGGER audit_export_receipts_append_only BEFORE UPDATE OR DELETE ON laslog.audit_export_receipts FOR EACH ROW
    WHEN(NOT laslog.retention_delete_allowed(to_jsonb(OLD))) EXECUTE FUNCTION laslog.reject_platform_audit_change();

CREATE FUNCTION laslog.purge_shared_history(at_time timestamptz,batch integer)
RETURNS TABLE(anchored integer,inbox_deleted integer,outbox_deleted integer,audits_deleted integer,reasons_deleted integer,host_deleted integer,exports_deleted integer)
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE ids uuid[]; pairs uuid[]; expected integer; affected integer; notice record;
BEGIN
    IF batch<1 OR batch>100 OR at_time IS NULL THEN RAISE EXCEPTION 'Invalid retention batch'; END IF;
    PERFORM 1 FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'Missing retention gate'; END IF;
    INSERT INTO laslog.retention_purge_context VALUES(txid_current(),at_time);
    anchored=0;inbox_deleted=0;outbox_deleted=0;audits_deleted=0;reasons_deleted=0;host_deleted=0;exports_deleted=0;
    SELECT array_agg(notification_id) INTO ids FROM(SELECT n.notification_id FROM laslog.platform_notifications n
        WHERE n.retention_anchor_at IS NULL AND n.created_at<=at_time
            AND NOT EXISTS(SELECT 1 FROM laslog.platform_notification_outbox o WHERE o.event_id=n.event_id AND o.recipient_id=n.recipient_id AND o.state='PENDING')
        ORDER BY n.notification_id LIMIT batch FOR UPDATE OF n SKIP LOCKED) candidates;
    UPDATE laslog.platform_notifications SET retention_anchor_at=at_time WHERE notification_id=ANY(ids);
    GET DIAGNOSTICS anchored=ROW_COUNT;IF anchored<>COALESCE(cardinality(ids),0) THEN RAISE EXCEPTION 'Incomplete legacy retention anchoring'; END IF;
    -- Existing custody is immutable: detach only a delivered outbox with an identical, anchored inbox.
    FOR notice IN SELECT o.event_id,o.recipient_id FROM laslog.platform_notification_outbox o
        JOIN laslog.platform_audit_events a USING(event_id)
        JOIN laslog.platform_notifications n USING(event_id,recipient_id)
        WHERE o.state='DELIVERED' AND n.kind=o.kind AND n.created_at=o.created_at AND n.retention_anchor_at IS NOT NULL AND a.retain_until<=at_time
        ORDER BY o.event_id,o.recipient_id LIMIT batch FOR UPDATE OF o SKIP LOCKED LOOP
        DELETE FROM laslog.platform_notification_outbox WHERE event_id=notice.event_id AND recipient_id=notice.recipient_id AND state='DELIVERED';
        GET DIAGNOSTICS affected=ROW_COUNT;IF affected<>1 THEN RAISE EXCEPTION 'Incomplete delivered outbox expiry'; END IF;outbox_deleted=outbox_deleted+1;
    END LOOP;
    FOR notice IN SELECT n.notification_id,n.event_id,n.recipient_id FROM laslog.platform_notifications n
        WHERE n.retention_anchor_at<=at_time-interval '2160 hours'
            AND NOT EXISTS(SELECT 1 FROM laslog.platform_notification_outbox o WHERE o.event_id=n.event_id AND o.recipient_id=n.recipient_id AND o.state='PENDING')
        ORDER BY n.retention_anchor_at,n.notification_id LIMIT batch FOR UPDATE OF n SKIP LOCKED LOOP
        SELECT count(*) INTO expected FROM laslog.platform_notification_outbox WHERE event_id=notice.event_id AND recipient_id=notice.recipient_id AND state='DELIVERED';
        DELETE FROM laslog.platform_notification_outbox WHERE event_id=notice.event_id AND recipient_id=notice.recipient_id AND state='DELIVERED';
        GET DIAGNOSTICS affected=ROW_COUNT;IF affected<>expected THEN RAISE EXCEPTION 'Incomplete inbox outbox expiry'; END IF;outbox_deleted=outbox_deleted+affected;
        DELETE FROM laslog.platform_notifications WHERE notification_id=notice.notification_id;
        GET DIAGNOSTICS affected=ROW_COUNT;IF affected<>1 THEN RAISE EXCEPTION 'Incomplete inbox expiry'; END IF;inbox_deleted=inbox_deleted+1;
    END LOOP;
    SELECT array_agg(event_id) INTO ids FROM(SELECT a.event_id FROM laslog.platform_audit_events a WHERE a.retain_until<=at_time
        AND NOT EXISTS(SELECT 1 FROM laslog.platform_notification_outbox o WHERE o.event_id=a.event_id)
        AND NOT EXISTS(SELECT 1 FROM laslog.server_deletion_requests r WHERE r.audit_id=a.event_id AND r.state='EXECUTING')
        ORDER BY a.retain_until,a.event_id LIMIT batch FOR UPDATE OF a SKIP LOCKED) candidates;
    DELETE FROM laslog.platform_audit_events WHERE event_id=ANY(ids);GET DIAGNOSTICS audits_deleted=ROW_COUNT;
    IF audits_deleted<>COALESCE(cardinality(ids),0) THEN RAISE EXCEPTION 'Incomplete audit expiry'; END IF;
    SELECT array_agg(event_id) INTO ids FROM(SELECT event_id FROM laslog.platform_administrator_change_reasons WHERE retain_until<=at_time ORDER BY retain_until,event_id LIMIT batch FOR UPDATE SKIP LOCKED) candidates;
    DELETE FROM laslog.platform_administrator_change_reasons WHERE event_id=ANY(ids);GET DIAGNOSTICS reasons_deleted=ROW_COUNT;
    IF reasons_deleted<>COALESCE(cardinality(ids),0) THEN RAISE EXCEPTION 'Incomplete administrator reason expiry'; END IF;
    SELECT array_agg(event_id) INTO ids FROM(SELECT h.event_id FROM laslog.platform_host_security_audit h WHERE h.retain_until<=at_time
        AND NOT EXISTS(SELECT 1 FROM laslog.platform_host_claims c WHERE c.claim_id=h.claim_id AND c.state<>'CLOSED' AND greatest(c.expires_at,c.recovery_expires_at)>at_time)
        ORDER BY h.retain_until,h.event_id LIMIT batch FOR UPDATE OF h SKIP LOCKED) candidates;
    DELETE FROM laslog.platform_host_security_audit WHERE event_id=ANY(ids);GET DIAGNOSTICS host_deleted=ROW_COUNT;
    IF host_deleted<>COALESCE(cardinality(ids),0) THEN RAISE EXCEPTION 'Incomplete host audit expiry'; END IF;
    SELECT array_agg(export_id) INTO ids FROM(SELECT export_id FROM laslog.audit_export_receipts WHERE retain_until<=at_time ORDER BY retain_until,export_id LIMIT batch FOR UPDATE SKIP LOCKED) candidates;
    DELETE FROM laslog.audit_export_receipts WHERE export_id=ANY(ids);GET DIAGNOSTICS exports_deleted=ROW_COUNT;
    IF exports_deleted<>COALESCE(cardinality(ids),0) THEN RAISE EXCEPTION 'Incomplete export evidence expiry'; END IF;
    DELETE FROM laslog.retention_purge_context WHERE transaction_id=txid_current();
    RETURN NEXT;
END $$;

CREATE FUNCTION laslog.purge_security_history(at_time timestamptz,batch integer)
RETURNS TABLE(refresh_deleted integer,refresh_receipts_deleted integer,sessions_deleted integer)
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE ids uuid[]; expected integer;
BEGIN
    IF batch<1 OR batch>100 OR at_time IS NULL THEN RAISE EXCEPTION 'Invalid security history batch'; END IF;
    PERFORM 1 FROM laslog.bff_process_generation WHERE singleton FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'Missing security maintenance marker'; END IF;
    SELECT array_agg(attempt_id) INTO ids FROM(SELECT i.attempt_id FROM laslog.session_token_refresh_intents i JOIN laslog.local_login_sessions s USING(login_id)
        WHERE s.state='ENDED' AND s.ended_at<=at_time-interval '2160 hours' AND s.process_generation IS DISTINCT FROM(SELECT generation FROM laslog.bff_process_generation WHERE singleton)
            AND i.state<>'PENDING' AND i.resolved_at<=at_time-interval '2160 hours'
            AND NOT EXISTS(SELECT 1 FROM laslog.session_refresh_result_receipts r WHERE r.attempt_id=i.attempt_id AND r.accepted_at>at_time-interval '2160 hours')
            AND NOT EXISTS(SELECT 1 FROM laslog.session_token_refresh_intents p WHERE p.login_id=s.login_id AND p.state='PENDING')
            AND NOT EXISTS(SELECT 1 FROM laslog.session_authorized_clients c WHERE c.login_id=s.login_id)
            AND NOT EXISTS(SELECT 1 FROM laslog.token_revocation_jobs j WHERE j.login_id=s.login_id)
            AND NOT EXISTS(SELECT 1 FROM laslog.local_password_reauthentication p WHERE p.login_id=s.login_id)
            AND NOT EXISTS(SELECT 1 FROM laslog.platform_host_claims h WHERE h.login_id=s.login_id AND h.state IN('BOUND','HOST_CONFIRMED','ACTIVATED'))
        ORDER BY i.resolved_at,i.attempt_id LIMIT batch FOR UPDATE OF i SKIP LOCKED) candidates;
    SELECT count(*) INTO expected FROM laslog.session_refresh_result_receipts WHERE attempt_id=ANY(ids);
    DELETE FROM laslog.session_refresh_result_receipts WHERE attempt_id=ANY(ids);GET DIAGNOSTICS refresh_receipts_deleted=ROW_COUNT;
    IF refresh_receipts_deleted<>expected THEN RAISE EXCEPTION 'Incomplete refresh receipt expiry'; END IF;
    DELETE FROM laslog.session_token_refresh_intents WHERE attempt_id=ANY(ids);GET DIAGNOSTICS refresh_deleted=ROW_COUNT;
    IF refresh_deleted<>COALESCE(cardinality(ids),0) THEN RAISE EXCEPTION 'Incomplete refresh history expiry'; END IF;
    SELECT array_agg(login_id) INTO ids FROM(SELECT s.login_id FROM laslog.local_login_sessions s
        WHERE s.state='ENDED' AND s.ended_at<=at_time-interval '2160 hours' AND s.process_generation IS DISTINCT FROM(SELECT generation FROM laslog.bff_process_generation WHERE singleton)
            AND NOT EXISTS(SELECT 1 FROM laslog.session_token_refresh_intents i WHERE i.login_id=s.login_id)
            AND NOT EXISTS(SELECT 1 FROM laslog.session_authorized_clients c WHERE c.login_id=s.login_id)
            AND NOT EXISTS(SELECT 1 FROM laslog.token_revocation_jobs j WHERE j.login_id=s.login_id)
            AND NOT EXISTS(SELECT 1 FROM laslog.local_password_reauthentication p WHERE p.login_id=s.login_id)
            AND NOT EXISTS(SELECT 1 FROM laslog.platform_host_claims h WHERE h.login_id=s.login_id AND h.state IN('BOUND','HOST_CONFIRMED','ACTIVATED'))
        ORDER BY s.ended_at,s.login_id LIMIT batch FOR UPDATE OF s SKIP LOCKED) candidates;
    DELETE FROM laslog.local_login_sessions WHERE login_id=ANY(ids);GET DIAGNOSTICS sessions_deleted=ROW_COUNT;
    IF sessions_deleted<>COALESCE(cardinality(ids),0) THEN RAISE EXCEPTION 'Incomplete login history expiry'; END IF;
    RETURN NEXT;
END $$;
COMMENT ON COLUMN laslog.platform_notifications.retention_anchor_at IS 'Known new delivery time or conservative first governed observation for legacy inboxes, never fabricated historical delivery evidence.';
