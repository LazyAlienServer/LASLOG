CREATE TABLE laslog.minecraft_identity_links (
    link_id uuid PRIMARY KEY,mode varchar(16) NOT NULL CHECK(mode IN('PREMIUM','OFFLINE')),identity_uuid uuid NOT NULL,
    principal_id uuid NOT NULL REFERENCES laslog.platform_principals(principal_id),created_at timestamptz NOT NULL,ended_at timestamptz,
    state varchar(16) NOT NULL CHECK(state IN('ACTIVE','RELEASED')),
    CHECK((state='ACTIVE')=(ended_at IS NULL))
);
CREATE UNIQUE INDEX minecraft_one_current_owner ON laslog.minecraft_identity_links(mode,identity_uuid) WHERE state='ACTIVE';
ALTER TABLE laslog.gateway_game_connections DROP CONSTRAINT gateway_game_connections_confirmation_requirement_check;
ALTER TABLE laslog.gateway_game_connections ADD CHECK(confirmation_requirement IN('BIND_IDENTITY','CONFIRM_OFFLINE_CONNECTION','CONFIRM_LEGACY_ROUTE_OWNER','NONE'));
ALTER TABLE laslog.gateway_game_connections DROP CONSTRAINT gateway_game_connections_state_check;
ALTER TABLE laslog.gateway_game_connections ADD CHECK(state IN('AWAITING_CONFIRMATION','IDENTITY_CONFIRMED','ENDED'));
ALTER TABLE laslog.gateway_game_connections ADD COLUMN link_id uuid REFERENCES laslog.minecraft_identity_links(link_id),
    ADD COLUMN principal_id uuid REFERENCES laslog.platform_principals(principal_id),ADD COLUMN confirmed_at timestamptz,
    ADD COLUMN confirmed_route_generation bigint,ADD COLUMN confirmed_sso_epoch varchar(64);
ALTER TABLE laslog.gateway_game_connections ADD CHECK(state<>'IDENTITY_CONFIRMED' OR (link_id IS NOT NULL AND principal_id IS NOT NULL AND confirmed_at IS NOT NULL AND confirmed_sso_epoch IS NOT NULL));
CREATE TABLE laslog.minecraft_binding_challenges (
    challenge_id uuid PRIMARY KEY,gateway_id uuid NOT NULL REFERENCES laslog.gateway_service_principals(gateway_id),native_handle uuid NOT NULL,
    connection_id uuid NOT NULL REFERENCES laslog.gateway_game_connections(connection_id) ON DELETE CASCADE,
    operation_id uuid NOT NULL,replace_challenge_id uuid,purpose varchar(32) NOT NULL,mode varchar(16) NOT NULL,exact_name varchar(16) NOT NULL,
    created_at timestamptz NOT NULL,expires_at timestamptz NOT NULL CHECK(expires_at>created_at AND expires_at<=created_at+interval '5 minutes'),
    digest_key_id varchar(128),secret_digest char(64),state varchar(16) NOT NULL CHECK(state IN('PENDING','REPLACED','CONSUMED','ENDED')),
    consumed_by uuid,link_id uuid,result_kind varchar(32),consumed_at timestamptz,
    UNIQUE(gateway_id,operation_id),
    CHECK((state IN('PENDING','CONSUMED'))=(digest_key_id IS NOT NULL AND secret_digest IS NOT NULL)),
    CHECK(state<>'CONSUMED' OR (consumed_by IS NOT NULL AND link_id IS NOT NULL AND consumed_at IS NOT NULL AND result_kind IN('CREATED','EXISTING_OWNER_CONFIRMED')))
);
CREATE UNIQUE INDEX minecraft_one_pending_challenge ON laslog.minecraft_binding_challenges(connection_id) WHERE state='PENDING';
CREATE TABLE laslog.minecraft_challenge_operations(gateway_id uuid NOT NULL,operation_id uuid NOT NULL,connection_id uuid NOT NULL,challenge_id uuid NOT NULL,PRIMARY KEY(gateway_id,operation_id));
CREATE TRIGGER minecraft_challenge_operation_nonreuse BEFORE UPDATE OR DELETE ON laslog.minecraft_challenge_operations FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE INDEX minecraft_challenge_expiry ON laslog.minecraft_binding_challenges(expires_at) WHERE state='PENDING';
CREATE TABLE laslog.minecraft_challenge_confirmations (
    challenge_id uuid PRIMARY KEY REFERENCES laslog.minecraft_binding_challenges(challenge_id) ON DELETE CASCADE,
    principal_id uuid NOT NULL,login_id uuid NOT NULL,process_generation uuid NOT NULL,confirmed_at timestamptz NOT NULL
);
CREATE FUNCTION laslog.protect_minecraft_link() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF TG_OP='DELETE' OR OLD.state<>'ACTIVE' OR NEW.state<>'RELEASED' OR NEW.ended_at IS NULL
        OR (to_jsonb(OLD)-ARRAY['state','ended_at']) IS DISTINCT FROM (to_jsonb(NEW)-ARRAY['state','ended_at']) THEN RAISE EXCEPTION 'Minecraft link identity/owner cannot transfer'; END IF;RETURN NEW;
