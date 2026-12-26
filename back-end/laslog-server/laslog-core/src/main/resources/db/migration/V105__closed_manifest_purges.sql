-- Define the four purge bodies directly instead of patching their rendered source.
-- Each ordered manifest is closed: only its literal table names reach EXECUTE.
-- Catalog checks can reject unknown owners but never supply execution targets.
-- Existing signatures, ACLs, security mode, search paths and guards are unchanged.

CREATE OR REPLACE FUNCTION laslog.purge_suppressed_server(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE catalog_owner text; approved_name text; affected integer; remaining integer; total integer=0;
    manifest CONSTANT text[] := ARRAY['activity_rank_snapshots', 'activity_live_arrivals',
        'activity_playtime_coverage', 'activity_playtime_segments', 'activity_playtime_daily',
        'activity_online_samples', 'activity_online_daily', 'gateway_admission_decisions',
        'gateway_server_scopes', 'member_invitation_entitlements', 'member_invitation_servers',
        'invitation_deferred_server_consents', 'whitelist_renewal_outcomes',
        'whitelist_entitlement_extensions', 'whitelist_cooldown_override_sources',
        'whitelist_cooldown_overrides', 'whitelist_direct_grant_receipts',
        'whitelist_direct_grants', 'whitelist_entitlement_endings',
        'whitelist_entitlement_changes', 'whitelist_application_reviews', 'whitelist_entitlements',
        'whitelist_submission_receipts', 'whitelist_applications', 'server_rule_acceptances',
        'server_administrator_changes', 'server_administrator_assignments',
        'server_resource_links', 'server_creation_receipts', 'server_lifecycle_changes',
        'whitelist_support_sources', 'whitelist_support_heads', 'whitelist_reminder_deliveries',
        'whitelist_reminder_scopes', 'server_appeal_receipts', 'server_ban_receipts',
        'server_ban_appeals', 'server_bans', 'server_rule_revisions'];
BEGIN
    PERFORM 1 FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
    IF NOT FOUND OR NOT EXISTS(SELECT 1 FROM laslog.server_suppression_roots WHERE server_id=root AND scope_version=1) THEN RAISE EXCEPTION 'Verified suppression root required'; END IF;
    FOR catalog_owner IN SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
        WHERE n.nspname='laslog' AND c.relkind IN('r','p') AND EXISTS(SELECT 1 FROM pg_attribute a WHERE a.attrelid=c.oid AND NOT a.attisdropped AND a.attname='server_id') LOOP
        IF NOT catalog_owner=ANY(manifest || ARRAY['scoped_connection_end_operations','polls','announcements','managed_servers','server_deletion_requests','server_deletion_changes','server_deletion_tombstones','server_suppression_roots','server_purge_context']) THEN RAISE EXCEPTION 'Unregistered server deletion owner'; END IF;
    END LOOP;
    IF EXISTS(SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='laslog' AND c.relkind IN('r','p')
        AND c.relname NOT IN('visitor_access_assignments','invitation_grant_snapshots')
        AND EXISTS(SELECT 1 FROM pg_attribute a WHERE a.attrelid=c.oid AND NOT a.attisdropped AND a.attname='scope_id')
        AND EXISTS(SELECT 1 FROM pg_attribute a WHERE a.attrelid=c.oid AND NOT a.attisdropped AND a.attname='scope_type')) THEN RAISE EXCEPTION 'Unregistered scoped deletion owner'; END IF;
    SET CONSTRAINTS renewal_original_owner DEFERRED;
    INSERT INTO laslog.server_purge_context VALUES(txid_current(),root);
    total:=total+laslog.purge_parent_announcements('SERVER',root);
    total:=total+laslog.purge_parent_polls('SERVER',root);
    total:=total+laslog.purge_server_scoped_ends(root);
    total:=total+laslog.purge_activity_server(root);
    UPDATE laslog.onboarding_invitations SET state='REVOKED',revoked_at=COALESCE(revoked_at,(SELECT deleted_at FROM laslog.server_suppression_roots WHERE server_id=root))
        WHERE state='ACTIVE' AND (invitation_id IN(SELECT invitation_id FROM laslog.member_invitation_servers WHERE server_id=root)
            OR invitation_id IN(SELECT invitation_id FROM laslog.invitation_grant_snapshots WHERE scope_type='SERVER' AND scope_id=root));
    DELETE FROM laslog.invitation_assignment_sources WHERE assignment_id IN(SELECT assignment_id FROM laslog.visitor_access_assignments WHERE scope_type='SERVER' AND scope_id=root);
    DELETE FROM laslog.visitor_assignment_changes WHERE assignment_id IN(SELECT assignment_id FROM laslog.visitor_access_assignments WHERE scope_type='SERVER' AND scope_id=root);
    DELETE FROM laslog.invitation_grant_snapshots WHERE scope_type='SERVER' AND scope_id=root;
    DELETE FROM laslog.visitor_access_assignments WHERE scope_type='SERVER' AND scope_id=root;
    UPDATE laslog.managed_servers SET current_rules_id=NULL,rules_version=0 WHERE server_id=root;
    DELETE FROM laslog.platform_notifications WHERE event_id IN(SELECT event_id FROM laslog.whitelist_reminder_deliveries WHERE server_id=root);
    DELETE FROM laslog.platform_notification_outbox WHERE event_id IN(SELECT event_id FROM laslog.whitelist_reminder_deliveries WHERE server_id=root);
    UPDATE laslog.gateway_service_principals SET revision=revision+1,
        updated_at=greatest(updated_at,(SELECT deleted_at FROM laslog.server_suppression_roots WHERE server_id=root))
        WHERE state='ACTIVE' AND gateway_id IN(SELECT gateway_id FROM laslog.gateway_server_scopes WHERE server_id=root);
    FOREACH approved_name IN ARRAY manifest LOOP
        EXECUTE format('DELETE FROM laslog.%I WHERE server_id=$1',approved_name) USING root;
        GET DIAGNOSTICS affected=ROW_COUNT;total:=total+affected;
        EXECUTE format('SELECT count(*) FROM laslog.%I WHERE server_id=$1',approved_name) INTO remaining USING root;
        IF remaining<>0 THEN RAISE EXCEPTION 'Incomplete server deletion owner'; END IF;
    END LOOP;
    DELETE FROM laslog.managed_servers WHERE server_id=root;
    IF EXISTS(SELECT 1 FROM laslog.managed_servers WHERE server_id=root) OR EXISTS(SELECT 1 FROM laslog.visitor_access_assignments WHERE scope_type='SERVER' AND scope_id=root)
        OR EXISTS(SELECT 1 FROM laslog.invitation_grant_snapshots WHERE scope_type='SERVER' AND scope_id=root) THEN RAISE EXCEPTION 'Incomplete root purge'; END IF;
    DELETE FROM laslog.server_purge_context WHERE transaction_id=txid_current();
    INSERT INTO laslog.server_deletion_tombstones SELECT server_id,deleted_at,audit_id FROM laslog.server_suppression_roots WHERE server_id=root
        ON CONFLICT(server_id) DO NOTHING;
    IF NOT EXISTS(SELECT 1 FROM laslog.server_deletion_tombstones t JOIN laslog.server_suppression_roots s USING(server_id,deleted_at,audit_id) WHERE t.server_id=root) THEN RAISE EXCEPTION 'Missing or conflicting tombstone'; END IF;
    RETURN total;
END $$;

CREATE OR REPLACE FUNCTION laslog.purge_suppressed_project(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE catalog_owner text;approved_name text;affected integer;remaining integer;total integer:=0;
 manifest CONSTANT text[] := ARRAY['works', 'project_media_images', 'project_media_documents',
        'project_completion_occurrences', 'project_presentations', 'project_posts',
        'project_activity_events', 'project_task_deadline_notices', 'project_task_assignments',
        'project_task_checklist', 'project_task_dependencies', 'project_tasks',
        'project_progress_stages', 'project_progress', 'project_role_assignments',
        'project_administrator_assignments', 'project_administrator_capabilities',
        'project_member_invitations', 'project_memberships', 'project_owners',
        'project_owner_proposals', 'project_roles', 'project_operations',
        'project_deletion_requests'];
BEGIN
 PERFORM singleton FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
 IF NOT FOUND OR NOT EXISTS(SELECT 1 FROM laslog.project_suppression_roots WHERE project_id=root AND scope_version=1) THEN RAISE EXCEPTION 'Verified PROJECT suppression root required';END IF;
 FOR catalog_owner IN SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='laslog' AND c.relkind IN('r','p') AND EXISTS(SELECT 1 FROM pg_attribute a WHERE a.attrelid=c.oid AND NOT a.attisdropped AND a.attname='project_id') LOOP
  IF NOT catalog_owner=ANY(manifest||ARRAY['polls','announcements','projects','project_suppression_roots','project_deletion_tombstones','project_purge_context','project_changes','project_visibility_events','project_owner_consent_evidence']) THEN RAISE EXCEPTION 'Unregistered project deletion owner: %',catalog_owner;END IF;
 END LOOP;
 IF EXISTS(SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='laslog' AND c.relkind IN('r','p') AND c.relname NOT IN('visitor_access_assignments','invitation_grant_snapshots') AND EXISTS(SELECT 1 FROM pg_attribute a WHERE a.attrelid=c.oid AND NOT a.attisdropped AND a.attname='scope_id') AND EXISTS(SELECT 1 FROM pg_attribute a WHERE a.attrelid=c.oid AND NOT a.attisdropped AND a.attname='scope_type')) THEN RAISE EXCEPTION 'Unregistered scoped project deletion owner';END IF;
 INSERT INTO laslog.project_purge_context VALUES(txid_current(),root);
 total:=laslog.purge_project_works(root);
 total:=total+laslog.purge_parent_announcements('PROJECT',root);
 total:=total+laslog.purge_parent_polls('PROJECT',root);
 total:=total+laslog.purge_project_media(root);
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
 FOREACH approved_name IN ARRAY manifest LOOP
  EXECUTE format('DELETE FROM laslog.%I WHERE project_id=$1',approved_name) USING root;GET DIAGNOSTICS affected=ROW_COUNT;total:=total+affected;
  EXECUTE format('SELECT count(*) FROM laslog.%I WHERE project_id=$1',approved_name) INTO remaining USING root;IF remaining<>0 THEN RAISE EXCEPTION 'Incomplete project deletion owner: %',approved_name;END IF;
 END LOOP;
 DELETE FROM laslog.projects WHERE project_id=root;
 IF EXISTS(SELECT 1 FROM laslog.projects WHERE project_id=root) OR EXISTS(SELECT 1 FROM laslog.visitor_access_assignments WHERE scope_type='PROJECT' AND scope_id=root) OR EXISTS(SELECT 1 FROM laslog.invitation_grant_snapshots WHERE scope_type='PROJECT' AND scope_id=root) THEN RAISE EXCEPTION 'Incomplete PROJECT purge';END IF;
 DELETE FROM laslog.project_purge_context WHERE transaction_id=txid_current();
 INSERT INTO laslog.project_deletion_tombstones SELECT project_id,deleted_at,audit_id FROM laslog.project_suppression_roots WHERE project_id=root ON CONFLICT DO NOTHING;
 IF NOT EXISTS(SELECT 1 FROM laslog.project_deletion_tombstones t JOIN laslog.project_suppression_roots s USING(project_id,deleted_at,audit_id) WHERE t.project_id=root) THEN RAISE EXCEPTION 'Missing or conflicting project tombstone';END IF;RETURN total;
END;$$;

CREATE OR REPLACE FUNCTION laslog.purge_work_contents(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE expected integer;changed integer;catalog_owner text;approved_name text;total integer:=0;
 manifest CONSTANT text[] := ARRAY['work_file_uses','work_attributions','work_attribution_requests','work_files','work_deletion_requests'];
BEGIN
 IF NOT EXISTS(SELECT 1 FROM laslog.work_purge_context WHERE transaction_id=txid_current() AND work_id=root) THEN RAISE EXCEPTION 'Exact work purge context required';END IF;
 FOR catalog_owner IN SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='laslog' AND c.relkind IN('r','p') AND EXISTS(SELECT 1 FROM pg_attribute a WHERE a.attrelid=c.oid AND NOT a.attisdropped AND a.attname='work_id') LOOP
  IF NOT catalog_owner=ANY(manifest||ARRAY['works','work_operations','work_changes','work_deletion_executions','work_deletion_tombstones','work_suppression_roots','work_purge_context','work_consent_evidence','work_tag_links','reference_documents','reference_mention_state']) THEN RAISE EXCEPTION 'Unregistered work deletion owner: %',catalog_owner;END IF;
 END LOOP;
 PERFORM work_id FROM laslog.works WHERE work_id=root FOR UPDATE;
 SELECT count(*) INTO expected FROM laslog.work_files WHERE work_id=root;
 INSERT INTO laslog.content_file_deletions(store_id,file_id,expected_size,expected_sha256,created_at,retry_at)
 SELECT store_id,file_id,size,sha256,clock_timestamp(),clock_timestamp() FROM laslog.work_files WHERE work_id=root
 ON CONFLICT(store_id,file_id) DO UPDATE SET retry_at=LEAST(laslog.content_file_deletions.retry_at,EXCLUDED.retry_at)
 WHERE laslog.content_file_deletions.expected_size=EXCLUDED.expected_size AND laslog.content_file_deletions.expected_sha256=EXCLUDED.expected_sha256;
 GET DIAGNOSTICS changed=ROW_COUNT;IF changed<>expected THEN RAISE EXCEPTION 'Required work deletion intents missing';END IF;
 UPDATE laslog.onboarding_invitations SET state='REVOKED',revoked_at=COALESCE(revoked_at,clock_timestamp()) WHERE state='ACTIVE' AND invitation_id IN(SELECT invitation_id FROM laslog.invitation_grant_snapshots WHERE scope_type='WORK' AND scope_id=root);
 DELETE FROM laslog.invitation_assignment_sources WHERE assignment_id IN(SELECT assignment_id FROM laslog.visitor_access_assignments WHERE scope_type='WORK' AND scope_id=root);
 DELETE FROM laslog.visitor_assignment_changes WHERE assignment_id IN(SELECT assignment_id FROM laslog.visitor_access_assignments WHERE scope_type='WORK' AND scope_id=root);
 DELETE FROM laslog.invitation_grant_snapshots WHERE scope_type='WORK' AND scope_id=root;
 DELETE FROM laslog.visitor_access_assignments WHERE scope_type='WORK' AND scope_id=root;
 FOREACH approved_name IN ARRAY manifest LOOP
  EXECUTE format('SELECT count(*) FROM laslog.%I WHERE work_id=$1',approved_name) INTO expected USING root;
  EXECUTE format('DELETE FROM laslog.%I WHERE work_id=$1',approved_name) USING root;GET DIAGNOSTICS changed=ROW_COUNT;
  IF changed<>expected THEN RAISE EXCEPTION 'Incomplete work purge: %',approved_name;END IF;total:=total+changed;
 END LOOP;
 DELETE FROM laslog.works WHERE work_id=root;GET DIAGNOSTICS changed=ROW_COUNT;total:=total+changed;
 IF EXISTS(SELECT 1 FROM laslog.works WHERE work_id=root) THEN RAISE EXCEPTION 'Incomplete work root';END IF;RETURN total;
END;$$;

CREATE OR REPLACE FUNCTION laslog.purge_poll_contents(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE expected integer;changed integer;total integer:=0;relation_name text;
BEGIN
 IF NOT EXISTS(SELECT 1 FROM laslog.poll_purge_context WHERE transaction_id=txid_current() AND poll_id=root) THEN RAISE EXCEPTION 'Exact poll purge context required';END IF;
 FOR relation_name IN SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='laslog' AND c.relkind IN('r','p') AND EXISTS(SELECT 1 FROM pg_attribute a WHERE a.attrelid=c.oid AND NOT a.attisdropped AND a.attname='poll_id') LOOP
  IF NOT relation_name=ANY(ARRAY['polls','poll_options','poll_ballots','poll_ballot_choices','poll_operations','poll_changes','poll_investigation_access','poll_purge_context','poll_files','poll_deidentified_ballots','poll_deidentified_choices','poll_deidentified_audit_ballots','poll_deidentified_audit_choices','reference_documents','reference_mention_state']) THEN RAISE EXCEPTION 'Unregistered poll deletion owner: %',relation_name;END IF;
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
