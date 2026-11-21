CREATE FUNCTION laslog.purge_parent_polls(kind text,parent uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE root uuid;total integer:=0;
BEGIN
 IF kind='SERVER' THEN IF NOT EXISTS(SELECT 1 FROM laslog.server_suppression_roots WHERE server_id=parent AND scope_version=1) THEN RAISE EXCEPTION 'Verified server root required';END IF;
 ELSIF kind='PROJECT' THEN IF NOT EXISTS(SELECT 1 FROM laslog.project_suppression_roots WHERE project_id=parent AND scope_version=1) THEN RAISE EXCEPTION 'Verified project root required';END IF;
 ELSE RAISE EXCEPTION 'No platform poll deletion root';END IF;
 FOR root IN SELECT poll_id FROM laslog.polls WHERE (kind='SERVER' AND server_id=parent) OR(kind='PROJECT' AND project_id=parent) ORDER BY poll_id FOR UPDATE LOOP
  INSERT INTO laslog.poll_purge_context VALUES(txid_current(),root);
  INSERT INTO laslog.content_file_deletions(store_id,file_id,expected_size,expected_sha256,created_at,retry_at) SELECT store_id,file_id,size,sha256,clock_timestamp(),clock_timestamp() FROM laslog.content_files WHERE owner_kind='POLL' AND owner_id=root ON CONFLICT(store_id,file_id) DO NOTHING;
  UPDATE laslog.onboarding_invitations SET state='REVOKED',revoked_at=COALESCE(revoked_at,clock_timestamp()) WHERE state='ACTIVE' AND invitation_id IN(SELECT invitation_id FROM laslog.invitation_grant_snapshots WHERE scope_type='POLL' AND scope_id=root);
  DELETE FROM laslog.invitation_assignment_sources WHERE assignment_id IN(SELECT assignment_id FROM laslog.visitor_access_assignments WHERE scope_type='POLL' AND scope_id=root);
  DELETE FROM laslog.visitor_assignment_changes WHERE assignment_id IN(SELECT assignment_id FROM laslog.visitor_access_assignments WHERE scope_type='POLL' AND scope_id=root);
  DELETE FROM laslog.invitation_grant_snapshots WHERE scope_type='POLL' AND scope_id=root;
  DELETE FROM laslog.visitor_access_assignments WHERE scope_type='POLL' AND scope_id=root;
  DELETE FROM laslog.poll_files WHERE poll_id=root;DELETE FROM laslog.content_files WHERE owner_kind='POLL' AND owner_id=root;
  DELETE FROM laslog.poll_ballot_choices WHERE poll_id=root;DELETE FROM laslog.poll_ballots WHERE poll_id=root;
  DELETE FROM laslog.poll_deidentified_choices WHERE poll_id=root;DELETE FROM laslog.poll_deidentified_ballots WHERE poll_id=root;
  DELETE FROM laslog.poll_options WHERE poll_id=root;
  UPDATE laslog.poll_operation_keys SET operation_id=NULL,fingerprint=NULL WHERE operation_id IN(SELECT operation_id FROM laslog.poll_operations WHERE poll_id=root);
  DELETE FROM laslog.poll_operations WHERE poll_id=root;
  DELETE FROM laslog.polls WHERE poll_id=root;total:=total+1;DELETE FROM laslog.poll_purge_context WHERE transaction_id=txid_current() AND poll_id=root;
 END LOOP;RETURN total;
END;$$;
DO $$ DECLARE definition text;BEGIN
 SELECT pg_get_functiondef('laslog.purge_suppressed_server(uuid)'::regprocedure) INTO definition;
 definition:=replace(definition,'ARRAY[''announcements'',''managed_servers''','ARRAY[''polls'',''announcements'',''managed_servers''');
 definition:=replace(definition,'total:=total+laslog.purge_parent_announcements(''SERVER'',root);','total:=total+laslog.purge_parent_announcements(''SERVER'',root)+laslog.purge_parent_polls(''SERVER'',root);');EXECUTE definition;
 SELECT pg_get_functiondef('laslog.purge_suppressed_project(uuid)'::regprocedure) INTO definition;
 definition:=replace(definition,'ARRAY[''announcements'',''projects''','ARRAY[''polls'',''announcements'',''projects''');
 definition:=replace(definition,'laslog.purge_parent_announcements(''PROJECT'',root);','laslog.purge_parent_announcements(''PROJECT'',root)+laslog.purge_parent_polls(''PROJECT'',root);');EXECUTE definition;
END;$$;
REVOKE ALL ON FUNCTION laslog.purge_parent_polls(text,uuid) FROM PUBLIC;
