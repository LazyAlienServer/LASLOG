-- Minimal execution heads/commands intentionally retain opaque non-reuse references across detail/root purge.
-- No IP/name/credential/free-form text is stored here; no FK may turn cleanup into an enforcement ACK.
CREATE TABLE laslog.gateway_execution_heads (
    connection_id uuid PRIMARY KEY,gateway_id uuid NOT NULL,native_handle uuid NOT NULL,revision bigint NOT NULL CHECK(revision>=0)
);
CREATE FUNCTION laslog.protect_gateway_execution_head() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Execution floor cannot disappear';END IF;
    IF NEW.revision<>OLD.revision+1 OR (NEW.connection_id,NEW.gateway_id,NEW.native_handle) IS DISTINCT FROM (OLD.connection_id,OLD.gateway_id,OLD.native_handle) THEN RAISE EXCEPTION 'Execution head identity/monotonicity required';END IF;RETURN NEW;
END $$;
CREATE TRIGGER gateway_execution_head_monotonic BEFORE UPDATE OR DELETE ON laslog.gateway_execution_heads FOR EACH ROW EXECUTE FUNCTION laslog.protect_gateway_execution_head();
CREATE TABLE laslog.gateway_execution_commands (
    command_id uuid PRIMARY KEY,command_order bigint GENERATED ALWAYS AS IDENTITY UNIQUE,
    gateway_id uuid NOT NULL,connection_id uuid NOT NULL,native_handle uuid NOT NULL,target_id uuid,
    execution_version bigint NOT NULL CHECK(execution_version>0),action varchar(24) NOT NULL CHECK(action IN('FENCE_TARGET','END_CONNECTION')),
    reason_code varchar(64) NOT NULL,source_type varchar(24) NOT NULL,source_id uuid NOT NULL,event_transaction bigint NOT NULL DEFAULT txid_current(),created_at timestamptz NOT NULL,
    state varchar(8) NOT NULL CHECK(state IN('PENDING','APPLIED')),outcome varchar(24),applied_at timestamptz,
    ack_active_target uuid,ack_active_version bigint,
    CHECK((target_id IS NULL)=(action='END_CONNECTION')),
    CHECK((ack_active_target IS NULL)=(ack_active_version IS NULL)),CHECK(ack_active_version IS NULL OR ack_active_version>=0),
    CHECK((state='PENDING' AND outcome IS NULL AND applied_at IS NULL) OR (state='APPLIED' AND outcome IN('FENCED','PHYSICAL_CLOSED','NATIVE_CLOSED') AND applied_at>=created_at)),
    UNIQUE NULLS NOT DISTINCT(connection_id,target_id,source_type,source_id,event_transaction)
);
CREATE INDEX gateway_execution_pending ON laslog.gateway_execution_commands(gateway_id,command_order) WHERE state='PENDING';
CREATE INDEX gateway_execution_source ON laslog.gateway_execution_commands(source_type,source_id,state);
CREATE TABLE laslog.gateway_execution_ack_context(transaction_id bigint NOT NULL,command_id uuid NOT NULL,outcome varchar(24) NOT NULL,PRIMARY KEY(transaction_id,command_id));
REVOKE ALL ON laslog.gateway_execution_ack_context FROM PUBLIC;
CREATE FUNCTION laslog.protect_gateway_execution_command() RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$ BEGIN
    IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Execution tombstone cannot be erased';END IF;
    IF OLD.state<>'PENDING' OR NEW.state<>'APPLIED' OR NEW.applied_at IS NULL
        OR (to_jsonb(OLD)-ARRAY['state','outcome','applied_at','ack_active_target','ack_active_version']) IS DISTINCT FROM (to_jsonb(NEW)-ARRAY['state','outcome','applied_at','ack_active_target','ack_active_version'])
        OR NOT EXISTS(SELECT 1 FROM laslog.gateway_execution_ack_context x WHERE x.transaction_id=txid_current() AND x.command_id=OLD.command_id AND x.outcome=NEW.outcome) THEN RAISE EXCEPTION 'Execution completion requires owning receipt context';END IF;RETURN NEW;
END $$;
CREATE TRIGGER gateway_execution_command_immutable BEFORE UPDATE OR DELETE ON laslog.gateway_execution_commands FOR EACH ROW EXECUTE FUNCTION laslog.protect_gateway_execution_command();