END $$;
CREATE TRIGGER minecraft_link_owner_immutable BEFORE UPDATE OR DELETE ON laslog.minecraft_identity_links FOR EACH ROW EXECUTE FUNCTION laslog.protect_minecraft_link();
CREATE FUNCTION laslog.protect_minecraft_challenge() RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$ BEGIN
    IF TG_OP='DELETE' THEN
        IF NOT EXISTS(SELECT 1 FROM laslog.gateway_private_purge_context c JOIN laslog.gateway_native_connections n USING(gateway_id,native_handle)
            WHERE c.transaction_id=txid_current() AND c.gateway_id=OLD.gateway_id AND c.native_handle=OLD.native_handle AND n.ended_at IS NOT NULL AND n.ended_at+interval '90 days'<=c.cutoff) THEN RAISE EXCEPTION 'Challenge history requires governed connection retention'; END IF;RETURN OLD;
    END IF;
    IF OLD.state NOT IN('PENDING','CONSUMED') OR (to_jsonb(OLD)-ARRAY['state','digest_key_id','secret_digest','consumed_by','link_id','result_kind','consumed_at']) IS DISTINCT FROM
        (to_jsonb(NEW)-ARRAY['state','digest_key_id','secret_digest','consumed_by','link_id','result_kind','consumed_at'])
        OR NOT((OLD.state='PENDING' AND NEW.state IN('REPLACED','CONSUMED','ENDED')) OR (OLD.state='CONSUMED' AND NEW.state='ENDED'))
        OR (NEW.state='CONSUMED' AND (NEW.digest_key_id IS DISTINCT FROM OLD.digest_key_id OR NEW.secret_digest IS DISTINCT FROM OLD.secret_digest))
        OR (OLD.state='CONSUMED' AND (NEW.consumed_by IS DISTINCT FROM OLD.consumed_by OR NEW.link_id IS DISTINCT FROM OLD.link_id OR NEW.result_kind IS DISTINCT FROM OLD.result_kind OR NEW.consumed_at IS DISTINCT FROM OLD.consumed_at))
        THEN RAISE EXCEPTION 'Challenge identity/expiry/consumption cannot be rewritten'; END IF;RETURN NEW;
