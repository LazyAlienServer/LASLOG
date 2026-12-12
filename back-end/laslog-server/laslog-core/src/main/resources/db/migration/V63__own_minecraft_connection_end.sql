-- Self-only explicit reduction; exact execution mappings survive connection/private-detail purge.
CREATE TABLE laslog.own_connection_end_operations(
 operation_id uuid PRIMARY KEY,actor_principal_id uuid NOT NULL,payload text,payload_erased boolean NOT NULL DEFAULT false,
 created_at timestamptz NOT NULL,retain_until timestamptz NOT NULL CHECK(retain_until=created_at+interval '2160 hours'),
 CHECK(payload IS NOT NULL OR payload_erased),CHECK(NOT payload_erased OR payload IS NULL)
);
CREATE TABLE laslog.own_connection_end_commands(
 operation_id uuid PRIMARY KEY REFERENCES laslog.own_connection_end_operations(operation_id),command_id uuid NOT NULL UNIQUE
);
CREATE TRIGGER own_connection_end_mapping_immutable BEFORE UPDATE OR DELETE ON laslog.own_connection_end_commands FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TABLE laslog.own_connection_end_receipts(
 receipt_id uuid PRIMARY KEY,actor_principal_id uuid NOT NULL,idempotency_key varchar(128) NOT NULL,
 payload text,payload_erased boolean NOT NULL DEFAULT false,created_at timestamptz NOT NULL,
 expires_at timestamptz NOT NULL CHECK(expires_at=created_at+interval '24 hours'),UNIQUE(actor_principal_id,idempotency_key),
 CHECK(payload IS NOT NULL OR payload_erased),CHECK(NOT payload_erased OR payload IS NULL)
);
CREATE FUNCTION laslog.own_connection_end_until(id uuid) RETURNS timestamptz LANGUAGE sql STABLE AS $$
 SELECT CASE WHEN NOT EXISTS(SELECT 1 FROM laslog.own_connection_end_commands m JOIN laslog.gateway_execution_commands c USING(command_id)
  WHERE m.operation_id=o.operation_id AND c.state='APPLIED') THEN NULL ELSE o.retain_until END
 FROM laslog.own_connection_end_operations o WHERE o.operation_id=id
$$;
ALTER FUNCTION laslog.business_text_catalogue() RENAME TO business_text_catalogue_v62;
CREATE FUNCTION laslog.business_text_catalogue() RETURNS TABLE(relation_name text,id_column text,field_name text,resource_kind text,public_field text,deadline_sql text,filter_sql text)
LANGUAGE sql IMMUTABLE AS $$ SELECT * FROM laslog.business_text_catalogue_v62() UNION ALL
 SELECT 'own_connection_end_receipts','receipt_id','payload','RECEIPT','payload','t.expires_at','true' UNION ALL
 SELECT 'own_connection_end_operations','operation_id','payload','CONNECTION_END','payload','laslog.own_connection_end_until(t.operation_id)','true' $$;
DO $$ DECLARE spec record; query text=''; BEGIN
 FOR spec IN SELECT * FROM laslog.business_text_catalogue() LOOP
  IF query<>'' THEN query=query||' UNION ALL ';END IF;
  query=query||format('SELECT %L::text relation_name,%L::text id_column,%L::text field_name,%L::text resource_kind,%L::text public_field,t.%I record_id,t.ctid::text row_token,(%s)::timestamptz expires_at,t.%I IS NOT NULL has_text,t.%I erased FROM laslog.%I t WHERE (%s) OR t.%I',spec.relation_name,spec.id_column,spec.field_name,spec.resource_kind,spec.public_field,spec.id_column,spec.deadline_sql,spec.field_name,spec.field_name||'_erased',spec.relation_name,spec.filter_sql,spec.field_name||'_erased');
 END LOOP;EXECUTE 'CREATE OR REPLACE VIEW laslog.business_text_fields AS '||query;
END $$;
CREATE TRIGGER business_text_flags BEFORE INSERT OR UPDATE OR DELETE ON laslog.own_connection_end_operations FOR EACH ROW EXECUTE FUNCTION laslog.protect_business_text_flags();
CREATE TRIGGER own_connection_end_operation_immutable BEFORE UPDATE OR DELETE ON laslog.own_connection_end_operations FOR EACH ROW WHEN(NOT laslog.business_text_change_allowed('own_connection_end_operations',to_jsonb(OLD))) EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TRIGGER business_text_flags BEFORE INSERT OR UPDATE OR DELETE ON laslog.own_connection_end_receipts FOR EACH ROW EXECUTE FUNCTION laslog.protect_business_text_flags();
CREATE TRIGGER own_connection_end_receipt_immutable BEFORE UPDATE OR DELETE ON laslog.own_connection_end_receipts FOR EACH ROW WHEN(NOT laslog.business_text_change_allowed('own_connection_end_receipts',to_jsonb(OLD))) EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE INDEX own_connection_end_actor ON laslog.own_connection_end_operations(actor_principal_id,operation_id);
