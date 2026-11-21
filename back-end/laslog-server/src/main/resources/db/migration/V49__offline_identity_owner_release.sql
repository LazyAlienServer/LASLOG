ALTER TABLE laslog.minecraft_identity_links ADD COLUMN management_revision bigint NOT NULL DEFAULT 0 CHECK(management_revision>=0);
CREATE OR REPLACE FUNCTION laslog.protect_minecraft_link() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF TG_OP='DELETE' OR OLD.state<>'ACTIVE' OR NEW.state<>'RELEASED' OR NEW.ended_at IS NULL OR OLD.management_revision=9223372036854775807
        OR (to_jsonb(OLD)-ARRAY['state','ended_at','management_revision']) IS DISTINCT FROM (to_jsonb(NEW)-ARRAY['state','ended_at','management_revision'])
        THEN RAISE EXCEPTION 'Minecraft link identity/owner cannot transfer';END IF;
    NEW.management_revision=OLD.management_revision+1;RETURN NEW;
END $$;
CREATE TABLE laslog.offline_unlink_operations(
    operation_id uuid PRIMARY KEY,actor_principal_id uuid NOT NULL,payload text,payload_erased boolean NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL,retain_until timestamptz NOT NULL CHECK(retain_until=created_at+interval '90 days'),
    CHECK(payload IS NOT NULL OR payload_erased),CHECK(NOT payload_erased OR payload IS NULL)
);
CREATE TABLE laslog.offline_unlink_operation_commands(
    operation_id uuid NOT NULL REFERENCES laslog.offline_unlink_operations(operation_id),command_id uuid NOT NULL,
    PRIMARY KEY(operation_id,command_id)
);
CREATE TRIGGER offline_unlink_command_set_immutable BEFORE UPDATE OR DELETE ON laslog.offline_unlink_operation_commands FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
-- A pending connection has no confirmed human owner. This private transaction context supplies only
-- command audit attribution to the exact released identity owner, never connection confirmation.
CREATE TABLE laslog.offline_unlink_capture_context(transaction_id bigint NOT NULL,connection_id uuid NOT NULL,link_id uuid NOT NULL,PRIMARY KEY(transaction_id,connection_id));
REVOKE ALL ON laslog.offline_unlink_capture_context FROM PUBLIC;
CREATE OR REPLACE FUNCTION laslog.capture_gateway_execution_subject() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE principal uuid; BEGIN
    SELECT principal_id INTO principal FROM laslog.gateway_game_connections WHERE connection_id=NEW.connection_id;
    IF principal IS NULL THEN
        SELECT l.principal_id INTO principal FROM laslog.offline_unlink_capture_context x JOIN laslog.minecraft_identity_links l USING(link_id)
            JOIN laslog.gateway_game_connections c ON c.connection_id=x.connection_id
            WHERE x.transaction_id=txid_current() AND x.connection_id=NEW.connection_id AND l.state='RELEASED' AND l.mode='OFFLINE'
                AND c.mode='OFFLINE' AND c.effective_uuid=l.identity_uuid AND NEW.source_type='LINK' AND NEW.source_id=l.link_id;
    END IF;
    IF principal IS NULL THEN RAISE EXCEPTION 'Execution subject owner absent';END IF;
    INSERT INTO laslog.gateway_execution_subjects VALUES(NEW.connection_id,principal) ON CONFLICT(connection_id) DO NOTHING;
    IF NOT EXISTS(SELECT 1 FROM laslog.gateway_execution_subjects WHERE connection_id=NEW.connection_id AND principal_id=principal) THEN RAISE EXCEPTION 'Execution subject write absent/conflicting';END IF;
    RETURN NEW;
END $$;
CREATE FUNCTION laslog.queue_offline_unlink_connection(connection uuid,link uuid) RETURNS bigint LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE result bigint; BEGIN
    IF NOT EXISTS(SELECT 1 FROM laslog.gateway_game_connections c JOIN laslog.minecraft_identity_links l ON l.link_id=link
        WHERE c.connection_id=connection AND c.mode='OFFLINE' AND c.effective_uuid=l.identity_uuid AND l.mode='OFFLINE' AND l.state='RELEASED'
            AND (c.link_id=l.link_id OR (c.state='AWAITING_CONFIRMATION' AND c.link_id IS NULL AND c.principal_id IS NULL))) THEN RAISE EXCEPTION 'Exact released identity generation required';END IF;
    INSERT INTO laslog.offline_unlink_capture_context VALUES(txid_current(),connection,link);
    result=laslog.queue_gateway_execution(connection,NULL,'IDENTITY_LINK_ENDED','LINK',link);
    DELETE FROM laslog.offline_unlink_capture_context WHERE transaction_id=txid_current() AND connection_id=connection;RETURN result;
