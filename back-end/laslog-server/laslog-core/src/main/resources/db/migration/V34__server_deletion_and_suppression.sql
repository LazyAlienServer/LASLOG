CREATE TABLE laslog.server_deletion_requests (
    request_id uuid PRIMARY KEY, server_id uuid NOT NULL, actor_id uuid NOT NULL,
    requested_at timestamptz NOT NULL, due_at timestamptz NOT NULL,
    state varchar(16) NOT NULL CHECK(state IN('WAITING','HELD','CANCELLED','EXECUTING','DELETED')),
    revision bigint NOT NULL CHECK(revision>=0), execution_id uuid, audit_id uuid, irreversible_at timestamptz,
    attempt_order bigint NOT NULL DEFAULT 0, request_order bigint GENERATED ALWAYS AS IDENTITY UNIQUE,
    CHECK(due_at=requested_at+interval '720 hours'),
    CHECK((state IN('EXECUTING','DELETED'))=(execution_id IS NOT NULL AND audit_id IS NOT NULL AND irreversible_at IS NOT NULL))
);
CREATE UNIQUE INDEX server_one_pending_deletion ON laslog.server_deletion_requests(server_id) WHERE state IN('WAITING','HELD','EXECUTING');
CREATE SEQUENCE laslog.server_deletion_attempt_order;
CREATE TABLE laslog.server_deletion_changes (
    event_id uuid PRIMARY KEY, server_id uuid NOT NULL, request_id uuid NOT NULL, actor_id uuid NOT NULL,
    action varchar(16) NOT NULL CHECK(action IN('REQUEST','CANCEL','HOLD','UNHOLD')),
    reason varchar(512) NOT NULL CHECK(length(btrim(reason))>0), occurred_at timestamptz NOT NULL, retain_until timestamptz NOT NULL CHECK(retain_until>occurred_at)
);
CREATE TRIGGER server_deletion_changes_immutable BEFORE UPDATE OR DELETE ON laslog.server_deletion_changes FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TABLE laslog.server_deletion_recipients(request_id uuid NOT NULL, principal_id uuid NOT NULL, PRIMARY KEY(request_id,principal_id));
CREATE TABLE laslog.server_deletion_tombstones(server_id uuid PRIMARY KEY,deleted_at timestamptz NOT NULL,audit_id uuid NOT NULL);
CREATE TABLE laslog.server_suppression_roots (
    server_id uuid PRIMARY KEY, ledger_id uuid NOT NULL, sequence bigint NOT NULL CHECK(sequence>0),deleted_at timestamptz NOT NULL,
    scope_version integer NOT NULL CHECK(scope_version=1),audit_id uuid NOT NULL,execution_id uuid NOT NULL,
    UNIQUE(ledger_id,sequence)
);
CREATE TRIGGER server_suppression_roots_immutable BEFORE UPDATE OR DELETE ON laslog.server_suppression_roots FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TRIGGER server_deletion_tombstones_immutable BEFORE UPDATE OR DELETE ON laslog.server_deletion_tombstones FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TABLE laslog.server_suppression_checkpoint(singleton boolean PRIMARY KEY CHECK(singleton),ledger_id uuid NOT NULL,sequence bigint NOT NULL CHECK(sequence>=0));
CREATE FUNCTION laslog.prevent_deleted_server_reuse() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF EXISTS(SELECT 1 FROM laslog.server_deletion_tombstones WHERE server_id=NEW.server_id) OR EXISTS(SELECT 1 FROM laslog.server_suppression_roots WHERE server_id=NEW.server_id) THEN RAISE EXCEPTION 'Deleted server identity cannot be reused'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER managed_server_nonreuse BEFORE INSERT ON laslog.managed_servers FOR EACH ROW EXECUTE FUNCTION laslog.prevent_deleted_server_reuse();

-- Root-local, transaction-local erasure permission, not a caller-controlled SET flag or global trigger disable.
CREATE TABLE laslog.server_purge_context(transaction_id bigint PRIMARY KEY,server_id uuid NOT NULL);
REVOKE ALL ON laslog.server_purge_context FROM PUBLIC;
CREATE FUNCTION laslog.server_purge_allowed(row_data jsonb) RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
    SELECT EXISTS(SELECT 1 FROM laslog.server_purge_context c WHERE c.transaction_id=txid_current()
        AND (row_data->>'server_id'=c.server_id::text
            OR (row_data->>'scope_type'='SERVER' AND row_data->>'scope_id'=c.server_id::text)
            OR EXISTS(SELECT 1 FROM laslog.visitor_access_assignments a WHERE a.assignment_id::text=row_data->>'assignment_id' AND a.scope_type='SERVER' AND a.scope_id=c.server_id)))
