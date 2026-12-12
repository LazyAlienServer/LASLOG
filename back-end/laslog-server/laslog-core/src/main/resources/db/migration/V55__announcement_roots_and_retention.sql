CREATE FUNCTION laslog.purge_announcement_contents(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE total integer:=0;
BEGIN
 IF NOT EXISTS(SELECT 1 FROM laslog.announcement_purge_context WHERE transaction_id=txid_current() AND announcement_id=root) THEN RAISE EXCEPTION 'Exact announcement purge context required';END IF;
 INSERT INTO laslog.content_file_deletions(store_id,file_id,expected_size,expected_sha256,created_at,retry_at) SELECT c.store_id,c.file_id,c.size,c.sha256,clock_timestamp(),clock_timestamp() FROM laslog.content_files c JOIN laslog.announcement_files f USING(file_id) WHERE f.announcement_id=root ON CONFLICT(store_id,file_id) DO NOTHING;
 UPDATE laslog.onboarding_invitations SET state='REVOKED',revoked_at=COALESCE(revoked_at,clock_timestamp()) WHERE state='ACTIVE' AND invitation_id IN(SELECT invitation_id FROM laslog.invitation_grant_snapshots WHERE scope_type='ANNOUNCEMENT' AND scope_id=root);
 DELETE FROM laslog.invitation_assignment_sources WHERE assignment_id IN(SELECT assignment_id FROM laslog.visitor_access_assignments WHERE scope_type='ANNOUNCEMENT' AND scope_id=root);
 DELETE FROM laslog.visitor_assignment_changes WHERE assignment_id IN(SELECT assignment_id FROM laslog.visitor_access_assignments WHERE scope_type='ANNOUNCEMENT' AND scope_id=root);
 DELETE FROM laslog.invitation_grant_snapshots WHERE scope_type='ANNOUNCEMENT' AND scope_id=root;
 DELETE FROM laslog.visitor_access_assignments WHERE scope_type='ANNOUNCEMENT' AND scope_id=root;
 DELETE FROM laslog.announcement_draft_files WHERE announcement_id=root;
 DELETE FROM laslog.announcement_revision_files WHERE announcement_id=root;
 DELETE FROM laslog.announcement_acknowledgements WHERE announcement_id=root;
 UPDATE laslog.announcements SET current_revision=NULL WHERE announcement_id=root;
 DELETE FROM laslog.announcement_drafts WHERE announcement_id=root;
 DELETE FROM laslog.announcement_revisions WHERE announcement_id=root;
 DELETE FROM laslog.announcement_files WHERE announcement_id=root;
 DELETE FROM laslog.content_files WHERE owner_kind='ANNOUNCEMENT' AND owner_id=root;
 UPDATE laslog.announcement_operation_keys SET operation_id=NULL,fingerprint=NULL WHERE operation_id IN(SELECT operation_id FROM laslog.announcement_operations WHERE announcement_id=root);
 DELETE FROM laslog.announcement_operations WHERE announcement_id=root;
 DELETE FROM laslog.announcements WHERE announcement_id=root;GET DIAGNOSTICS total=ROW_COUNT;RETURN total;
END;$$;
CREATE FUNCTION laslog.purge_parent_announcements(kind text,parent uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE root uuid;total integer:=0;
BEGIN
 IF kind='SERVER' THEN IF NOT EXISTS(SELECT 1 FROM laslog.server_suppression_roots WHERE server_id=parent AND scope_version=1) THEN RAISE EXCEPTION 'Verified server root required';END IF;
 ELSIF kind='PROJECT' THEN IF NOT EXISTS(SELECT 1 FROM laslog.project_suppression_roots WHERE project_id=parent AND scope_version=1) THEN RAISE EXCEPTION 'Verified project root required';END IF;
 ELSE RAISE EXCEPTION 'No platform announcement deletion root';END IF;
 FOR root IN SELECT announcement_id FROM laslog.announcements WHERE (kind='SERVER' AND server_id=parent) OR(kind='PROJECT' AND project_id=parent) ORDER BY announcement_id FOR UPDATE LOOP
  INSERT INTO laslog.announcement_purge_context VALUES(txid_current(),root);total:=total+laslog.purge_announcement_contents(root);DELETE FROM laslog.announcement_purge_context WHERE transaction_id=txid_current() AND announcement_id=root;
 END LOOP;RETURN total;
END;$$;
-- Extend exact owner manifests and execute descendant cleanup before deleting parent rows.
DO $$ DECLARE definition text; BEGIN
 SELECT pg_get_functiondef('laslog.purge_suppressed_server(uuid)'::regprocedure) INTO definition;
 definition:=replace(definition,'ARRAY[''managed_servers''','ARRAY[''announcements'',''managed_servers''');
 definition:=replace(definition,'    INSERT INTO laslog.server_purge_context VALUES(txid_current(),root);','    INSERT INTO laslog.server_purge_context VALUES(txid_current(),root); total:=total+laslog.purge_parent_announcements(''SERVER'',root);');
 EXECUTE definition;
 SELECT pg_get_functiondef('laslog.purge_suppressed_project(uuid)'::regprocedure) INTO definition;
 definition:=replace(definition,'ARRAY[''projects''','ARRAY[''announcements'',''projects''');
 definition:=replace(definition,'total:=laslog.purge_project_works(root);','total:=laslog.purge_project_works(root)+laslog.purge_parent_announcements(''PROJECT'',root);');
 EXECUTE definition;
END;$$;
REVOKE ALL ON FUNCTION laslog.purge_announcement_contents(uuid),laslog.purge_parent_announcements(text,uuid) FROM PUBLIC;
CREATE FUNCTION laslog.purge_announcement_retention(at_time timestamptz,batch integer) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE ids uuid[];roots uuid[];root uuid;total integer:=0;changed integer;
BEGIN
 IF batch<1 OR batch>100 OR at_time IS NULL THEN RAISE EXCEPTION 'Invalid announcement retention batch';END IF;
 PERFORM singleton FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
 SELECT array_agg(revision_id) INTO ids FROM(SELECT revision_id FROM laslog.announcement_revisions WHERE retain_until<=at_time ORDER BY retain_until,revision_id LIMIT batch FOR UPDATE SKIP LOCKED) selected;
 INSERT INTO laslog.announcement_retention_context SELECT txid_current(),id FROM unnest(ids) id;
 SELECT array_agg(DISTINCT announcement_id) INTO roots FROM laslog.announcement_revisions WHERE revision_id=ANY(ids);
 UPDATE laslog.announcements SET current_revision=NULL WHERE state='WITHDRAWN' AND current_revision=ANY(ids);
 DELETE FROM laslog.announcement_revision_files WHERE revision_id=ANY(ids);
 DELETE FROM laslog.announcement_acknowledgements WHERE revision_id=ANY(ids);
 DELETE FROM laslog.announcement_revisions WHERE revision_id=ANY(ids);GET DIAGNOSTICS changed=ROW_COUNT;total:=total+changed;
 FOR root IN SELECT unnest(roots) LOOP total:=total+laslog.discard_announcement_unreferenced(root,at_time);END LOOP;
 DELETE FROM laslog.announcement_acknowledgements WHERE (revision_id,principal_id) IN(SELECT revision_id,principal_id FROM laslog.announcement_acknowledgements WHERE retain_until<=at_time ORDER BY retain_until,revision_id,principal_id LIMIT batch FOR UPDATE SKIP LOCKED);
 SELECT array_agg(event_id) INTO ids FROM(SELECT event_id FROM laslog.announcement_changes WHERE retain_until<=at_time ORDER BY retain_until,event_id LIMIT batch FOR UPDATE SKIP LOCKED) selected;
 INSERT INTO laslog.announcement_retention_context SELECT txid_current(),id FROM unnest(ids) id ON CONFLICT DO NOTHING;
 DELETE FROM laslog.announcement_changes WHERE event_id=ANY(ids);GET DIAGNOSTICS changed=ROW_COUNT;total:=total+changed;
 UPDATE laslog.announcement_operation_keys SET fingerprint=NULL WHERE (actor_id,key_digest) IN(SELECT actor_id,key_digest FROM laslog.announcement_operation_keys WHERE fingerprint IS NOT NULL AND replay_until<=at_time ORDER BY replay_until,actor_id,key_digest LIMIT batch FOR UPDATE SKIP LOCKED);
 SELECT array_agg(operation_id) INTO ids FROM(SELECT operation_id FROM laslog.announcement_operations WHERE retain_until<=at_time ORDER BY retain_until,operation_id LIMIT batch FOR UPDATE SKIP LOCKED) selected;
 UPDATE laslog.announcement_operation_keys SET operation_id=NULL WHERE operation_id=ANY(ids);
 DELETE FROM laslog.announcement_operations WHERE operation_id=ANY(ids);GET DIAGNOSTICS changed=ROW_COUNT;total:=total+changed;
 DELETE FROM laslog.announcement_retention_context WHERE transaction_id=txid_current();RETURN total;
END;$$;
ALTER FUNCTION laslog.purge_business_text(timestamptz,integer) RENAME TO purge_business_text_v54;
CREATE FUNCTION laslog.purge_business_text(at_time timestamptz,batch integer) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$ BEGIN
 RETURN laslog.purge_business_text_v54(at_time,batch)+laslog.purge_announcement_retention(at_time,batch);
END;$$;
CREATE FUNCTION laslog.delete_announcement_draft(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$ DECLARE changed integer;BEGIN
 PERFORM announcement_id FROM laslog.announcements WHERE announcement_id=root AND state='DRAFT' AND NOT ever_published FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION 'Only a never-published announcement draft can be deleted';END IF;
 INSERT INTO laslog.announcement_purge_context VALUES(txid_current(),root);changed:=laslog.purge_announcement_contents(root);
 DELETE FROM laslog.announcement_purge_context WHERE transaction_id=txid_current() AND announcement_id=root;RETURN changed;
END;$$;
CREATE FUNCTION laslog.anchor_withdrawn_announcement(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE cutoff timestamptz;at_time timestamptz;changed integer;
BEGIN
 SELECT withdrawn_at,((withdrawn_at AT TIME ZONE 'UTC')+interval '2 years') AT TIME ZONE 'UTC' INTO at_time,cutoff FROM laslog.announcements WHERE announcement_id=root AND state='WITHDRAWN' FOR UPDATE;
 IF cutoff IS NULL THEN RAISE EXCEPTION 'Exact withdrawn announcement required';END IF;
 INSERT INTO laslog.announcement_retention_context SELECT txid_current(),revision_id FROM laslog.announcement_revisions WHERE announcement_id=root ON CONFLICT DO NOTHING;
 UPDATE laslog.announcement_revisions SET ended_at=COALESCE(ended_at,at_time),retain_until=GREATEST(retain_until,cutoff) WHERE announcement_id=root;
 GET DIAGNOSTICS changed=ROW_COUNT;
 UPDATE laslog.announcement_acknowledgements SET retain_until=GREATEST(retain_until,cutoff) WHERE announcement_id=root;
 DELETE FROM laslog.announcement_retention_context WHERE transaction_id=txid_current();RETURN changed;
END;$$;
CREATE OR REPLACE FUNCTION laslog.announcement_evidence_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='DELETE' AND (EXISTS(SELECT 1 FROM laslog.announcement_purge_context WHERE transaction_id=txid_current() AND announcement_id=OLD.announcement_id)
 OR EXISTS(SELECT 1 FROM laslog.announcement_retention_context WHERE transaction_id=txid_current() AND record_id=COALESCE(to_jsonb(OLD)->>'revision_id',to_jsonb(OLD)->>'event_id')::uuid)) THEN RETURN OLD;END IF;
 IF TG_OP='UPDATE' AND TG_TABLE_NAME='announcement_revisions' AND (to_jsonb(NEW)-ARRAY['ended_at','retain_until'])=(to_jsonb(OLD)-ARRAY['ended_at','retain_until']) THEN
  IF OLD.ended_at IS NULL AND NEW.ended_at IS NOT NULL THEN RETURN NEW;END IF;
  IF EXISTS(SELECT 1 FROM laslog.announcement_retention_context WHERE transaction_id=txid_current() AND record_id=OLD.revision_id) AND NEW.ended_at IS NOT NULL AND NEW.retain_until>=OLD.retain_until THEN RETURN NEW;END IF;
 END IF;RAISE EXCEPTION 'Announcement evidence is immutable';
END;$$;
REVOKE ALL ON FUNCTION laslog.anchor_withdrawn_announcement(uuid) FROM PUBLIC;
CREATE OR REPLACE FUNCTION laslog.reject_scoped_root_purge_change() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='DELETE' AND (laslog.project_purge_allowed(to_jsonb(OLD)) OR laslog.server_purge_allowed(to_jsonb(OLD)) OR laslog.work_purge_allowed(to_jsonb(OLD)) OR EXISTS(SELECT 1 FROM laslog.announcement_purge_context c WHERE c.transaction_id=txid_current() AND ((to_jsonb(OLD)->>'scope_type'='ANNOUNCEMENT' AND to_jsonb(OLD)->>'scope_id'=c.announcement_id::text) OR EXISTS(SELECT 1 FROM laslog.visitor_access_assignments a WHERE a.assignment_id::text=to_jsonb(OLD)->>'assignment_id' AND a.scope_type='ANNOUNCEMENT' AND a.scope_id=c.announcement_id)))) THEN RETURN OLD;END IF;
 RAISE EXCEPTION 'Scoped evidence is immutable outside verified root deletion';
END;$$;
ALTER TABLE laslog.announcement_files ALTER COLUMN uploader_id DROP NOT NULL;
CREATE FUNCTION laslog.erase_deleted_announcement_uploader() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 UPDATE laslog.announcement_files SET uploader_id=NULL WHERE uploader_id IN(SELECT principal_id FROM laslog.platform_principals WHERE issuer=NEW.issuer AND subject=NEW.subject);RETURN NEW;
END;$$;
CREATE TRIGGER announcement_deleted_uploader AFTER INSERT ON laslog.project_trusted_deleted_subjects FOR EACH ROW EXECUTE FUNCTION laslog.erase_deleted_announcement_uploader();
UPDATE laslog.announcement_files SET uploader_id=NULL WHERE uploader_id IN(SELECT p.principal_id FROM laslog.platform_principals p JOIN laslog.project_trusted_deleted_subjects t USING(issuer,subject));
CREATE TRIGGER announcement_revision_files_immutable BEFORE UPDATE OR DELETE ON laslog.announcement_revision_files FOR EACH ROW EXECUTE FUNCTION laslog.announcement_evidence_guard();
CREATE FUNCTION laslog.announcement_ack_identity_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='UPDATE' AND (NEW.announcement_id,NEW.revision_id,NEW.principal_id,NEW.acknowledged_at) IS DISTINCT FROM(OLD.announcement_id,OLD.revision_id,OLD.principal_id,OLD.acknowledged_at) THEN RAISE EXCEPTION 'Immutable acknowledgement identity';END IF;RETURN NEW;
END;$$;
CREATE TRIGGER announcement_ack_identity_immutable BEFORE UPDATE ON laslog.announcement_acknowledgements FOR EACH ROW EXECUTE FUNCTION laslog.announcement_ack_identity_guard();
