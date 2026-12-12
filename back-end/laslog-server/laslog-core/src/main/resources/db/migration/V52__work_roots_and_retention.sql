CREATE TABLE laslog.work_deletion_requests(
 request_id uuid PRIMARY KEY,work_id uuid NOT NULL,owner_type varchar(16) NOT NULL CHECK(owner_type IN('PERSONAL','PROJECT')),actor_id uuid NOT NULL,
 requested_at timestamptz NOT NULL,due_at timestamptz NOT NULL,state varchar(16) NOT NULL CHECK(state IN('WAITING','HELD','CANCELLED','EXECUTING')),
 revision bigint NOT NULL DEFAULT 0 CHECK(revision>=0),previous_state varchar(16) NOT NULL CHECK(previous_state IN('DRAFT','PUBLISHED','ARCHIVED')),
 previous_visibility varchar(24),execution_id uuid,audit_id uuid,irreversible_at timestamptz,
 CHECK(due_at=requested_at+interval '604800 seconds'),CHECK((state='EXECUTING')=(execution_id IS NOT NULL AND audit_id IS NOT NULL AND irreversible_at IS NOT NULL))
);
CREATE UNIQUE INDEX work_one_pending_deletion ON laslog.work_deletion_requests(work_id) WHERE state IN('WAITING','HELD','EXECUTING');
CREATE TABLE laslog.work_deletion_executions(
 work_id uuid PRIMARY KEY,owner_type varchar(16) NOT NULL CHECK(owner_type IN('PERSONAL','PROJECT')),
 execution_id uuid NOT NULL UNIQUE,audit_id uuid NOT NULL UNIQUE,irreversible_at timestamptz NOT NULL,attempt_order bigint NOT NULL DEFAULT 0
);
CREATE SEQUENCE laslog.work_deletion_attempt_order;
CREATE TABLE laslog.work_deletion_tombstones(work_id uuid PRIMARY KEY,owner_type varchar(16) NOT NULL CHECK(owner_type IN('PERSONAL','PROJECT')),deleted_at timestamptz NOT NULL,audit_id uuid NOT NULL);
CREATE TABLE laslog.work_suppression_roots(work_id uuid PRIMARY KEY,ledger_id uuid NOT NULL,sequence bigint NOT NULL CHECK(sequence>0),deleted_at timestamptz NOT NULL,scope_version integer NOT NULL CHECK(scope_version=1),audit_id uuid NOT NULL,execution_id uuid NOT NULL,owner_type varchar(16) NOT NULL CHECK(owner_type IN('PERSONAL','PROJECT')),UNIQUE(ledger_id,sequence));
CREATE TABLE laslog.personal_work_suppression_roots(principal_id uuid PRIMARY KEY,ledger_id uuid NOT NULL,sequence bigint NOT NULL CHECK(sequence>0),deleted_at timestamptz NOT NULL,scope_version integer NOT NULL CHECK(scope_version=1),audit_id uuid NOT NULL,execution_id uuid NOT NULL,UNIQUE(ledger_id,sequence));
CREATE TABLE laslog.work_principal_purge_requests(principal_id uuid PRIMARY KEY,deleted_at timestamptz NOT NULL,audit_id uuid NOT NULL UNIQUE,execution_id uuid NOT NULL UNIQUE,claimed_at timestamptz,completed boolean NOT NULL DEFAULT false,attempt_order bigint NOT NULL DEFAULT 0);
CREATE TRIGGER work_suppression_immutable BEFORE UPDATE OR DELETE ON laslog.work_suppression_roots FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TRIGGER personal_work_suppression_immutable BEFORE UPDATE OR DELETE ON laslog.personal_work_suppression_roots FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TRIGGER work_tombstones_immutable BEFORE UPDATE OR DELETE ON laslog.work_deletion_tombstones FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE FUNCTION laslog.work_nonreuse() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF EXISTS(SELECT 1 FROM laslog.work_deletion_tombstones WHERE work_id=NEW.work_id) OR EXISTS(SELECT 1 FROM laslog.work_suppression_roots WHERE work_id=NEW.work_id)
 OR (NEW.owner_type='PERSONAL' AND (EXISTS(SELECT 1 FROM laslog.personal_work_suppression_roots WHERE principal_id=NEW.owner_principal_id) OR EXISTS(SELECT 1 FROM laslog.work_principal_purge_requests WHERE principal_id=NEW.owner_principal_id))) THEN RAISE EXCEPTION 'Suppressed work identity';END IF;RETURN NEW;