END $$;
CREATE TABLE laslog.offline_unlink_receipts(
    receipt_id uuid PRIMARY KEY,actor_principal_id uuid NOT NULL,idempotency_key varchar(128) NOT NULL,
    payload text,payload_erased boolean NOT NULL DEFAULT false,created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL CHECK(expires_at=created_at+interval '24 hours'),UNIQUE(actor_principal_id,idempotency_key),
    CHECK(payload IS NOT NULL OR payload_erased),CHECK(NOT payload_erased OR payload IS NULL)
);
CREATE FUNCTION laslog.offline_unlink_outcome_until(id uuid) RETURNS timestamptz LANGUAGE sql STABLE AS $$
    SELECT CASE WHEN EXISTS(SELECT 1 FROM laslog.offline_unlink_operation_commands m LEFT JOIN laslog.gateway_execution_commands c USING(command_id)
        WHERE m.operation_id=o.operation_id AND (c.command_id IS NULL OR c.state='PENDING')) THEN NULL ELSE o.retain_until END
    FROM laslog.offline_unlink_operations o WHERE o.operation_id=id
$$;
ALTER FUNCTION laslog.business_text_catalogue() RENAME TO business_text_catalogue_v48;
CREATE FUNCTION laslog.business_text_catalogue() RETURNS TABLE(relation_name text,id_column text,field_name text,resource_kind text,public_field text,deadline_sql text,filter_sql text)
LANGUAGE sql IMMUTABLE AS $$ SELECT * FROM laslog.business_text_catalogue_v48() UNION ALL
    SELECT 'offline_unlink_receipts','receipt_id','payload','RECEIPT','payload','t.expires_at','true' UNION ALL
    SELECT 'offline_unlink_operations','operation_id','payload','OFFLINE_UNLINK','payload','laslog.offline_unlink_outcome_until(t.operation_id)','true' $$;
DO $$ DECLARE spec record; query text=''; BEGIN
    FOR spec IN SELECT * FROM laslog.business_text_catalogue() LOOP
        IF query<>'' THEN query=query||' UNION ALL ';END IF;
        query=query||format('SELECT %L::text relation_name,%L::text id_column,%L::text field_name,%L::text resource_kind,%L::text public_field,t.%I record_id,t.ctid::text row_token,(%s)::timestamptz expires_at,t.%I IS NOT NULL has_text,t.%I erased FROM laslog.%I t WHERE (%s) OR t.%I',spec.relation_name,spec.id_column,spec.field_name,spec.resource_kind,spec.public_field,spec.id_column,spec.deadline_sql,spec.field_name,spec.field_name||'_erased',spec.relation_name,spec.filter_sql,spec.field_name||'_erased');
    END LOOP;EXECUTE 'CREATE OR REPLACE VIEW laslog.business_text_fields AS '||query;
END $$;
CREATE TRIGGER business_text_flags BEFORE INSERT OR UPDATE OR DELETE ON laslog.offline_unlink_operations FOR EACH ROW EXECUTE FUNCTION laslog.protect_business_text_flags();
CREATE TRIGGER offline_unlink_operation_immutable BEFORE UPDATE OR DELETE ON laslog.offline_unlink_operations FOR EACH ROW WHEN(NOT laslog.business_text_change_allowed('offline_unlink_operations',to_jsonb(OLD))) EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TRIGGER business_text_flags BEFORE INSERT OR UPDATE OR DELETE ON laslog.offline_unlink_receipts FOR EACH ROW EXECUTE FUNCTION laslog.protect_business_text_flags();
CREATE INDEX offline_unlink_actor_outcome ON laslog.offline_unlink_operations(actor_principal_id,operation_id);