END $$;
CREATE TRIGGER minecraft_challenge_lifecycle BEFORE UPDATE OR DELETE ON laslog.minecraft_binding_challenges FOR EACH ROW EXECUTE FUNCTION laslog.protect_minecraft_challenge();
-- Preserve V38 original attempt/evidence rules; add exactly one pending->confirmed transition.
ALTER FUNCTION laslog.protect_gateway_login_evidence() RENAME TO protect_gateway_login_evidence_v38;
CREATE FUNCTION laslog.protect_gateway_login_evidence() RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$ BEGIN
    IF TG_OP='DELETE' THEN
        IF NOT EXISTS(SELECT 1 FROM laslog.gateway_private_purge_context c JOIN laslog.gateway_native_connections n USING(gateway_id,native_handle)
            WHERE c.transaction_id=txid_current() AND c.gateway_id=OLD.gateway_id AND c.native_handle=OLD.native_handle AND n.ended_at IS NOT NULL AND n.ended_at+interval '90 days'<=c.cutoff)
            THEN RAISE EXCEPTION 'Controlled ended-evidence retention required'; END IF;RETURN OLD;
    END IF;
    IF TG_TABLE_NAME='gateway_native_observations' THEN RAISE EXCEPTION 'Native observations are immutable'; END IF;
    IF TG_TABLE_NAME='gateway_game_connections' THEN
        IF OLD.state='AWAITING_CONFIRMATION' AND NEW.state='IDENTITY_CONFIRMED' THEN
            IF NEW.state_version<>OLD.state_version+1 OR NEW.confirmed_at IS NULL OR NEW.link_id IS NULL OR NEW.principal_id IS NULL OR NEW.confirmed_sso_epoch IS NULL
                OR (to_jsonb(OLD)-ARRAY['state','state_version','link_id','principal_id','confirmed_at','confirmed_route_generation','confirmed_sso_epoch']) IS DISTINCT FROM (to_jsonb(NEW)-ARRAY['state','state_version','link_id','principal_id','confirmed_at','confirmed_route_generation','confirmed_sso_epoch'])
                THEN RAISE EXCEPTION 'Confirmation cannot change original connection identity'; END IF;
        ELSIF OLD.state IN('AWAITING_CONFIRMATION','IDENTITY_CONFIRMED') AND NEW.state='ENDED' THEN
            IF NEW.state_version<>OLD.state_version+1 OR NEW.ended_at IS NULL OR (to_jsonb(OLD)-ARRAY['state','state_version','ended_at']) IS DISTINCT FROM (to_jsonb(NEW)-ARRAY['state','state_version','ended_at']) THEN RAISE EXCEPTION 'Invalid connection end'; END IF;
        ELSE RAISE EXCEPTION 'Connection cannot revive or change identity'; END IF;
    ELSE
        IF OLD.state='ENDED' OR NEW.expires_at>OLD.expires_at THEN RAISE EXCEPTION 'Login attempt cannot revive or extend'; END IF;
        IF OLD.state='ROUTING' AND NEW.state='DECIDED' THEN
            IF (to_jsonb(OLD)-ARRAY['state','selected_mode','expected_uuid','decision_reason','route_generation','retry_window_id','profile_evidence_id','profile_uuid','profile_status','profile_expires_at','expires_at']) IS DISTINCT FROM (to_jsonb(NEW)-ARRAY['state','selected_mode','expected_uuid','decision_reason','route_generation','retry_window_id','profile_evidence_id','profile_uuid','profile_status','profile_expires_at','expires_at']) THEN RAISE EXCEPTION 'Attempt hello is immutable'; END IF;
        ELSE IF NOT(NEW.state='ENDED' OR (OLD.state='DECIDED' AND NEW.state='ESTABLISHED') OR (OLD.state='ESTABLISHED' AND NEW.state='REGISTERED')) OR (to_jsonb(OLD)-'state') IS DISTINCT FROM (to_jsonb(NEW)-'state') THEN RAISE EXCEPTION 'Attempt evidence is immutable'; END IF;END IF;
    END IF;RETURN NEW;
