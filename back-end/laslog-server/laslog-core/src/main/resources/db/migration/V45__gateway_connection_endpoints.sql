-- Discovery belongs to the authenticated gateway; business identity belongs to an explicit human binding.
CREATE TABLE laslog.gateway_endpoint_inventories (
    gateway_id uuid PRIMARY KEY REFERENCES laslog.gateway_service_principals(gateway_id),
    revision bigint NOT NULL CHECK(revision>=0), updated_at timestamptz NOT NULL
);
CREATE TABLE laslog.gateway_endpoints (
    endpoint_id uuid PRIMARY KEY, gateway_id uuid NOT NULL REFERENCES laslog.gateway_service_principals(gateway_id),
    server_name varchar(64) NOT NULL CHECK(server_name ~ '^[A-Za-z0-9_-]{1,64}$'),
    address varchar(255) NOT NULL CHECK(address ~ '^[A-Za-z0-9._:%-]{1,255}$'), port integer NOT NULL CHECK(port BETWEEN 1 AND 65535),
    present boolean NOT NULL, revision bigint NOT NULL CHECK(revision>=0),
    bound_server uuid, updated_at timestamptz NOT NULL,
    UNIQUE(gateway_id,server_name),UNIQUE(gateway_id,endpoint_id)
);
CREATE INDEX gateway_endpoint_business_binding ON laslog.gateway_endpoints(bound_server) WHERE bound_server IS NOT NULL;
CREATE TABLE laslog.gateway_endpoint_binding_changes (
    event_id uuid PRIMARY KEY,endpoint_id uuid NOT NULL,gateway_id uuid NOT NULL,actor_id uuid NOT NULL,
    previous_target uuid,next_target uuid,endpoint_revision bigint NOT NULL CHECK(endpoint_revision>0),changed_at timestamptz NOT NULL
);
CREATE TRIGGER gateway_endpoint_binding_history BEFORE UPDATE OR DELETE ON laslog.gateway_endpoint_binding_changes
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TABLE laslog.gateway_endpoint_admission_keys (
    gateway_id uuid NOT NULL,transfer_id uuid NOT NULL,endpoint_id uuid NOT NULL,endpoint_revision bigint NOT NULL,
    server_name varchar(64) NOT NULL,PRIMARY KEY(gateway_id,transfer_id)
);
CREATE FUNCTION laslog.protect_gateway_endpoint() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Endpoint identity cannot be reused';END IF;
    IF (NEW.endpoint_id,NEW.gateway_id,NEW.server_name) IS DISTINCT FROM (OLD.endpoint_id,OLD.gateway_id,OLD.server_name)
        OR NEW.revision<>OLD.revision+1 OR NEW.updated_at<OLD.updated_at THEN RAISE EXCEPTION 'Endpoint identity and monotonic revision required';END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER gateway_endpoint_identity BEFORE UPDATE OR DELETE ON laslog.gateway_endpoints FOR EACH ROW EXECUTE FUNCTION laslog.protect_gateway_endpoint();
CREATE FUNCTION laslog.protect_gateway_endpoint_admission() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF NOT EXISTS(SELECT 1 FROM laslog.gateway_endpoints e JOIN laslog.gateway_admission_operation_keys k ON k.gateway_id=e.gateway_id
        WHERE e.gateway_id=NEW.gateway_id AND e.endpoint_id=NEW.endpoint_id AND e.server_name=NEW.server_name AND e.revision=NEW.endpoint_revision
        AND e.present AND e.bound_server=k.target_id AND k.transfer_id=NEW.transfer_id) THEN RAISE EXCEPTION 'Admission endpoint must match current binding and owning operation';END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER gateway_endpoint_admission_owner BEFORE INSERT ON laslog.gateway_endpoint_admission_keys FOR EACH ROW EXECUTE FUNCTION laslog.protect_gateway_endpoint_admission();
CREATE TRIGGER gateway_endpoint_admission_immutable BEFORE UPDATE OR DELETE ON laslog.gateway_endpoint_admission_keys
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE FUNCTION laslog.endpoint_binding_reduction() RETURNS trigger LANGUAGE plpgsql AS $$ DECLARE c record; BEGIN
    IF OLD.present AND OLD.bound_server IS NOT NULL AND
       (NOT NEW.present OR (NEW.bound_server,NEW.address,NEW.port) IS DISTINCT FROM (OLD.bound_server,OLD.address,OLD.port)) THEN
        FOR c IN SELECT DISTINCT d.connection_id FROM laslog.gateway_endpoint_admission_keys k
            JOIN laslog.gateway_admission_decisions d USING(gateway_id,transfer_id)
            JOIN laslog.gateway_game_connections g USING(connection_id)
            WHERE k.endpoint_id=OLD.endpoint_id AND d.server_id=OLD.bound_server AND d.decision='ALLOW' AND g.state='IDENTITY_CONFIRMED' ORDER BY d.connection_id LOOP
            PERFORM laslog.queue_gateway_execution(c.connection_id,OLD.bound_server,'ENDPOINT_CHANGED','GATEWAY_ENDPOINT',OLD.endpoint_id);
        END LOOP;
    END IF;RETURN NEW;
END $$;
CREATE TRIGGER gateway_endpoint_reduction BEFORE UPDATE ON laslog.gateway_endpoints FOR EACH ROW EXECUTE FUNCTION laslog.endpoint_binding_reduction();
-- Preserve endpoint identity/discovery across business deletion, clear only the binding before the existing root owner runs.
CREATE FUNCTION laslog.clear_suppressed_endpoint_bindings() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    UPDATE laslog.gateway_endpoint_inventories SET revision=revision+1,updated_at=greatest(updated_at,clock_timestamp())
        WHERE gateway_id IN(SELECT gateway_id FROM laslog.gateway_endpoints WHERE bound_server=OLD.server_id);
    UPDATE laslog.gateway_endpoints SET bound_server=NULL,revision=revision+1,updated_at=clock_timestamp() WHERE bound_server=OLD.server_id;
    RETURN OLD;
END $$;
CREATE TRIGGER clear_suppressed_endpoint_bindings BEFORE DELETE ON laslog.managed_servers FOR EACH ROW EXECUTE FUNCTION laslog.clear_suppressed_endpoint_bindings();
