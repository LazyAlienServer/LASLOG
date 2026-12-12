-- PREMIUM has its own consent/result namespace; OFFLINE history and save acknowledgements are unchanged.
CREATE INDEX minecraft_premium_release_cutoff ON laslog.minecraft_identity_links(identity_uuid,ended_at DESC) WHERE mode='PREMIUM' AND state='RELEASED';
-- A PREMIUM release already queued LINK END for this exact generation/owner in this transaction.
-- Preserve every other CONNECTION reduction, including OFFLINE and ordinary self END.
CREATE OR REPLACE FUNCTION laslog.gateway_connection_reduction() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF OLD.state='IDENTITY_CONFIRMED' AND NEW.state='ENDED' AND NOT EXISTS(SELECT 1 FROM laslog.gateway_native_connections n WHERE n.gateway_id=NEW.gateway_id AND n.native_handle=NEW.native_handle AND n.ended_at IS NOT NULL AND n.end_reason='NATIVE_CHANNEL_CLOSED') THEN
  IF NOT(NEW.mode='PREMIUM' AND EXISTS(SELECT 1 FROM laslog.minecraft_identity_links l JOIN laslog.gateway_execution_commands x ON x.source_type='LINK' AND x.source_id=l.link_id
    WHERE l.link_id=NEW.link_id AND l.mode='PREMIUM' AND l.identity_uuid=NEW.effective_uuid AND l.principal_id=NEW.principal_id AND l.state='RELEASED'
     AND x.connection_id=NEW.connection_id AND x.gateway_id=NEW.gateway_id AND x.native_handle=NEW.native_handle AND x.action='END_CONNECTION' AND x.target_id IS NULL AND x.event_transaction=txid_current())) THEN
   PERFORM laslog.queue_gateway_execution(NEW.connection_id,NULL,'SERVER_CONNECTION_ENDED','CONNECTION',NEW.connection_id);
  END IF;
 END IF;RETURN NEW;
END $$;
CREATE TABLE laslog.premium_unlink_operations(
 operation_id uuid PRIMARY KEY,actor_principal_id uuid NOT NULL,payload text,payload_erased boolean NOT NULL DEFAULT false,
 expected_commands integer NOT NULL CHECK(expected_commands>=0),created_at timestamptz NOT NULL,
 retain_until timestamptz NOT NULL CHECK(retain_until=created_at+interval '2160 hours'),
 CHECK(payload IS NOT NULL OR payload_erased),CHECK(NOT payload_erased OR payload IS NULL)
);
CREATE TABLE laslog.premium_unlink_operation_commands(
 operation_id uuid NOT NULL REFERENCES laslog.premium_unlink_operations(operation_id),command_id uuid NOT NULL,
 PRIMARY KEY(operation_id,command_id)
);
CREATE TRIGGER premium_unlink_mapping_immutable BEFORE UPDATE OR DELETE ON laslog.premium_unlink_operation_commands FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TABLE laslog.premium_unlink_receipts(
 receipt_id uuid PRIMARY KEY,actor_principal_id uuid NOT NULL,idempotency_key varchar(128) NOT NULL,
 payload text,payload_erased boolean NOT NULL DEFAULT false,created_at timestamptz NOT NULL,
 expires_at timestamptz NOT NULL CHECK(expires_at=created_at+interval '24 hours'),UNIQUE(actor_principal_id,idempotency_key),
 CHECK(payload IS NOT NULL OR payload_erased),CHECK(NOT payload_erased OR payload IS NULL)
);
CREATE FUNCTION laslog.premium_unlink_until(id uuid) RETURNS timestamptz LANGUAGE sql STABLE AS $$
 SELECT CASE WHEN (SELECT count(*) FROM laslog.premium_unlink_operation_commands m JOIN laslog.gateway_execution_commands c USING(command_id)
   WHERE m.operation_id=o.operation_id AND c.state='APPLIED')<>o.expected_commands THEN NULL ELSE o.retain_until END
 FROM laslog.premium_unlink_operations o WHERE o.operation_id=id
$$;
ALTER FUNCTION laslog.business_text_catalogue() RENAME TO business_text_catalogue_v63;
CREATE FUNCTION laslog.business_text_catalogue() RETURNS TABLE(relation_name text,id_column text,field_name text,resource_kind text,public_field text,deadline_sql text,filter_sql text)
LANGUAGE sql IMMUTABLE AS $$ SELECT * FROM laslog.business_text_catalogue_v63() UNION ALL
 SELECT 'premium_unlink_receipts','receipt_id','payload','RECEIPT','payload','t.expires_at','true' UNION ALL
 SELECT 'premium_unlink_operations','operation_id','payload','PREMIUM_UNLINK','payload','laslog.premium_unlink_until(t.operation_id)','true' $$;
DO $$ DECLARE spec record; query text=''; BEGIN
 FOR spec IN SELECT * FROM laslog.business_text_catalogue() LOOP
  IF query<>'' THEN query=query||' UNION ALL ';END IF;
  query=query||format('SELECT %L::text relation_name,%L::text id_column,%L::text field_name,%L::text resource_kind,%L::text public_field,t.%I record_id,t.ctid::text row_token,(%s)::timestamptz expires_at,t.%I IS NOT NULL has_text,t.%I erased FROM laslog.%I t WHERE (%s) OR t.%I',spec.relation_name,spec.id_column,spec.field_name,spec.resource_kind,spec.public_field,spec.id_column,spec.deadline_sql,spec.field_name,spec.field_name||'_erased',spec.relation_name,spec.filter_sql,spec.field_name||'_erased');
 END LOOP;EXECUTE 'CREATE OR REPLACE VIEW laslog.business_text_fields AS '||query;
END $$;
CREATE TRIGGER business_text_flags BEFORE INSERT OR UPDATE OR DELETE ON laslog.premium_unlink_operations FOR EACH ROW EXECUTE FUNCTION laslog.protect_business_text_flags();
CREATE TRIGGER premium_unlink_operation_immutable BEFORE UPDATE OR DELETE ON laslog.premium_unlink_operations FOR EACH ROW WHEN(NOT laslog.business_text_change_allowed('premium_unlink_operations',to_jsonb(OLD))) EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TRIGGER business_text_flags BEFORE INSERT OR UPDATE OR DELETE ON laslog.premium_unlink_receipts FOR EACH ROW EXECUTE FUNCTION laslog.protect_business_text_flags();
CREATE TRIGGER premium_unlink_receipt_immutable BEFORE UPDATE OR DELETE ON laslog.premium_unlink_receipts FOR EACH ROW WHEN(NOT laslog.business_text_change_allowed('premium_unlink_receipts',to_jsonb(OLD))) EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE INDEX premium_unlink_actor ON laslog.premium_unlink_operations(actor_principal_id,operation_id);