END $$;
DROP TRIGGER gateway_attempt_evidence ON laslog.gateway_login_attempts;
DROP TRIGGER gateway_observation_evidence ON laslog.gateway_native_observations;
DROP TRIGGER gateway_connection_evidence ON laslog.gateway_game_connections;
CREATE TRIGGER gateway_attempt_evidence BEFORE UPDATE OR DELETE ON laslog.gateway_login_attempts FOR EACH ROW EXECUTE FUNCTION laslog.protect_gateway_login_evidence();
CREATE TRIGGER gateway_observation_evidence BEFORE UPDATE OR DELETE ON laslog.gateway_native_observations FOR EACH ROW EXECUTE FUNCTION laslog.protect_gateway_login_evidence();
CREATE TRIGGER gateway_connection_evidence BEFORE UPDATE OR DELETE ON laslog.gateway_game_connections FOR EACH ROW EXECUTE FUNCTION laslog.protect_gateway_login_evidence();
CREATE FUNCTION laslog.end_minecraft_connection_challenges() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF NEW.state='ENDED' THEN UPDATE laslog.minecraft_binding_challenges SET state='ENDED',digest_key_id=NULL,secret_digest=NULL WHERE connection_id=NEW.connection_id AND state='PENDING';END IF;RETURN NEW;
END $$;
CREATE TRIGGER minecraft_challenges_follow_connection AFTER UPDATE ON laslog.gateway_game_connections FOR EACH ROW EXECUTE FUNCTION laslog.end_minecraft_connection_challenges();
-- Current ownership survives reversible restrictions; confirmed connections never survive known denial.
CREATE FUNCTION laslog.invalidate_minecraft_principal(p_issuer text,p_subject uuid,p_time timestamptz,p_release boolean) RETURNS void LANGUAGE plpgsql AS $$ BEGIN
    PERFORM singleton FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
    UPDATE laslog.gateway_game_connections c SET state='ENDED',state_version=state_version+1,ended_at=p_time FROM laslog.platform_principals p
        WHERE c.principal_id=p.principal_id AND p.issuer=p_issuer AND (p_subject IS NULL OR p.subject=p_subject) AND c.state='IDENTITY_CONFIRMED';
    IF p_release THEN UPDATE laslog.minecraft_identity_links l SET state='RELEASED',ended_at=p_time FROM laslog.platform_principals p WHERE l.principal_id=p.principal_id AND p.issuer=p_issuer AND p.subject=p_subject AND l.state='ACTIVE';END IF;
END $$;
CREATE FUNCTION laslog.minecraft_sso_restriction() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF NEW.security_effects_eligible AND NOT NEW.conflicted AND NEW.decision='DENIED' THEN PERFORM laslog.invalidate_minecraft_principal(NEW.issuer,NEW.subject,clock_timestamp(),NEW.reason='ACCOUNT_DELETED');END IF;RETURN NEW;
END $$;
CREATE TRIGGER minecraft_sso_restriction AFTER INSERT OR UPDATE ON laslog.observed_sso_access FOR EACH ROW EXECUTE FUNCTION laslog.minecraft_sso_restriction();
CREATE FUNCTION laslog.minecraft_epoch_restriction() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF OLD.current_epoch IS NOT NULL AND (NEW.generation IS DISTINCT FROM OLD.generation OR NEW.current_epoch IS DISTINCT FROM OLD.current_epoch OR (NEW.blocked AND NOT OLD.blocked)) THEN PERFORM laslog.invalidate_minecraft_principal(NEW.issuer,NULL,clock_timestamp(),false);END IF;RETURN NEW;
END $$;
CREATE TRIGGER minecraft_epoch_restriction AFTER UPDATE ON laslog.sso_access_epoch_barrier FOR EACH ROW EXECUTE FUNCTION laslog.minecraft_epoch_restriction();
CREATE FUNCTION laslog.minecraft_platform_restriction() RETURNS trigger LANGUAGE plpgsql AS $$ DECLARE p record;BEGIN
    IF NEW.suspended AND NOT OLD.suspended THEN SELECT issuer,subject INTO p FROM laslog.platform_principals WHERE principal_id=NEW.principal_id;PERFORM laslog.invalidate_minecraft_principal(p.issuer,p.subject,clock_timestamp(),false);END IF;RETURN NEW;
END $$;
CREATE TRIGGER minecraft_platform_restriction AFTER UPDATE ON laslog.platform_profiles FOR EACH ROW EXECUTE FUNCTION laslog.minecraft_platform_restriction();