END;$$;
CREATE TRIGGER work_nonreuse BEFORE INSERT ON laslog.works FOR EACH ROW EXECUTE FUNCTION laslog.work_nonreuse();
CREATE FUNCTION laslog.enqueue_personal_work_roots() RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE changed integer;
BEGIN
 INSERT INTO laslog.work_principal_purge_requests(principal_id,deleted_at,audit_id,execution_id)
 SELECT p.principal_id,t.deleted_at,uuidv7(),uuidv7() FROM laslog.project_trusted_deleted_subjects t JOIN laslog.platform_principals p USING(issuer,subject)
 ON CONFLICT(principal_id) DO NOTHING;GET DIAGNOSTICS changed=ROW_COUNT;RETURN changed;
END;$$;
CREATE FUNCTION laslog.observe_personal_work_root() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 PERFORM laslog.enqueue_personal_work_roots();RETURN NEW;
END;$$;
CREATE TRIGGER personal_work_trusted_deletion AFTER INSERT ON laslog.project_trusted_deleted_subjects FOR EACH ROW EXECUTE FUNCTION laslog.observe_personal_work_root();
SELECT laslog.enqueue_personal_work_roots();
CREATE TABLE laslog.work_purge_context(transaction_id bigint NOT NULL,work_id uuid NOT NULL,PRIMARY KEY(transaction_id,work_id));
CREATE TABLE laslog.work_retention_context(transaction_id bigint NOT NULL,relation_name text NOT NULL,record_id uuid NOT NULL,PRIMARY KEY(transaction_id,relation_name,record_id));
REVOKE ALL ON laslog.work_purge_context,laslog.work_retention_context FROM PUBLIC;
CREATE FUNCTION laslog.work_purge_allowed(row_data jsonb) RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
 SELECT EXISTS(SELECT 1 FROM laslog.work_purge_context c WHERE c.transaction_id=txid_current() AND (
 row_data->>'work_id'=c.work_id::text OR (row_data->>'scope_type'='WORK' AND row_data->>'scope_id'=c.work_id::text)
 OR EXISTS(SELECT 1 FROM laslog.visitor_access_assignments a WHERE a.assignment_id::text=row_data->>'assignment_id' AND a.scope_type='WORK' AND a.scope_id=c.work_id)))
$$;
CREATE OR REPLACE FUNCTION laslog.reject_scoped_root_purge_change() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='DELETE' AND (laslog.project_purge_allowed(to_jsonb(OLD)) OR laslog.server_purge_allowed(to_jsonb(OLD)) OR laslog.work_purge_allowed(to_jsonb(OLD))) THEN RETURN OLD;END IF;
 RAISE EXCEPTION 'Scoped evidence is immutable outside verified root deletion';
END;$$;
CREATE FUNCTION laslog.reject_work_evidence_change() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='DELETE' AND EXISTS(SELECT 1 FROM laslog.work_retention_context c WHERE c.transaction_id=txid_current() AND c.relation_name=TG_TABLE_NAME AND c.record_id=OLD.event_id) THEN RETURN OLD;END IF;
 RAISE EXCEPTION 'Work evidence retains its original deadline';
END;$$;
DROP TRIGGER work_changes_append_only ON laslog.work_changes;
CREATE TRIGGER work_changes_append_only BEFORE UPDATE OR DELETE ON laslog.work_changes FOR EACH ROW EXECUTE FUNCTION laslog.reject_work_evidence_change();
CREATE TABLE laslog.work_consent_evidence(event_id uuid PRIMARY KEY,work_id uuid NOT NULL,request_id uuid NOT NULL,principal_id uuid NOT NULL,type varchar(16) NOT NULL,state varchar(16) NOT NULL,initiator_id uuid NOT NULL,occurred_at timestamptz NOT NULL,retain_until timestamptz NOT NULL);
CREATE TRIGGER work_consent_evidence_immutable BEFORE UPDATE OR DELETE ON laslog.work_consent_evidence FOR EACH ROW EXECUTE FUNCTION laslog.reject_work_evidence_change();
CREATE FUNCTION laslog.record_work_consent() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE at_time timestamptz;changed integer;
BEGIN
 at_time:=COALESCE(NEW.ended_at,NEW.created_at);
 INSERT INTO laslog.work_consent_evidence VALUES(uuidv7(),NEW.work_id,NEW.request_id,NEW.principal_id,NEW.type,NEW.state,NEW.initiator_id,at_time,((at_time AT TIME ZONE 'UTC')+interval '2 years') AT TIME ZONE 'UTC');
 GET DIAGNOSTICS changed=ROW_COUNT;IF changed<>1 THEN RAISE EXCEPTION 'Required consent evidence missing';END IF;RETURN NEW;
