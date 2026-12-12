-- Minimal permanent physical-handle tombstones fence close-before-create and reconnects.
CREATE TABLE laslog.gateway_login_clock(singleton boolean PRIMARY KEY CHECK(singleton),high_water_at timestamptz NOT NULL);
INSERT INTO laslog.gateway_login_clock VALUES(true,'1970-01-01T00:00:00Z');
CREATE FUNCTION laslog.protect_gateway_login_clock() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF TG_OP='DELETE' OR NEW.high_water_at<OLD.high_water_at THEN RAISE EXCEPTION 'Gateway login clock cannot rewind'; END IF;RETURN NEW;
END $$;
CREATE TRIGGER gateway_login_clock_forward_only BEFORE UPDATE OR DELETE ON laslog.gateway_login_clock FOR EACH ROW EXECUTE FUNCTION laslog.protect_gateway_login_clock();
CREATE TABLE laslog.gateway_native_connections (
    gateway_id uuid NOT NULL REFERENCES laslog.gateway_service_principals(gateway_id),
    native_handle uuid NOT NULL,
    created_at timestamptz NOT NULL,
    ended_at timestamptz,
    end_reason varchar(64),
    PRIMARY KEY(gateway_id,native_handle),
    CHECK((ended_at IS NULL AND end_reason IS NULL) OR (ended_at IS NOT NULL AND end_reason IS NOT NULL))
);
CREATE TABLE laslog.gateway_login_attempts (
    attempt_id uuid PRIMARY KEY,
    gateway_id uuid NOT NULL,
    native_handle uuid NOT NULL,
    operation_id uuid NOT NULL,
    fingerprint char(64) NOT NULL,
    exact_name varchar(16) NOT NULL CHECK(exact_name~'^[A-Za-z0-9_]{1,16}$'),
    name_key varchar(16) NOT NULL,
    client_protocol integer NOT NULL CHECK(client_protocol>0),
    effective_protocol integer NOT NULL CHECK(effective_protocol>0),
    uuid_source varchar(16) NOT NULL CHECK(uuid_source IN('CLIENT','ABSENT')),
    declared_uuid uuid,
    state varchar(16) NOT NULL CHECK(state IN('ROUTING','DECIDED','ESTABLISHED','REGISTERED','ENDED')),
    routing_method varchar(16) NOT NULL CHECK(routing_method IN('UUID_HINT','LEGACY_NAME')),
    selected_mode varchar(16) CHECK(selected_mode IN('PREMIUM','OFFLINE')),
    expected_uuid uuid,
    decision_reason varchar(32),
    route_generation bigint,
    retry_window_id uuid,
    profile_evidence_id uuid,
    profile_uuid uuid,
    profile_status varchar(16),
    profile_expires_at timestamptz,
    issued_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL CHECK(expires_at>issued_at),
    UNIQUE(gateway_id,native_handle),UNIQUE(gateway_id,operation_id),
    FOREIGN KEY(gateway_id,native_handle) REFERENCES laslog.gateway_native_connections(gateway_id,native_handle),
    CHECK((uuid_source='CLIENT')=(declared_uuid IS NOT NULL)),
    CHECK((routing_method='UUID_HINT')=(uuid_source='CLIENT')),
    CHECK(name_key=lower(exact_name COLLATE "C")),
    CHECK(state IN('ROUTING','ENDED') OR (selected_mode IS NOT NULL AND decision_reason IS NOT NULL))
);
-- Non-personal operation tombstones survive the governed deletion of names/profiles/full attempts.
CREATE TABLE laslog.gateway_login_operations (
    gateway_id uuid NOT NULL REFERENCES laslog.gateway_service_principals(gateway_id),
    operation varchar(16) NOT NULL CHECK(operation IN('ATTEMPT','REGISTER')),
    operation_id uuid NOT NULL,
    native_handle uuid NOT NULL,
    resource_id uuid NOT NULL,
    PRIMARY KEY(gateway_id,operation,operation_id)
);
CREATE TRIGGER gateway_login_operation_nonreuse BEFORE UPDATE OR DELETE ON laslog.gateway_login_operations
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TABLE laslog.gateway_native_observations (
    observation_id uuid NOT NULL UNIQUE,
    gateway_id uuid NOT NULL,
    native_handle uuid NOT NULL,
    sequence bigint NOT NULL CHECK(sequence BETWEEN 1 AND 9007199254740991),
    kind varchar(16) NOT NULL CHECK(kind IN('RESULT','CLOSED')),
    outcome varchar(64) NOT NULL,
    mode varchar(16),
    profile_uuid uuid,
    exact_name varchar(16),
    close_cause varchar(64),
    received_at timestamptz NOT NULL,
    PRIMARY KEY(gateway_id,native_handle,sequence),UNIQUE(gateway_id,native_handle,kind),
    FOREIGN KEY(gateway_id,native_handle) REFERENCES laslog.gateway_native_connections(gateway_id,native_handle)
);
CREATE TABLE laslog.gateway_game_connections (
    connection_id uuid PRIMARY KEY,
    gateway_id uuid NOT NULL,
    native_handle uuid NOT NULL,
    attempt_id uuid NOT NULL UNIQUE REFERENCES laslog.gateway_login_attempts(attempt_id),
    operation_id uuid NOT NULL,
    fingerprint char(64) NOT NULL,
    mode varchar(16) NOT NULL CHECK(mode IN('PREMIUM','OFFLINE')),
    effective_uuid uuid NOT NULL,
    exact_name varchar(16) NOT NULL,
    confirmation_requirement varchar(32) NOT NULL CHECK(confirmation_requirement='BIND_IDENTITY'),
    state varchar(32) NOT NULL CHECK(state IN('AWAITING_CONFIRMATION','ENDED')),
    state_version bigint NOT NULL CHECK(state_version>=1),
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL CHECK(expires_at>created_at),
    ended_at timestamptz,
    UNIQUE(gateway_id,native_handle),UNIQUE(gateway_id,operation_id),
    FOREIGN KEY(gateway_id,native_handle) REFERENCES laslog.gateway_native_connections(gateway_id,native_handle),
    CHECK((state='ENDED')=(ended_at IS NOT NULL))
);
CREATE TABLE laslog.gateway_login_receipts (
    receipt_id uuid PRIMARY KEY,
    gateway_id uuid NOT NULL REFERENCES laslog.gateway_service_principals(gateway_id),
    operation varchar(16) NOT NULL CHECK(operation IN('OUTCOME','NATIVE_END','CONNECTION_END')),
    operation_id uuid NOT NULL,
    native_handle uuid NOT NULL,
    resource_id uuid,
    native_sequence bigint,
    fingerprint char(64),
    fingerprint_erased boolean NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL CHECK(expires_at=created_at+interval '24 hours'),
    UNIQUE(gateway_id,operation,operation_id),
    CHECK(fingerprint IS NOT NULL OR fingerprint_erased),CHECK(NOT fingerprint_erased OR fingerprint IS NULL)
);
CREATE TABLE laslog.minecraft_name_routes (
    name_key varchar(16) PRIMARY KEY CHECK(name_key~'^[a-z0-9_]{1,16}$'),
    selected_mode varchar(16) NOT NULL CHECK(selected_mode IN('PREMIUM','OFFLINE')),
    generation bigint NOT NULL CHECK(generation>=1)
);
CREATE TABLE laslog.minecraft_retry_windows (
    name_key varchar(16) PRIMARY KEY CHECK(name_key~'^[a-z0-9_]{1,16}$'),
    window_id uuid NOT NULL UNIQUE,
    opened_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL CHECK(expires_at=opened_at+interval '5 minutes')
);
-- No route/window writer, identity-link seed or confirmation/ALLOW path is installed in this slice.
CREATE FUNCTION laslog.protect_gateway_native_tombstone() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP='DELETE' OR OLD.ended_at IS NOT NULL OR NEW.gateway_id<>OLD.gateway_id OR NEW.native_handle<>OLD.native_handle
        OR NEW.created_at<>OLD.created_at OR NEW.ended_at IS NULL THEN RAISE EXCEPTION 'Native connection tombstone cannot revive'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER gateway_native_tombstone BEFORE UPDATE OR DELETE ON laslog.gateway_native_connections
    FOR EACH ROW EXECUTE FUNCTION laslog.protect_gateway_native_tombstone();