CREATE FUNCTION laslog.queue_gateway_execution(connection uuid,target uuid,reason text,cause_type text,cause_id uuid) RETURNS bigint LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE c laslog.gateway_game_connections%ROWTYPE; floor bigint; existing bigint; affected integer; command uuid=uuidv7(); BEGIN
    -- Domain owners already hold the platform gate. Native endings hold its shared mode:
    -- never upgrade that lock here. Serialize with admission on the exact native owner instead.
    SELECT * INTO c FROM laslog.gateway_game_connections WHERE connection_id=connection;
    IF NOT FOUND THEN RAISE EXCEPTION 'Execution connection owner absent';END IF;
    PERFORM 1 FROM laslog.gateway_native_connections n WHERE n.gateway_id=c.gateway_id AND n.native_handle=c.native_handle FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'Execution native owner absent';END IF;
    SELECT execution_version INTO existing FROM laslog.gateway_execution_commands WHERE connection_id=connection AND target_id IS NOT DISTINCT FROM target AND source_type=cause_type AND source_id=cause_id AND event_transaction=txid_current();
    IF FOUND THEN RETURN existing;END IF;
    INSERT INTO laslog.gateway_execution_heads VALUES(c.connection_id,c.gateway_id,c.native_handle,1)
        ON CONFLICT(connection_id) DO UPDATE SET revision=laslog.gateway_execution_heads.revision+1 RETURNING revision INTO floor;
    IF floor IS NULL THEN RAISE EXCEPTION 'Execution floor write missing';END IF;
    INSERT INTO laslog.gateway_execution_commands(command_id,gateway_id,connection_id,native_handle,target_id,execution_version,action,reason_code,source_type,source_id,created_at,state)
        VALUES(command,c.gateway_id,c.connection_id,c.native_handle,target,floor,CASE WHEN target IS NULL THEN 'END_CONNECTION' ELSE 'FENCE_TARGET' END,reason,cause_type,cause_id,clock_timestamp(),'PENDING');
    GET DIAGNOSTICS affected=ROW_COUNT;IF affected<>1 THEN RAISE EXCEPTION 'Execution command write missing';END IF;
    IF EXISTS(SELECT 1 FROM laslog.gateway_native_observations WHERE gateway_id=c.gateway_id AND native_handle=c.native_handle AND kind='CLOSED') THEN
        PERFORM laslog.complete_gateway_execution(c.gateway_id,command,'NATIVE_CLOSED',NULL,NULL);
    END IF;
    RETURN floor;
END $$;
CREATE FUNCTION laslog.gateway_current_support(principal uuid,target uuid,at_time timestamptz) RETURNS boolean LANGUAGE sql STABLE AS $$
    SELECT EXISTS(SELECT 1 FROM laslog.whitelist_entitlements e JOIN laslog.platform_profiles p USING(principal_id)
        WHERE e.principal_id=principal AND e.server_id=target AND e.state='ACTIVE' AND e.created_at<=at_time AND (e.expires_at IS NULL OR e.expires_at>at_time)
        AND ((e.eligibility='MEMBER' AND p.member) OR (e.eligibility='VISITOR' AND EXISTS(SELECT 1 FROM laslog.visitor_access_assignments a WHERE a.principal_id=principal AND a.scope_id=target AND a.scope_type='SERVER' AND a.capability='server.access.qualify' AND a.state='ACTIVE' AND a.created_at<=at_time AND (a.expires_at IS NULL OR a.expires_at>at_time)))))
$$;
CREATE FUNCTION laslog.queue_gateway_target(principal uuid,target uuid,reason text,cause_type text,cause_id uuid) RETURNS integer LANGUAGE plpgsql AS $$
DECLARE row record; total integer=0; BEGIN
    FOR row IN SELECT c.connection_id FROM laslog.gateway_game_connections c WHERE c.principal_id=principal AND c.state='IDENTITY_CONFIRMED'
        AND EXISTS(SELECT 1 FROM laslog.gateway_admission_decisions d WHERE d.connection_id=c.connection_id AND d.server_id=target AND d.decision='ALLOW') ORDER BY c.connection_id LOOP
        PERFORM laslog.queue_gateway_execution(row.connection_id,target,reason,cause_type,cause_id);total=total+1;
    END LOOP;RETURN total;
END $$;
CREATE FUNCTION laslog.gateway_entitlement_reduction() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF OLD.state='ACTIVE' AND NEW.state<>'ACTIVE' AND NOT laslog.gateway_current_support(NEW.principal_id,NEW.server_id,NEW.ended_at) THEN
        PERFORM laslog.queue_gateway_target(NEW.principal_id,NEW.server_id,'WHITELIST_ACCESS_ENDED','ENTITLEMENT',NEW.entitlement_id);
    END IF;RETURN NEW;
END $$;
CREATE TRIGGER gateway_entitlement_reduction AFTER UPDATE ON laslog.whitelist_entitlements FOR EACH ROW EXECUTE FUNCTION laslog.gateway_entitlement_reduction();
CREATE FUNCTION laslog.gateway_visitor_reduction() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF OLD.capability='server.access.qualify' AND OLD.state='ACTIVE' AND NEW.state<>'ACTIVE' AND NOT laslog.gateway_current_support(NEW.principal_id,NEW.scope_id,NEW.ended_at) THEN
        PERFORM laslog.queue_gateway_target(NEW.principal_id,NEW.scope_id,'VISITOR_ACCESS_ENDED','VISITOR_ASSIGNMENT',NEW.assignment_id);
    END IF;RETURN NEW;