END;$$;
CREATE TRIGGER work_consent_required AFTER INSERT OR UPDATE OF state ON laslog.work_attribution_requests FOR EACH ROW EXECUTE FUNCTION laslog.record_work_consent();
CREATE FUNCTION laslog.purge_work_contents(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE expected integer;changed integer;table_name text;total integer:=0;
BEGIN
 IF NOT EXISTS(SELECT 1 FROM laslog.work_purge_context WHERE transaction_id=txid_current() AND work_id=root) THEN RAISE EXCEPTION 'Exact work purge context required';END IF;
 FOR table_name IN SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='laslog' AND c.relkind IN('r','p') AND EXISTS(SELECT 1 FROM pg_attribute a WHERE a.attrelid=c.oid AND NOT a.attisdropped AND a.attname='work_id') LOOP
  IF NOT table_name=ANY(ARRAY['works','work_files','work_file_uses','work_attribution_requests','work_attributions','work_operations','work_changes','work_deletion_requests','work_deletion_executions','work_deletion_tombstones','work_suppression_roots','work_purge_context','work_consent_evidence']) THEN RAISE EXCEPTION 'Unregistered work deletion owner: %',table_name;END IF;
 END LOOP;
 PERFORM work_id FROM laslog.works WHERE work_id=root FOR UPDATE;
 SELECT count(*) INTO expected FROM laslog.work_files WHERE work_id=root;
 INSERT INTO laslog.work_file_deletions(store_id,file_id,expected_size,expected_sha256,created_at,retry_at)
 SELECT store_id,file_id,size,sha256,clock_timestamp(),clock_timestamp() FROM laslog.work_files WHERE work_id=root
 ON CONFLICT(store_id,file_id) DO UPDATE SET retry_at=LEAST(laslog.work_file_deletions.retry_at,EXCLUDED.retry_at)
 WHERE laslog.work_file_deletions.expected_size=EXCLUDED.expected_size AND laslog.work_file_deletions.expected_sha256=EXCLUDED.expected_sha256;
 GET DIAGNOSTICS changed=ROW_COUNT;IF changed<>expected THEN RAISE EXCEPTION 'Required work deletion intents missing';END IF;
 UPDATE laslog.onboarding_invitations SET state='REVOKED',revoked_at=COALESCE(revoked_at,clock_timestamp()) WHERE state='ACTIVE' AND invitation_id IN(SELECT invitation_id FROM laslog.invitation_grant_snapshots WHERE scope_type='WORK' AND scope_id=root);
 DELETE FROM laslog.invitation_assignment_sources WHERE assignment_id IN(SELECT assignment_id FROM laslog.visitor_access_assignments WHERE scope_type='WORK' AND scope_id=root);
 DELETE FROM laslog.visitor_assignment_changes WHERE assignment_id IN(SELECT assignment_id FROM laslog.visitor_access_assignments WHERE scope_type='WORK' AND scope_id=root);
 DELETE FROM laslog.invitation_grant_snapshots WHERE scope_type='WORK' AND scope_id=root;
 DELETE FROM laslog.visitor_access_assignments WHERE scope_type='WORK' AND scope_id=root;
 FOREACH table_name IN ARRAY ARRAY['work_file_uses','work_attributions','work_attribution_requests','work_files','work_deletion_requests'] LOOP
  EXECUTE format('SELECT count(*) FROM laslog.%I WHERE work_id=$1',table_name) INTO expected USING root;
  EXECUTE format('DELETE FROM laslog.%I WHERE work_id=$1',table_name) USING root;GET DIAGNOSTICS changed=ROW_COUNT;
  IF changed<>expected THEN RAISE EXCEPTION 'Incomplete work purge: %',table_name;END IF;total:=total+changed;
 END LOOP;
 DELETE FROM laslog.works WHERE work_id=root;GET DIAGNOSTICS changed=ROW_COUNT;total:=total+changed;
 IF EXISTS(SELECT 1 FROM laslog.works WHERE work_id=root) THEN RAISE EXCEPTION 'Incomplete work root';END IF;RETURN total;
END;$$;
REVOKE ALL ON FUNCTION laslog.purge_work_contents(uuid) FROM PUBLIC;
CREATE FUNCTION laslog.purge_suppressed_work(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE total integer;
BEGIN
 PERFORM singleton FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
 IF NOT FOUND OR NOT EXISTS(SELECT 1 FROM laslog.work_suppression_roots WHERE work_id=root AND scope_version=1) THEN RAISE EXCEPTION 'Verified WORK root required';END IF;
 INSERT INTO laslog.work_purge_context VALUES(txid_current(),root) ON CONFLICT DO NOTHING;total:=laslog.purge_work_contents(root);
 INSERT INTO laslog.work_deletion_tombstones SELECT work_id,owner_type,deleted_at,audit_id FROM laslog.work_suppression_roots WHERE work_id=root ON CONFLICT DO NOTHING;
 IF NOT EXISTS(SELECT 1 FROM laslog.work_deletion_tombstones t JOIN laslog.work_suppression_roots s USING(work_id,owner_type,deleted_at,audit_id) WHERE t.work_id=root) THEN RAISE EXCEPTION 'Conflicting WORK tombstone';END IF;
 DELETE FROM laslog.work_purge_context WHERE transaction_id=txid_current() AND work_id=root;RETURN total;
END;$$;
CREATE FUNCTION laslog.purge_work_draft(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE total integer;
BEGIN
 PERFORM work_id FROM laslog.works WHERE work_id=root AND state='DRAFT' AND NOT ever_published FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION 'Only never-published draft can be directly deleted';END IF;
 INSERT INTO laslog.work_purge_context VALUES(txid_current(),root);total:=laslog.purge_work_contents(root);DELETE FROM laslog.work_purge_context WHERE transaction_id=txid_current() AND work_id=root;RETURN total;
END;$$;
CREATE FUNCTION laslog.purge_project_works(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE work uuid;total integer:=0;
BEGIN
 IF NOT EXISTS(SELECT 1 FROM laslog.project_suppression_roots WHERE project_id=root AND scope_version=1) THEN RAISE EXCEPTION 'Verified PROJECT root required';END IF;
 FOR work IN SELECT work_id FROM laslog.works WHERE project_id=root ORDER BY work_id FOR UPDATE LOOP
  INSERT INTO laslog.work_purge_context VALUES(txid_current(),work);total:=total+laslog.purge_work_contents(work);DELETE FROM laslog.work_purge_context WHERE transaction_id=txid_current() AND work_id=work;
 END LOOP;RETURN total;
END;$$;
CREATE FUNCTION laslog.purge_personal_works(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE work uuid;total integer:=0;
BEGIN
 PERFORM singleton FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
 IF NOT FOUND OR NOT EXISTS(SELECT 1 FROM laslog.personal_work_suppression_roots WHERE principal_id=root AND scope_version=1) THEN RAISE EXCEPTION 'Verified PRINCIPAL_WORKS root required';END IF;
 FOR work IN SELECT work_id FROM laslog.works WHERE owner_type='PERSONAL' AND owner_principal_id=root ORDER BY work_id FOR UPDATE LOOP
  INSERT INTO laslog.work_purge_context VALUES(txid_current(),work);total:=total+laslog.purge_work_contents(work);DELETE FROM laslog.work_purge_context WHERE transaction_id=txid_current() AND work_id=work;
 END LOOP;RETURN total;
END;$$;

CREATE OR REPLACE FUNCTION laslog.purge_suppressed_project(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE table_name text;affected integer;remaining integer;total integer:=0;
 manifest text[]:=ARRAY['works','project_role_assignments','project_administrator_assignments','project_administrator_capabilities','project_member_invitations','project_memberships','project_owners','project_owner_proposals','project_roles','project_operations','project_deletion_requests'];
BEGIN
 PERFORM singleton FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
 IF NOT FOUND OR NOT EXISTS(SELECT 1 FROM laslog.project_suppression_roots WHERE project_id=root AND scope_version=1) THEN RAISE EXCEPTION 'Verified PROJECT suppression root required';END IF;
 FOR table_name IN SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='laslog' AND c.relkind IN('r','p') AND EXISTS(SELECT 1 FROM pg_attribute a WHERE a.attrelid=c.oid AND NOT a.attisdropped AND a.attname='project_id') LOOP
  IF NOT table_name=ANY(manifest||ARRAY['projects','project_suppression_roots','project_deletion_tombstones','project_purge_context','project_changes','project_visibility_events','project_owner_consent_evidence']) THEN RAISE EXCEPTION 'Unregistered project deletion owner: %',table_name;END IF;
 END LOOP;
 IF EXISTS(SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='laslog' AND c.relkind IN('r','p') AND c.relname NOT IN('visitor_access_assignments','invitation_grant_snapshots') AND EXISTS(SELECT 1 FROM pg_attribute a WHERE a.attrelid=c.oid AND NOT a.attisdropped AND a.attname='scope_id') AND EXISTS(SELECT 1 FROM pg_attribute a WHERE a.attrelid=c.oid AND NOT a.attisdropped AND a.attname='scope_type')) THEN RAISE EXCEPTION 'Unregistered scoped project deletion owner';END IF;
 INSERT INTO laslog.project_purge_context VALUES(txid_current(),root);
 total:=laslog.purge_project_works(root);
 UPDATE laslog.onboarding_invitations SET state='REVOKED',revoked_at=COALESCE(revoked_at,(SELECT deleted_at FROM laslog.project_suppression_roots WHERE project_id=root)) WHERE state='ACTIVE' AND invitation_id IN(SELECT invitation_id FROM laslog.invitation_grant_snapshots WHERE scope_type='PROJECT' AND scope_id=root);
 DELETE FROM laslog.invitation_assignment_sources WHERE assignment_id IN(SELECT assignment_id FROM laslog.visitor_access_assignments WHERE scope_type='PROJECT' AND scope_id=root);
 DELETE FROM laslog.visitor_assignment_changes WHERE assignment_id IN(SELECT assignment_id FROM laslog.visitor_access_assignments WHERE scope_type='PROJECT' AND scope_id=root);
 DELETE FROM laslog.invitation_grant_snapshots WHERE scope_type='PROJECT' AND scope_id=root;
 DELETE FROM laslog.visitor_access_assignments WHERE scope_type='PROJECT' AND scope_id=root;
 DELETE FROM laslog.project_owner_responses WHERE proposal_id IN(SELECT proposal_id FROM laslog.project_owner_proposals WHERE project_id=root);
 DELETE FROM laslog.project_role_capabilities WHERE role_id IN(SELECT role_id FROM laslog.project_roles WHERE project_id=root);
 INSERT INTO laslog.business_text_context(transaction_id,relation_name,field_name,record_id) SELECT txid_current(),'project_operation_keys','fingerprint',k.operation_id FROM laslog.project_operation_keys k JOIN laslog.project_operations o USING(operation_id) WHERE o.project_id=root AND k.fingerprint IS NOT NULL ON CONFLICT DO NOTHING;
 UPDATE laslog.project_operation_keys SET fingerprint=NULL,fingerprint_erased=true WHERE fingerprint IS NOT NULL AND operation_id IN(SELECT operation_id FROM laslog.project_operations WHERE project_id=root);
 DELETE FROM laslog.business_text_context WHERE transaction_id=txid_current() AND relation_name='project_operation_keys' AND field_name='fingerprint' AND record_id IN(SELECT operation_id FROM laslog.project_operations WHERE project_id=root);
 FOREACH table_name IN ARRAY manifest LOOP
  EXECUTE format('DELETE FROM laslog.%I WHERE project_id=$1',table_name) USING root;GET DIAGNOSTICS affected=ROW_COUNT;total:=total+affected;
  EXECUTE format('SELECT count(*) FROM laslog.%I WHERE project_id=$1',table_name) INTO remaining USING root;IF remaining<>0 THEN RAISE EXCEPTION 'Incomplete project deletion owner: %',table_name;END IF;
 END LOOP;
 DELETE FROM laslog.projects WHERE project_id=root;
 IF EXISTS(SELECT 1 FROM laslog.projects WHERE project_id=root) OR EXISTS(SELECT 1 FROM laslog.visitor_access_assignments WHERE scope_type='PROJECT' AND scope_id=root) OR EXISTS(SELECT 1 FROM laslog.invitation_grant_snapshots WHERE scope_type='PROJECT' AND scope_id=root) THEN RAISE EXCEPTION 'Incomplete PROJECT purge';END IF;
 DELETE FROM laslog.project_purge_context WHERE transaction_id=txid_current();
 INSERT INTO laslog.project_deletion_tombstones SELECT project_id,deleted_at,audit_id FROM laslog.project_suppression_roots WHERE project_id=root ON CONFLICT DO NOTHING;
 IF NOT EXISTS(SELECT 1 FROM laslog.project_deletion_tombstones t JOIN laslog.project_suppression_roots s USING(project_id,deleted_at,audit_id) WHERE t.project_id=root) THEN RAISE EXCEPTION 'Missing or conflicting project tombstone';END IF;RETURN total;
END;$$;

CREATE FUNCTION laslog.purge_work_retained_business(at_time timestamptz,batch integer) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE records uuid[];changed integer;total integer:=0;relation text;
BEGIN
 IF batch<1 OR batch>100 OR at_time IS NULL THEN RAISE EXCEPTION 'Invalid work retention batch';END IF;
 PERFORM singleton FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;IF NOT FOUND THEN RAISE EXCEPTION 'Missing work retention gate';END IF;
 FOREACH relation IN ARRAY ARRAY['work_changes','work_consent_evidence'] LOOP
  EXECUTE format('SELECT array_agg(event_id) FROM(SELECT event_id FROM laslog.%I WHERE retain_until<=$1 ORDER BY retain_until,event_id LIMIT $2 FOR UPDATE SKIP LOCKED) selected',relation) INTO records USING at_time,batch;
  INSERT INTO laslog.work_retention_context SELECT txid_current(),relation,id FROM unnest(records) id;
  EXECUTE format('DELETE FROM laslog.%I WHERE event_id=ANY($1)',relation) USING records;GET DIAGNOSTICS changed=ROW_COUNT;
  IF changed<>COALESCE(cardinality(records),0) THEN RAISE EXCEPTION 'Incomplete retained work evidence';END IF;total:=total+changed;
 END LOOP;
 SELECT array_agg(operation_id) INTO records FROM(SELECT operation_id FROM laslog.work_operation_keys WHERE fingerprint IS NOT NULL AND replay_until<=at_time ORDER BY replay_until,operation_id LIMIT batch FOR UPDATE SKIP LOCKED) selected;
 UPDATE laslog.work_operation_keys SET fingerprint=NULL WHERE operation_id=ANY(records);GET DIAGNOSTICS changed=ROW_COUNT;IF changed<>COALESCE(cardinality(records),0) THEN RAISE EXCEPTION 'Incomplete work fingerprint erasure';END IF;total:=total+changed;
 SELECT array_agg(operation_id) INTO records FROM(SELECT operation_id FROM laslog.work_operations WHERE retain_until<=at_time ORDER BY retain_until,operation_id LIMIT batch FOR UPDATE SKIP LOCKED) selected;
 UPDATE laslog.work_operation_keys SET operation_id=NULL,fingerprint=NULL WHERE operation_id=ANY(records);
 DELETE FROM laslog.work_operations WHERE operation_id=ANY(records);GET DIAGNOSTICS changed=ROW_COUNT;IF changed<>COALESCE(cardinality(records),0) THEN RAISE EXCEPTION 'Incomplete work receipt retention';END IF;total:=total+changed;
 SELECT array_agg(request_id) INTO records FROM(SELECT r.request_id FROM laslog.work_attribution_requests r WHERE r.state<>'PENDING' AND ((r.ended_at AT TIME ZONE 'UTC')+interval '2 years') AT TIME ZONE 'UTC'<=at_time AND NOT EXISTS(SELECT 1 FROM laslog.work_attributions a WHERE a.accepted_request_id=r.request_id) ORDER BY r.ended_at,r.request_id LIMIT batch FOR UPDATE OF r SKIP LOCKED) selected;
 DELETE FROM laslog.work_attribution_requests WHERE request_id=ANY(records);GET DIAGNOSTICS changed=ROW_COUNT;IF changed<>COALESCE(cardinality(records),0) THEN RAISE EXCEPTION 'Incomplete ended consent retention';END IF;total:=total+changed;
 DELETE FROM laslog.work_retention_context WHERE transaction_id=txid_current();RETURN total;
END;$$;
ALTER FUNCTION laslog.purge_business_text(timestamptz,integer) RENAME TO purge_business_text_v51;
CREATE FUNCTION laslog.purge_business_text(at_time timestamptz,batch integer) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$ BEGIN
 RETURN laslog.purge_business_text_v51(at_time,batch)+laslog.purge_work_retained_business(at_time,batch);
END;$$;