CREATE TRIGGER gateway_login_receipt_immutable BEFORE UPDATE OR DELETE ON laslog.gateway_login_receipts
    FOR EACH ROW WHEN(NOT laslog.business_text_change_allowed('gateway_login_receipts',to_jsonb(OLD))) EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TRIGGER gateway_login_receipt_flags BEFORE INSERT OR UPDATE OR DELETE ON laslog.gateway_login_receipts
    FOR EACH ROW EXECUTE FUNCTION laslog.protect_business_text_flags();
-- Fixed owner extension, preserving all existing V36/V37 erasure rules and tombstones.
ALTER FUNCTION laslog.business_text_catalogue() RENAME TO business_text_catalogue_v37;
CREATE FUNCTION laslog.business_text_catalogue() RETURNS TABLE(relation_name text,id_column text,field_name text,resource_kind text,public_field text,deadline_sql text,filter_sql text)
LANGUAGE sql IMMUTABLE AS $$ SELECT * FROM laslog.business_text_catalogue_v37() UNION ALL
    SELECT 'gateway_login_receipts','receipt_id','fingerprint','RECEIPT','fingerprint','t.expires_at','true' $$;
DO $$ DECLARE spec record; query text=''; BEGIN
    FOR spec IN SELECT * FROM laslog.business_text_catalogue() LOOP
        IF query<>'' THEN query=query||' UNION ALL '; END IF;
        query=query||format('SELECT %L::text relation_name,%L::text id_column,%L::text field_name,%L::text resource_kind,%L::text public_field,t.%I record_id,t.ctid::text row_token,(%s)::timestamptz expires_at,t.%I IS NOT NULL has_text,t.%I erased FROM laslog.%I t WHERE (%s) OR t.%I',
            spec.relation_name,spec.id_column,spec.field_name,spec.resource_kind,spec.public_field,spec.id_column,spec.deadline_sql,spec.field_name,spec.field_name||'_erased',spec.relation_name,spec.filter_sql,spec.field_name||'_erased');
    END LOOP;
    EXECUTE 'CREATE OR REPLACE VIEW laslog.business_text_fields AS '||query;
