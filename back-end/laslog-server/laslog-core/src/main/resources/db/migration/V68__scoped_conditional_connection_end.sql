-- Separate protocol: old global execution consumers never receive conditional commands.
CREATE TABLE laslog.scoped_connection_end_operations(
 operation_id uuid PRIMARY KEY,actor_principal_id uuid NOT NULL,actor_issuer text,actor_subject uuid,
 login_id uuid,login_generation uuid,actor_revision bigint NOT NULL,sso_epoch varchar(64),
 assignment_id uuid,platform_source boolean NOT NULL,server_revision bigint NOT NULL,
 server_id uuid,connection_id uuid,gateway_id uuid,native_handle uuid,
 transfer_id uuid,transfer_sequence bigint NOT NULL,execution_version bigint NOT NULL,connection_version bigint NOT NULL,
 created_at timestamptz NOT NULL,authorize_until timestamptz NOT NULL,claim_until timestamptz,
 state varchar(16) NOT NULL CHECK(state IN('PENDING','CLAIMED','NO_ACTION','EXECUTED','UNCERTAIN')),outcome varchar(48),
 payload text,payload_erased boolean NOT NULL DEFAULT false,retain_until timestamptz NOT NULL,
 CHECK(retain_until=created_at+interval '2160 hours'),CHECK(payload IS NOT NULL OR payload_erased),CHECK(NOT payload_erased OR payload IS NULL)
);
CREATE INDEX scoped_end_poll ON laslog.scoped_connection_end_operations(gateway_id,created_at,operation_id) WHERE state='PENDING';
CREATE TABLE laslog.scoped_connection_end_receipts(receipt_id uuid PRIMARY KEY,actor_principal_id uuid NOT NULL,idempotency_key varchar(128) NOT NULL,payload text,payload_erased boolean NOT NULL DEFAULT false,created_at timestamptz NOT NULL,expires_at timestamptz NOT NULL CHECK(expires_at=created_at+interval '24 hours'),UNIQUE(actor_principal_id,idempotency_key),CHECK(payload IS NOT NULL OR payload_erased),CHECK(NOT payload_erased OR payload IS NULL));
CREATE TABLE laslog.scoped_end_state_context(transaction_id bigint NOT NULL,operation_id uuid NOT NULL,PRIMARY KEY(transaction_id,operation_id));
REVOKE ALL ON laslog.scoped_end_state_context FROM PUBLIC;
CREATE TABLE laslog.scoped_end_purge_context(transaction_id bigint NOT NULL,operation_id uuid NOT NULL,PRIMARY KEY(transaction_id,operation_id));
REVOKE ALL ON laslog.scoped_end_purge_context FROM PUBLIC;
CREATE FUNCTION laslog.protect_scoped_end() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Scoped operation cannot be erased';END IF;
 IF EXISTS(SELECT 1 FROM laslog.scoped_end_purge_context WHERE transaction_id=txid_current() AND operation_id=OLD.operation_id) AND NEW.actor_issuer IS NULL AND NEW.actor_subject IS NULL AND NEW.login_id IS NULL AND NEW.login_generation IS NULL AND NEW.sso_epoch IS NULL AND NEW.assignment_id IS NULL AND NEW.server_id IS NULL AND NEW.connection_id IS NULL AND NEW.gateway_id IS NULL AND NEW.native_handle IS NULL AND NEW.transfer_id IS NULL AND (to_jsonb(NEW)-ARRAY['actor_issuer','actor_subject','login_id','login_generation','sso_epoch','assignment_id','server_id','connection_id','gateway_id','native_handle','transfer_id'])=(to_jsonb(OLD)-ARRAY['actor_issuer','actor_subject','login_id','login_generation','sso_epoch','assignment_id','server_id','connection_id','gateway_id','native_handle','transfer_id']) AND OLD.retain_until<=(SELECT cutoff_at FROM laslog.retention_purge_context WHERE transaction_id=txid_current()) THEN RETURN NEW;END IF;
 IF NOT EXISTS(SELECT 1 FROM laslog.scoped_end_state_context WHERE transaction_id=txid_current() AND operation_id=OLD.operation_id) THEN RAISE EXCEPTION 'Owning scoped transition required';END IF;
 IF (to_jsonb(NEW)-ARRAY['state','outcome','claim_until']) IS DISTINCT FROM (to_jsonb(OLD)-ARRAY['state','outcome','claim_until']) OR NOT((OLD.state='PENDING' AND NEW.state IN('CLAIMED','NO_ACTION')) OR (OLD.state='CLAIMED' AND NEW.state IN('EXECUTED','NO_ACTION','UNCERTAIN'))) THEN RAISE EXCEPTION 'Invalid scoped transition';END IF;RETURN NEW;