END $$;
CREATE TRIGGER gateway_visitor_reduction AFTER UPDATE ON laslog.visitor_access_assignments FOR EACH ROW EXECUTE FUNCTION laslog.gateway_visitor_reduction();
CREATE FUNCTION laslog.gateway_membership_reduction() RETURNS trigger LANGUAGE plpgsql AS $$ DECLARE row record; BEGIN
    IF OLD.member AND NOT NEW.member THEN FOR row IN SELECT DISTINCT server_id FROM laslog.whitelist_entitlements WHERE principal_id=NEW.principal_id LOOP
        IF NOT laslog.gateway_current_support(NEW.principal_id,row.server_id,clock_timestamp()) THEN PERFORM laslog.queue_gateway_target(NEW.principal_id,row.server_id,'MEMBERSHIP_SUPPORT_ENDED','PROFILE',NEW.principal_id);END IF;
    END LOOP;END IF;RETURN NEW;
END $$;
CREATE TRIGGER gateway_membership_reduction AFTER UPDATE OF member ON laslog.platform_profiles FOR EACH ROW EXECUTE FUNCTION laslog.gateway_membership_reduction();
CREATE FUNCTION laslog.gateway_ban_reduction() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF NEW.state='ACTIVE' THEN PERFORM laslog.queue_gateway_target(NEW.principal_id,NEW.server_id,'SERVER_BANNED','BAN',NEW.ban_id);END IF;RETURN NEW;
END $$;
CREATE TRIGGER gateway_ban_reduction AFTER INSERT ON laslog.server_bans FOR EACH ROW EXECUTE FUNCTION laslog.gateway_ban_reduction();
CREATE FUNCTION laslog.gateway_scope_reduction() RETURNS trigger LANGUAGE plpgsql AS $$ DECLARE row record; BEGIN
    FOR row IN SELECT DISTINCT c.connection_id FROM laslog.gateway_game_connections c JOIN laslog.gateway_admission_decisions d USING(connection_id)
        WHERE c.gateway_id=OLD.gateway_id AND c.state='IDENTITY_CONFIRMED' AND d.server_id=OLD.server_id AND d.decision='ALLOW' LOOP
        PERFORM laslog.queue_gateway_execution(row.connection_id,OLD.server_id,'GATEWAY_SCOPE_ENDED','GATEWAY_SCOPE',OLD.server_id);
    END LOOP;RETURN OLD;
END $$;
CREATE TRIGGER gateway_scope_execution BEFORE DELETE ON laslog.gateway_server_scopes FOR EACH ROW EXECUTE FUNCTION laslog.gateway_scope_reduction();
CREATE FUNCTION laslog.gateway_server_reduction() RETURNS trigger LANGUAGE plpgsql AS $$ DECLARE row record; BEGIN
    IF OLD.state='ACTIVE' AND NEW.state<>'ACTIVE' THEN FOR row IN SELECT DISTINCT c.principal_id FROM laslog.gateway_game_connections c JOIN laslog.gateway_admission_decisions d USING(connection_id) WHERE c.state='IDENTITY_CONFIRMED' AND d.server_id=NEW.server_id AND d.decision='ALLOW' LOOP
        PERFORM laslog.queue_gateway_target(row.principal_id,NEW.server_id,'SERVER_INACTIVE','SERVER',NEW.server_id);
    END LOOP;END IF;RETURN NEW;
END $$;
CREATE TRIGGER gateway_server_reduction AFTER UPDATE OF state ON laslog.managed_servers FOR EACH ROW EXECUTE FUNCTION laslog.gateway_server_reduction();
CREATE FUNCTION laslog.gateway_link_reduction() RETURNS trigger LANGUAGE plpgsql AS $$ DECLARE row record; BEGIN
    IF OLD.state='ACTIVE' AND NEW.state='RELEASED' THEN FOR row IN SELECT connection_id FROM laslog.gateway_game_connections WHERE link_id=NEW.link_id AND state='IDENTITY_CONFIRMED' LOOP
        PERFORM laslog.queue_gateway_execution(row.connection_id,NULL,'IDENTITY_LINK_ENDED','LINK',NEW.link_id);
    END LOOP;END IF;RETURN NEW;