$$;
DO $$ DECLARE trigger_row record; definition text; BEGIN
    FOR trigger_row IN SELECT t.tgname,t.tgrelid FROM pg_trigger t JOIN pg_class r ON r.oid=t.tgrelid JOIN pg_namespace n ON n.oid=r.relnamespace
        WHERE n.nspname='laslog' AND NOT t.tgisinternal AND (t.tgtype::int & 2)=2 AND (t.tgtype::int & 8)=8
        AND r.relname=ANY(ARRAY['server_rule_revisions','server_rule_acceptances','server_administrator_changes','whitelist_applications','whitelist_entitlements','whitelist_application_reviews','whitelist_entitlement_changes','whitelist_direct_grants','whitelist_entitlement_endings','whitelist_direct_grant_receipts','whitelist_entitlement_extensions','whitelist_cooldown_overrides','whitelist_cooldown_override_sources','whitelist_renewal_outcomes','server_bans','server_ban_appeals','server_ban_receipts','server_appeal_receipts','server_lifecycle_changes','member_invitation_servers','member_invitation_entitlements','whitelist_reminder_deliveries','visitor_assignment_changes','invitation_grant_snapshots','invitation_assignment_sources']) LOOP
        definition=pg_get_triggerdef((SELECT oid FROM pg_trigger WHERE tgrelid=trigger_row.tgrelid AND tgname=trigger_row.tgname));
        IF position(' WHEN ' IN definition)>0 THEN RAISE EXCEPTION 'Unknown erasure trigger predicate'; END IF;
        EXECUTE format('DROP TRIGGER %I ON %s',trigger_row.tgname,trigger_row.tgrelid::regclass);
        EXECUTE replace(definition,' FOR EACH ROW ',' FOR EACH ROW WHEN (NOT laslog.server_purge_allowed(to_jsonb(OLD))) ');
    END LOOP;
END $$;
ALTER TABLE laslog.whitelist_applications ALTER CONSTRAINT renewal_original_owner DEFERRABLE INITIALLY IMMEDIATE;

CREATE FUNCTION laslog.purge_suppressed_server(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE table_name text; affected integer; remaining integer; total integer=0;
    manifest text[]=ARRAY['member_invitation_entitlements','member_invitation_servers','whitelist_renewal_outcomes','whitelist_entitlement_extensions','whitelist_cooldown_override_sources','whitelist_cooldown_overrides','whitelist_direct_grant_receipts','whitelist_direct_grants','whitelist_entitlement_endings','whitelist_entitlement_changes','whitelist_application_reviews','whitelist_entitlements','whitelist_submission_receipts','whitelist_applications','server_rule_acceptances','server_administrator_changes','server_administrator_assignments','server_resource_links','server_creation_receipts','server_lifecycle_changes','whitelist_support_sources','whitelist_support_heads','whitelist_reminder_deliveries','whitelist_reminder_scopes','server_appeal_receipts','server_ban_receipts','server_ban_appeals','server_bans','server_rule_revisions'];
BEGIN
    PERFORM 1 FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
    IF NOT FOUND OR NOT EXISTS(SELECT 1 FROM laslog.server_suppression_roots WHERE server_id=root AND scope_version=1) THEN RAISE EXCEPTION 'Verified suppression root required'; END IF;
    -- Future owning storage cannot silently escape the deletion manifest.
    FOR table_name IN SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
        WHERE n.nspname='laslog' AND c.relkind IN('r','p') AND EXISTS(SELECT 1 FROM pg_attribute a WHERE a.attrelid=c.oid AND NOT a.attisdropped AND a.attname='server_id') LOOP
        IF NOT table_name=ANY(manifest || ARRAY['managed_servers','server_deletion_requests','server_deletion_changes','server_deletion_tombstones','server_suppression_roots','server_purge_context']) THEN RAISE EXCEPTION 'Unregistered server deletion owner'; END IF;
    END LOOP;
    IF EXISTS(SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='laslog' AND c.relkind IN('r','p')
        AND c.relname NOT IN('visitor_access_assignments','invitation_grant_snapshots')
        AND EXISTS(SELECT 1 FROM pg_attribute a WHERE a.attrelid=c.oid AND NOT a.attisdropped AND a.attname='scope_id')
        AND EXISTS(SELECT 1 FROM pg_attribute a WHERE a.attrelid=c.oid AND NOT a.attisdropped AND a.attname='scope_type')) THEN RAISE EXCEPTION 'Unregistered scoped deletion owner'; END IF;
    SET CONSTRAINTS renewal_original_owner DEFERRED;
    INSERT INTO laslog.server_purge_context VALUES(txid_current(),root);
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
    FOREACH table_name IN ARRAY manifest LOOP
        EXECUTE format('DELETE FROM laslog.%I WHERE server_id=$1',table_name) USING root;
        GET DIAGNOSTICS affected=ROW_COUNT;total=total+affected;
        EXECUTE format('SELECT count(*) FROM laslog.%I WHERE server_id=$1',table_name) INTO remaining USING root;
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
COMMENT ON TABLE laslog.server_suppression_roots IS 'Verified local replay of independent ledger, never a replacement for its independent backup/restore lifecycle.';