END $$;
CREATE TRIGGER scoped_end_immutable BEFORE UPDATE OR DELETE ON laslog.scoped_connection_end_operations FOR EACH ROW WHEN(NOT laslog.business_text_change_allowed('scoped_connection_end_operations',to_jsonb(OLD))) EXECUTE FUNCTION laslog.protect_scoped_end();
CREATE FUNCTION laslog.transition_scoped_end(id uuid,next_state text,result text,deadline timestamptz) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$ DECLARE r laslog.scoped_connection_end_operations%ROWTYPE;changed integer;BEGIN
 SELECT * INTO r FROM laslog.scoped_connection_end_operations WHERE operation_id=id FOR UPDATE;IF NOT FOUND THEN RETURN 0;END IF;
 IF next_state='CLAIMED' THEN
  IF r.state<>'PENDING' OR result IS NOT NULL OR deadline IS NULL OR deadline>r.authorize_until OR deadline>clock_timestamp()+interval '2 seconds' OR deadline<=clock_timestamp() THEN RAISE EXCEPTION 'Invalid one-shot scoped claim';END IF;
 ELSIF next_state='EXECUTED' THEN
  IF r.state<>'CLAIMED' OR result<>'PHYSICAL_CLOSED' OR NOT EXISTS(SELECT 1 FROM laslog.gateway_physical_closures WHERE gateway_id=r.gateway_id AND native_handle=r.native_handle) THEN RAISE EXCEPTION 'Claimed exact physical receipt required';END IF;
 ELSIF next_state='NO_ACTION' THEN
  IF r.state NOT IN('PENDING','CLAIMED') OR result IS NULL OR result NOT IN('OTHER','UNKNOWN','STALE','AUTHORITY_LOST') THEN RAISE EXCEPTION 'Invalid scoped no-action';END IF;
 ELSIF next_state='UNCERTAIN' THEN
  IF r.state<>'CLAIMED' OR result<>'UNCERTAIN' THEN RAISE EXCEPTION 'Invalid uncertain claim';END IF;
 ELSE RAISE EXCEPTION 'Invalid scoped transition';END IF;
 INSERT INTO laslog.scoped_end_state_context VALUES(txid_current(),id);UPDATE laslog.scoped_connection_end_operations SET state=next_state,outcome=result,claim_until=deadline WHERE operation_id=id;GET DIAGNOSTICS changed=ROW_COUNT;DELETE FROM laslog.scoped_end_state_context WHERE transaction_id=txid_current() AND operation_id=id;RETURN changed;
END $$;
REVOKE ALL ON FUNCTION laslog.transition_scoped_end(uuid,text,text,timestamptz) FROM PUBLIC;
CREATE FUNCTION laslog.scoped_end_until(id uuid) RETURNS timestamptz LANGUAGE sql STABLE AS $$ SELECT retain_until FROM laslog.scoped_connection_end_operations WHERE operation_id=id $$;
ALTER FUNCTION laslog.business_text_catalogue() RENAME TO business_text_catalogue_v67;
CREATE FUNCTION laslog.business_text_catalogue() RETURNS TABLE(relation_name text,id_column text,field_name text,resource_kind text,public_field text,deadline_sql text,filter_sql text) LANGUAGE sql IMMUTABLE AS $$ SELECT * FROM laslog.business_text_catalogue_v67() UNION ALL SELECT 'scoped_connection_end_receipts','receipt_id','payload','RECEIPT','payload','t.expires_at','true' UNION ALL SELECT 'scoped_connection_end_operations','operation_id','payload','SCOPED_CONNECTION_END','payload','laslog.scoped_end_until(t.operation_id)','true' $$;
DO $$ DECLARE s record;q text='';BEGIN FOR s IN SELECT * FROM laslog.business_text_catalogue() LOOP
 IF q<>'' THEN q=q||' UNION ALL ';END IF;
 q=q||format('SELECT %L::text relation_name,%L::text id_column,%L::text field_name,%L::text resource_kind,%L::text public_field,t.%I record_id,t.ctid::text row_token,(%s)::timestamptz expires_at,t.%I IS NOT NULL has_text,t.%I erased FROM laslog.%I t WHERE (%s) OR t.%I',s.relation_name,s.id_column,s.field_name,s.resource_kind,s.public_field,s.id_column,s.deadline_sql,s.field_name,s.field_name||'_erased',s.relation_name,s.filter_sql,s.field_name||'_erased');
 END LOOP;EXECUTE 'CREATE OR REPLACE VIEW laslog.business_text_fields AS '||q;END $$;