END $$;
CREATE INDEX gateway_attempt_expiry ON laslog.gateway_login_attempts(gateway_id,expires_at) WHERE state<>'ENDED';
CREATE INDEX gateway_connection_expiry ON laslog.gateway_game_connections(gateway_id,expires_at) WHERE state<>'ENDED';
CREATE TABLE laslog.gateway_private_purge_context (
    transaction_id bigint NOT NULL,gateway_id uuid NOT NULL,native_handle uuid NOT NULL,cutoff timestamptz NOT NULL,
    PRIMARY KEY(transaction_id,gateway_id,native_handle)
);
REVOKE ALL ON laslog.gateway_private_purge_context FROM PUBLIC;
CREATE FUNCTION laslog.protect_gateway_login_evidence() RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
BEGIN
    IF TG_OP='DELETE' THEN
        IF NOT EXISTS(SELECT 1 FROM laslog.gateway_private_purge_context c JOIN laslog.gateway_native_connections n USING(gateway_id,native_handle)
            WHERE c.transaction_id=txid_current() AND c.gateway_id=OLD.gateway_id AND c.native_handle=OLD.native_handle
                AND n.ended_at IS NOT NULL AND n.ended_at+interval '90 days'<=c.cutoff) THEN RAISE EXCEPTION 'Controlled ended-evidence retention required'; END IF;
        RETURN OLD;
    END IF;
    IF TG_TABLE_NAME='gateway_native_observations' THEN RAISE EXCEPTION 'Native observations are immutable'; END IF;
    IF TG_TABLE_NAME='gateway_game_connections' THEN
        IF OLD.state='ENDED' OR NEW.state<>'ENDED' OR NEW.state_version<>OLD.state_version+1 OR NEW.ended_at IS NULL
            OR (to_jsonb(OLD)-ARRAY['state','state_version','ended_at']) IS DISTINCT FROM (to_jsonb(NEW)-ARRAY['state','state_version','ended_at'])
            THEN RAISE EXCEPTION 'Pending connection cannot change identity or revive'; END IF;
    ELSE
        IF OLD.state='ENDED' OR NEW.expires_at>OLD.expires_at THEN RAISE EXCEPTION 'Login attempt cannot revive or extend'; END IF;
        IF OLD.state='ROUTING' AND NEW.state='DECIDED' THEN
            IF (to_jsonb(OLD)-ARRAY['state','selected_mode','expected_uuid','decision_reason','route_generation','retry_window_id','profile_evidence_id','profile_uuid','profile_status','profile_expires_at','expires_at'])
                IS DISTINCT FROM (to_jsonb(NEW)-ARRAY['state','selected_mode','expected_uuid','decision_reason','route_generation','retry_window_id','profile_evidence_id','profile_uuid','profile_status','profile_expires_at','expires_at']) THEN RAISE EXCEPTION 'Attempt hello is immutable'; END IF;
        ELSE
            IF NOT(NEW.state='ENDED' OR (OLD.state='DECIDED' AND NEW.state='ESTABLISHED') OR (OLD.state='ESTABLISHED' AND NEW.state='REGISTERED'))
                OR (to_jsonb(OLD)-'state') IS DISTINCT FROM (to_jsonb(NEW)-'state') THEN RAISE EXCEPTION 'Attempt evidence is immutable'; END IF;
        END IF;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER gateway_attempt_evidence BEFORE UPDATE OR DELETE ON laslog.gateway_login_attempts FOR EACH ROW EXECUTE FUNCTION laslog.protect_gateway_login_evidence();