END $$;
CREATE TRIGGER gateway_link_execution AFTER UPDATE ON laslog.minecraft_identity_links FOR EACH ROW EXECUTE FUNCTION laslog.gateway_link_reduction();
CREATE FUNCTION laslog.gateway_connection_reduction() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF OLD.state='IDENTITY_CONFIRMED' AND NEW.state='ENDED' AND NOT EXISTS(SELECT 1 FROM laslog.gateway_native_connections n WHERE n.gateway_id=NEW.gateway_id AND n.native_handle=NEW.native_handle AND n.ended_at IS NOT NULL AND n.end_reason='NATIVE_CHANNEL_CLOSED') THEN
        PERFORM laslog.queue_gateway_execution(NEW.connection_id,NULL,'SERVER_CONNECTION_ENDED','CONNECTION',NEW.connection_id);
    END IF;RETURN NEW;
END $$;
CREATE TRIGGER gateway_connection_execution AFTER UPDATE ON laslog.gateway_game_connections FOR EACH ROW EXECUTE FUNCTION laslog.gateway_connection_reduction();

-- The root owner deletes decision details before scopes;capture the reduction while the ALLOW still exists.
CREATE FUNCTION laslog.gateway_root_reduction() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF OLD.decision='ALLOW' AND EXISTS(SELECT 1 FROM laslog.server_purge_context WHERE transaction_id=txid_current() AND server_id=OLD.server_id)
        AND EXISTS(SELECT 1 FROM laslog.gateway_game_connections WHERE connection_id=OLD.connection_id AND state='IDENTITY_CONFIRMED') THEN
        PERFORM laslog.queue_gateway_execution(OLD.connection_id,OLD.server_id,'SERVER_DELETED','SERVER_PURGE',OLD.server_id);
    END IF;RETURN OLD;
END $$;
CREATE TRIGGER gateway_root_execution BEFORE DELETE ON laslog.gateway_admission_decisions FOR EACH ROW EXECUTE FUNCTION laslog.gateway_root_reduction();

ALTER TABLE laslog.gateway_admission_decisions ADD COLUMN execution_version bigint NOT NULL DEFAULT 0 CHECK(execution_version>=0);

CREATE FUNCTION laslog.complete_gateway_execution(gateway uuid,command uuid,ack_outcome text,active_target uuid,active_version bigint) RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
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
        IF NOT EXISTS(SELECT 1 FROM laslog.gateway_native_observations o WHERE o.gateway_id=row.gateway_id AND o.native_handle=row.native_handle AND o.kind='CLOSED')
            AND NOT EXISTS(SELECT 1 FROM laslog.gateway_native_connections n WHERE n.gateway_id=row.gateway_id AND n.native_handle=row.native_handle AND n.ended_at IS NOT NULL AND n.end_reason='NATIVE_CHANNEL_CLOSED') THEN RAISE EXCEPTION 'Physical close evidence absent';END IF;
    ELSE RAISE EXCEPTION 'Invalid execution outcome';END IF;
    INSERT INTO laslog.gateway_execution_ack_context VALUES(txid_current(),command,ack_outcome);
    UPDATE laslog.gateway_execution_commands SET state='APPLIED',outcome=ack_outcome,applied_at=clock_timestamp(),ack_active_target=active_target,ack_active_version=active_version WHERE command_id=command AND state='PENDING';
    GET DIAGNOSTICS affected=ROW_COUNT;IF affected<>1 THEN RAISE EXCEPTION 'Execution receipt write missing';END IF;
    DELETE FROM laslog.gateway_execution_ack_context WHERE transaction_id=txid_current() AND command_id=command;RETURN true;
END $$;

-- Accepted physical evidence settles pending commands before private 90-day detail retention can
-- erase observations. A database/security/expiry END by itself never enters this path.
CREATE FUNCTION laslog.gateway_execution_physical_closure() RETURNS trigger LANGUAGE plpgsql AS $$ DECLARE row record; BEGIN
    FOR row IN SELECT command_id FROM laslog.gateway_execution_commands WHERE gateway_id=NEW.gateway_id AND native_handle=NEW.native_handle AND state='PENDING' ORDER BY command_order FOR UPDATE LOOP
        PERFORM laslog.complete_gateway_execution(NEW.gateway_id,row.command_id,'NATIVE_CLOSED',NULL,NULL);
    END LOOP;RETURN NEW;
END $$;
CREATE TRIGGER gateway_execution_closed_fact AFTER INSERT ON laslog.gateway_native_observations FOR EACH ROW WHEN(NEW.kind='CLOSED') EXECUTE FUNCTION laslog.gateway_execution_physical_closure();
CREATE TRIGGER gateway_execution_closed_signal AFTER UPDATE ON laslog.gateway_native_connections FOR EACH ROW WHEN(OLD.ended_at IS NULL AND NEW.ended_at IS NOT NULL AND NEW.end_reason='NATIVE_CHANNEL_CLOSED') EXECUTE FUNCTION laslog.gateway_execution_physical_closure();