CREATE TRIGGER business_text_flags BEFORE INSERT OR UPDATE OR DELETE ON laslog.scoped_connection_end_operations FOR EACH ROW EXECUTE FUNCTION laslog.protect_business_text_flags();
CREATE TRIGGER business_text_flags BEFORE INSERT OR UPDATE OR DELETE ON laslog.scoped_connection_end_receipts FOR EACH ROW EXECUTE FUNCTION laslog.protect_business_text_flags();
CREATE TRIGGER scoped_end_receipt_immutable BEFORE UPDATE OR DELETE ON laslog.scoped_connection_end_receipts FOR EACH ROW WHEN(NOT laslog.business_text_change_allowed('scoped_connection_end_receipts',to_jsonb(OLD))) EXECUTE FUNCTION laslog.reject_platform_audit_change();

CREATE FUNCTION laslog.purge_scoped_end_history(at_time timestamptz,batch integer) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$ DECLARE r record;total integer=0;BEGIN
 IF batch<1 OR batch>100 OR at_time IS NULL THEN RAISE EXCEPTION 'Invalid scoped cleanup batch';END IF;
 PERFORM 1 FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
 FOR r IN SELECT operation_id,state,claim_until FROM laslog.scoped_connection_end_operations WHERE (state='PENDING' AND authorize_until<=at_time) OR (state='CLAIMED' AND claim_until<=at_time) ORDER BY created_at,operation_id LIMIT batch FOR UPDATE SKIP LOCKED LOOP
  PERFORM laslog.transition_scoped_end(r.operation_id,CASE WHEN r.state='PENDING' THEN 'NO_ACTION' ELSE 'UNCERTAIN' END,CASE WHEN r.state='PENDING' THEN 'STALE' ELSE 'UNCERTAIN' END,r.claim_until);total=total+1;
 END LOOP;
 INSERT INTO laslog.retention_purge_context VALUES(txid_current(),at_time) ON CONFLICT DO NOTHING;
 FOR r IN SELECT operation_id FROM laslog.scoped_connection_end_operations WHERE retain_until<=at_time AND actor_subject IS NOT NULL ORDER BY retain_until,operation_id LIMIT batch FOR UPDATE SKIP LOCKED LOOP
  INSERT INTO laslog.scoped_end_purge_context VALUES(txid_current(),r.operation_id);
  UPDATE laslog.scoped_connection_end_operations SET actor_issuer=NULL,actor_subject=NULL,login_id=NULL,login_generation=NULL,sso_epoch=NULL,assignment_id=NULL,server_id=NULL,connection_id=NULL,gateway_id=NULL,native_handle=NULL,transfer_id=NULL WHERE operation_id=r.operation_id;
  DELETE FROM laslog.scoped_end_purge_context WHERE transaction_id=txid_current() AND operation_id=r.operation_id;total=total+1;
 END LOOP;
 DELETE FROM laslog.retention_purge_context WHERE transaction_id=txid_current();RETURN total;
END $$;
REVOKE ALL ON FUNCTION laslog.purge_scoped_end_history(timestamptz,integer) FROM PUBLIC;
ALTER FUNCTION laslog.purge_shared_history(timestamptz,integer) RENAME TO purge_shared_history_v67;
CREATE FUNCTION laslog.purge_shared_history(at_time timestamptz,batch integer) RETURNS TABLE(anchored integer,inbox_deleted integer,outbox_deleted integer,audits_deleted integer,reasons_deleted integer,host_deleted integer,exports_deleted integer) LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$ DECLARE n integer;BEGIN
 n=laslog.purge_scoped_end_history(at_time,batch);RETURN QUERY SELECT p.anchored+n,p.inbox_deleted,p.outbox_deleted,p.audits_deleted,p.reasons_deleted,p.host_deleted,p.exports_deleted FROM laslog.purge_shared_history_v67(at_time,batch) p;
END $$;
