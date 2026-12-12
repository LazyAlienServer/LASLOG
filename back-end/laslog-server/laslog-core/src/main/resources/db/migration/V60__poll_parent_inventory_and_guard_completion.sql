CREATE FUNCTION laslog.purge_poll_contents(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE expected integer;changed integer;total integer:=0;relation_name text;
BEGIN
 IF NOT EXISTS(SELECT 1 FROM laslog.poll_purge_context WHERE transaction_id=txid_current() AND poll_id=root) THEN RAISE EXCEPTION 'Exact poll purge context required';END IF;
 FOR relation_name IN SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='laslog' AND c.relkind IN('r','p') AND EXISTS(SELECT 1 FROM pg_attribute a WHERE a.attrelid=c.oid AND NOT a.attisdropped AND a.attname='poll_id') LOOP
  IF NOT relation_name=ANY(ARRAY['polls','poll_options','poll_ballots','poll_ballot_choices','poll_operations','poll_changes','poll_investigation_access','poll_purge_context','poll_files','poll_deidentified_ballots','poll_deidentified_choices','poll_deidentified_audit_ballots','poll_deidentified_audit_choices']) THEN RAISE EXCEPTION 'Unregistered poll deletion owner: %',relation_name;END IF;
 END LOOP;
 SELECT count(*) INTO expected FROM laslog.content_files WHERE owner_kind='POLL' AND owner_id=root;
 INSERT INTO laslog.content_file_deletions(store_id,file_id,expected_size,expected_sha256,created_at,retry_at)
 SELECT store_id,file_id,size,sha256,clock_timestamp(),clock_timestamp() FROM laslog.content_files WHERE owner_kind='POLL' AND owner_id=root
 ON CONFLICT(store_id,file_id) DO UPDATE SET retry_at=LEAST(laslog.content_file_deletions.retry_at,EXCLUDED.retry_at)
 WHERE laslog.content_file_deletions.expected_size=EXCLUDED.expected_size AND laslog.content_file_deletions.expected_sha256=EXCLUDED.expected_sha256;
 GET DIAGNOSTICS changed=ROW_COUNT;IF changed<>expected THEN RAISE EXCEPTION 'Required poll file deletion intents missing';END IF;
 UPDATE laslog.onboarding_invitations SET state='REVOKED',revoked_at=COALESCE(revoked_at,clock_timestamp()) WHERE state='ACTIVE' AND invitation_id IN(SELECT invitation_id FROM laslog.invitation_grant_snapshots WHERE scope_type='POLL' AND scope_id=root);
 DELETE FROM laslog.invitation_assignment_sources WHERE assignment_id IN(SELECT assignment_id FROM laslog.visitor_access_assignments WHERE scope_type='POLL' AND scope_id=root);
 DELETE FROM laslog.visitor_assignment_changes WHERE assignment_id IN(SELECT assignment_id FROM laslog.visitor_access_assignments WHERE scope_type='POLL' AND scope_id=root);
 DELETE FROM laslog.invitation_grant_snapshots WHERE scope_type='POLL' AND scope_id=root;
 DELETE FROM laslog.visitor_access_assignments WHERE scope_type='POLL' AND scope_id=root;
 DELETE FROM laslog.poll_files WHERE poll_id=root;DELETE FROM laslog.content_files WHERE owner_kind='POLL' AND owner_id=root;
 DELETE FROM laslog.poll_ballot_choices WHERE poll_id=root;DELETE FROM laslog.poll_ballots WHERE poll_id=root;
 DELETE FROM laslog.poll_deidentified_choices WHERE poll_id=root;DELETE FROM laslog.poll_deidentified_ballots WHERE poll_id=root;
 DELETE FROM laslog.poll_deidentified_audit_choices WHERE poll_id=root;DELETE FROM laslog.poll_deidentified_audit_ballots WHERE poll_id=root;
 DELETE FROM laslog.poll_options WHERE poll_id=root;
 UPDATE laslog.poll_operation_keys SET operation_id=NULL,fingerprint=NULL WHERE operation_id IN(SELECT operation_id FROM laslog.poll_operations WHERE poll_id=root);
 DELETE FROM laslog.poll_operations WHERE poll_id=root;
 -- Parent-policy audit events remain until their governed expiry; they contain no ballot selection.
 DELETE FROM laslog.polls WHERE poll_id=root;GET DIAGNOSTICS changed=ROW_COUNT;total:=total+changed;
 IF EXISTS(SELECT 1 FROM laslog.polls WHERE poll_id=root) OR EXISTS(SELECT 1 FROM laslog.content_files WHERE owner_kind='POLL' AND owner_id=root) THEN RAISE EXCEPTION 'Incomplete poll descendant purge';END IF;
 RETURN total;
END;$$;
CREATE OR REPLACE FUNCTION laslog.purge_parent_polls(kind text,parent uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE root uuid;total integer:=0;
BEGIN
 IF kind='SERVER' THEN IF NOT EXISTS(SELECT 1 FROM laslog.server_suppression_roots WHERE server_id=parent AND scope_version=1) THEN RAISE EXCEPTION 'Verified server root required';END IF;
 ELSIF kind='PROJECT' THEN IF NOT EXISTS(SELECT 1 FROM laslog.project_suppression_roots WHERE project_id=parent AND scope_version=1) THEN RAISE EXCEPTION 'Verified project root required';END IF;
 ELSE RAISE EXCEPTION 'No platform poll deletion root';END IF;
 FOR root IN SELECT poll_id FROM laslog.polls WHERE (kind='SERVER' AND server_id=parent) OR(kind='PROJECT' AND project_id=parent) ORDER BY poll_id FOR UPDATE LOOP
  INSERT INTO laslog.poll_purge_context VALUES(txid_current(),root);total:=total+laslog.purge_poll_contents(root);
  DELETE FROM laslog.poll_purge_context WHERE transaction_id=txid_current() AND poll_id=root;
 END LOOP;RETURN total;
END;$$;
CREATE OR REPLACE FUNCTION laslog.delete_poll_draft(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$ DECLARE changed integer;BEGIN
 PERFORM poll_id FROM laslog.polls WHERE poll_id=root AND state='DRAFT' AND NOT ever_opened AND NOT EXISTS(SELECT 1 FROM laslog.poll_ballots WHERE poll_id=root) FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION 'Only a never-opened ballot-free draft can be deleted';END IF;
 INSERT INTO laslog.poll_purge_context VALUES(txid_current(),root);changed:=laslog.purge_poll_contents(root);
 DELETE FROM laslog.poll_purge_context WHERE transaction_id=txid_current() AND poll_id=root;RETURN changed;
END;$$;
REVOKE ALL ON FUNCTION laslog.purge_poll_contents(uuid) FROM PUBLIC;
CREATE FUNCTION laslog.poll_shared_blob_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF OLD.owner_kind='POLL' AND EXISTS(SELECT 1 FROM laslog.polls WHERE poll_id=OLD.owner_id AND ever_opened) AND NOT EXISTS(SELECT 1 FROM laslog.poll_purge_context WHERE transaction_id=txid_current() AND poll_id=OLD.owner_id) THEN RAISE EXCEPTION 'Opened poll attachment inventory is immutable';END IF;
 IF TG_OP='DELETE' THEN RETURN OLD;ELSE RETURN NEW;END IF;
END;$$;
CREATE TRIGGER poll_shared_blob_immutable BEFORE UPDATE OR DELETE ON laslog.content_files FOR EACH ROW EXECUTE FUNCTION laslog.poll_shared_blob_guard();
-- Hard-cutoff unlink authorization is tied to the exact poll and original cutoff, not a generic event-edit flag.
CREATE FUNCTION laslog.poll_access_unlink_allowed(event uuid,root uuid) RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
 SELECT EXISTS(SELECT 1 FROM laslog.poll_lifecycle_context c WHERE c.transaction_id=txid_current() AND c.kind='ACCESS_UNLINK' AND c.record_id=event)
 AND EXISTS(SELECT 1 FROM laslog.poll_lifecycle_context c WHERE c.transaction_id=txid_current() AND c.kind='DEIDENTIFY' AND c.record_id=root)
 AND laslog.poll_hard_cutoff(root) IS NOT NULL
$$;
CREATE OR REPLACE FUNCTION laslog.poll_evidence_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='DELETE' AND (EXISTS(SELECT 1 FROM laslog.poll_retention_context WHERE transaction_id=txid_current() AND record_id=OLD.event_id) OR EXISTS(SELECT 1 FROM laslog.poll_purge_context WHERE transaction_id=txid_current() AND poll_id=OLD.poll_id)) THEN RETURN OLD;END IF;
 IF TG_OP='UPDATE' AND TG_TABLE_NAME='poll_investigation_access' AND NEW.poll_id IS NULL AND NEW.subject_id IS NULL AND NEW.reason IS NULL AND (to_jsonb(NEW)-ARRAY['poll_id','subject_id','reason'])=(to_jsonb(OLD)-ARRAY['poll_id','subject_id','reason']) AND laslog.poll_access_unlink_allowed(OLD.event_id,OLD.poll_id) THEN RETURN NEW;END IF;
 RAISE EXCEPTION 'Immutable poll evidence';
END;$$;
CREATE OR REPLACE FUNCTION laslog.poll_platform_audit_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='DELETE' AND laslog.retention_delete_allowed(to_jsonb(OLD)) THEN RETURN OLD;END IF;
 IF TG_OP='UPDATE' AND OLD.action='POLL_PROTECTED_INVESTIGATED' AND NEW.target_id IS NULL AND NEW.before_relationship IS NULL AND NEW.after_relationship IS NULL AND (to_jsonb(NEW)-ARRAY['target_id','before_relationship','after_relationship'])=(to_jsonb(OLD)-ARRAY['target_id','before_relationship','after_relationship']) AND laslog.poll_access_unlink_allowed(OLD.event_id,OLD.target_id) THEN RETURN NEW;END IF;
 RAISE EXCEPTION 'Platform audit is append-only';
END;$$;
ALTER TABLE laslog.polls ADD COLUMN notify_eligible boolean NOT NULL DEFAULT false;