CREATE TRIGGER gateway_observation_evidence BEFORE UPDATE OR DELETE ON laslog.gateway_native_observations FOR EACH ROW EXECUTE FUNCTION laslog.protect_gateway_login_evidence();
CREATE TRIGGER gateway_connection_evidence BEFORE UPDATE OR DELETE ON laslog.gateway_game_connections FOR EACH ROW EXECUTE FUNCTION laslog.protect_gateway_login_evidence();
CREATE FUNCTION laslog.purge_gateway_login_receipt_fingerprints(at_time timestamptz,batch integer) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE ids uuid[]; changed integer;
BEGIN
    IF batch<1 OR batch>100 OR at_time IS NULL THEN RAISE EXCEPTION 'Invalid gateway receipt batch'; END IF;
    PERFORM 1 FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;IF NOT FOUND THEN RAISE EXCEPTION 'Missing platform gate'; END IF;
    SELECT array_agg(receipt_id) INTO ids FROM(SELECT receipt_id FROM laslog.gateway_login_receipts WHERE expires_at<=at_time AND fingerprint IS NOT NULL ORDER BY receipt_id LIMIT batch FOR UPDATE SKIP LOCKED) selected;
    INSERT INTO laslog.business_text_context SELECT txid_current(),'gateway_login_receipts','fingerprint',id FROM unnest(ids) id;
    UPDATE laslog.gateway_login_receipts SET fingerprint=NULL,fingerprint_erased=true WHERE receipt_id=ANY(ids);
    GET DIAGNOSTICS changed=ROW_COUNT;IF changed<>COALESCE(cardinality(ids),0) THEN RAISE EXCEPTION 'Incomplete gateway receipt erasure'; END IF;
    DELETE FROM laslog.business_text_context WHERE transaction_id=txid_current() AND relation_name='gateway_login_receipts';RETURN changed;
END $$;
