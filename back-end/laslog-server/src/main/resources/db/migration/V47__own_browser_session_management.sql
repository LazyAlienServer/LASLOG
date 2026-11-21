ALTER TABLE laslog.local_login_sessions ADD COLUMN session_ref uuid NOT NULL DEFAULT gen_random_uuid(),
    ADD COLUMN management_revision bigint NOT NULL DEFAULT 0 CHECK(management_revision>=0);
CREATE UNIQUE INDEX local_login_public_reference ON laslog.local_login_sessions(session_ref);
CREATE INDEX local_login_own_inventory ON laslog.local_login_sessions(issuer,subject,process_generation,created_at DESC,session_ref DESC) WHERE state='ACTIVE';
CREATE FUNCTION laslog.advance_browser_management_revision() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF NEW.session_ref<>OLD.session_ref THEN RAISE EXCEPTION 'Browser management reference is immutable';END IF;
    IF OLD.state='ACTIVE' AND NEW.state='ENDED' THEN
        IF OLD.management_revision=9223372036854775807 THEN RAISE EXCEPTION 'Browser management version exhausted';END IF;
        NEW.management_revision=OLD.management_revision+1;
    ELSIF NEW.management_revision<>OLD.management_revision THEN RAISE EXCEPTION 'Only terminal browser transition advances management revision';END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER local_login_management_revision BEFORE UPDATE ON laslog.local_login_sessions FOR EACH ROW EXECUTE FUNCTION laslog.advance_browser_management_revision();
CREATE TABLE laslog.browser_session_end_receipts (
    receipt_id uuid PRIMARY KEY,actor_principal_id uuid NOT NULL,idempotency_key varchar(128) NOT NULL,
    payload text,payload_erased boolean NOT NULL DEFAULT false,created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL CHECK(expires_at=created_at+interval '24 hours'),
    UNIQUE(actor_principal_id,idempotency_key),CHECK(payload IS NOT NULL OR payload_erased),CHECK(NOT payload_erased OR payload IS NULL)
);
ALTER FUNCTION laslog.business_text_catalogue() RENAME TO business_text_catalogue_v46;
CREATE FUNCTION laslog.business_text_catalogue() RETURNS TABLE(relation_name text,id_column text,field_name text,resource_kind text,public_field text,deadline_sql text,filter_sql text)
LANGUAGE sql IMMUTABLE AS $$ SELECT * FROM laslog.business_text_catalogue_v46() UNION ALL
    SELECT 'browser_session_end_receipts','receipt_id','payload','RECEIPT','payload','t.expires_at','true' $$;
DO $$ DECLARE spec record; query text=''; BEGIN
    FOR spec IN SELECT * FROM laslog.business_text_catalogue() LOOP
        IF query<>'' THEN query=query||' UNION ALL ';END IF;
        query=query||format('SELECT %L::text relation_name,%L::text id_column,%L::text field_name,%L::text resource_kind,%L::text public_field,t.%I record_id,t.ctid::text row_token,(%s)::timestamptz expires_at,t.%I IS NOT NULL has_text,t.%I erased FROM laslog.%I t WHERE (%s) OR t.%I',spec.relation_name,spec.id_column,spec.field_name,spec.resource_kind,spec.public_field,spec.id_column,spec.deadline_sql,spec.field_name,spec.field_name||'_erased',spec.relation_name,spec.filter_sql,spec.field_name||'_erased');
    END LOOP;
    EXECUTE 'CREATE OR REPLACE VIEW laslog.business_text_fields AS '||query;
END $$;
CREATE TRIGGER business_text_flags BEFORE INSERT OR UPDATE OR DELETE ON laslog.browser_session_end_receipts FOR EACH ROW EXECUTE FUNCTION laslog.protect_business_text_flags();
