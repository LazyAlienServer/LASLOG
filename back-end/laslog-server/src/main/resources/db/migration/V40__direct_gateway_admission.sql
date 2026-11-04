-- No join-pass or independent offline-session credential. Confirmed connection state is authoritative.
-- Minimal global operation tombstones intentionally survive connection/target detail deletion.
CREATE TABLE laslog.gateway_admission_operation_keys (
    gateway_id uuid NOT NULL,transfer_id uuid NOT NULL,connection_id uuid NOT NULL,
    transfer_sequence bigint NOT NULL CHECK(transfer_sequence BETWEEN 1 AND 9007199254740991),
    target_id uuid NOT NULL,decision_id uuid NOT NULL UNIQUE,
    PRIMARY KEY(gateway_id,transfer_id),UNIQUE(connection_id,transfer_sequence)
);
CREATE INDEX gateway_admission_connection_order ON laslog.gateway_admission_operation_keys(connection_id,transfer_sequence DESC);
CREATE TRIGGER gateway_admission_key_nonreuse BEFORE UPDATE OR DELETE ON laslog.gateway_admission_operation_keys FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TABLE laslog.gateway_admission_decisions (
    gateway_id uuid NOT NULL,transfer_id uuid NOT NULL,connection_id uuid NOT NULL,transfer_sequence bigint NOT NULL,
    server_id uuid NOT NULL,decision_id uuid NOT NULL UNIQUE,decision varchar(8) NOT NULL CHECK(decision IN('ALLOW','DENY')),
    reason_code varchar(64),authorization_revision char(64) NOT NULL,issued_at timestamptz NOT NULL,expires_at timestamptz NOT NULL,
    PRIMARY KEY(gateway_id,transfer_id),FOREIGN KEY(gateway_id,transfer_id) REFERENCES laslog.gateway_admission_operation_keys,
    CHECK((decision='ALLOW' AND reason_code IS NULL) OR (decision='DENY' AND reason_code IN('IDENTITY_CONFIRMATION_REQUIRED','SERVER_INACTIVE','SERVER_BANNED','VISITOR_ACCESS_ENDED','WHITELIST_REQUIRED'))),
    CHECK(expires_at>issued_at AND expires_at<=issued_at+interval '1 minute')
);
CREATE INDEX gateway_admission_private_details ON laslog.gateway_admission_decisions(connection_id);
CREATE INDEX gateway_admission_root_details ON laslog.gateway_admission_decisions(server_id);
CREATE FUNCTION laslog.protect_gateway_admission_key() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF NOT EXISTS(SELECT 1 FROM laslog.gateway_game_connections c WHERE c.connection_id=NEW.connection_id AND c.gateway_id=NEW.gateway_id) THEN RAISE EXCEPTION 'Admission must reference its recorded gateway connection';END IF;RETURN NEW;
END $$;
CREATE TRIGGER gateway_admission_key_owner BEFORE INSERT ON laslog.gateway_admission_operation_keys FOR EACH ROW EXECUTE FUNCTION laslog.protect_gateway_admission_key();
CREATE FUNCTION laslog.protect_gateway_admission_details() RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$ BEGIN
    IF TG_OP='INSERT' THEN
        IF NOT EXISTS(SELECT 1 FROM laslog.gateway_admission_operation_keys k WHERE k.gateway_id=NEW.gateway_id AND k.transfer_id=NEW.transfer_id
            AND k.connection_id=NEW.connection_id AND k.transfer_sequence=NEW.transfer_sequence AND k.target_id=NEW.server_id AND k.decision_id=NEW.decision_id) THEN RAISE EXCEPTION 'Admission receipt must match immutable operation';END IF;RETURN NEW;
    END IF;
    IF TG_OP='UPDATE' THEN RAISE EXCEPTION 'Admission result/deadline cannot be rewritten';END IF;
    IF NOT EXISTS(SELECT 1 FROM laslog.server_purge_context WHERE transaction_id=txid_current() AND server_id=OLD.server_id)
        AND NOT EXISTS(SELECT 1 FROM laslog.gateway_private_purge_context x JOIN laslog.gateway_native_connections n USING(gateway_id,native_handle)
            JOIN laslog.gateway_game_connections c USING(gateway_id,native_handle) WHERE x.transaction_id=txid_current() AND c.connection_id=OLD.connection_id
                AND n.ended_at IS NOT NULL AND n.ended_at+interval '90 days'<=x.cutoff) THEN RAISE EXCEPTION 'Admission details require owning retention or root purge';END IF;
    RETURN OLD;
END $$;
CREATE TRIGGER gateway_admission_detail_owner BEFORE INSERT OR UPDATE OR DELETE ON laslog.gateway_admission_decisions FOR EACH ROW EXECUTE FUNCTION laslog.protect_gateway_admission_details();
CREATE FUNCTION laslog.require_gateway_admission_purge() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF EXISTS(SELECT 1 FROM laslog.gateway_admission_decisions WHERE connection_id=OLD.connection_id) THEN RAISE EXCEPTION 'Admission details must be purged with their connection';END IF;RETURN OLD;
END $$;
CREATE TRIGGER gateway_admission_connection_cleanup BEFORE DELETE ON laslog.gateway_game_connections FOR EACH ROW EXECUTE FUNCTION laslog.require_gateway_admission_purge();

-- Explicitly extend the V37 root owner; V1-V39 are unchanged. Global non-reuse keys retain minimal opaque references only.
CREATE OR REPLACE FUNCTION laslog.purge_suppressed_server(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE table_name text; affected integer; remaining integer; total integer=0;
    manifest text[]=ARRAY['gateway_admission_decisions','gateway_server_scopes','member_invitation_entitlements','member_invitation_servers','whitelist_renewal_outcomes','whitelist_entitlement_extensions','whitelist_cooldown_override_sources','whitelist_cooldown_overrides','whitelist_direct_grant_receipts','whitelist_direct_grants','whitelist_entitlement_endings','whitelist_entitlement_changes','whitelist_application_reviews','whitelist_entitlements','whitelist_submission_receipts','whitelist_applications','server_rule_acceptances','server_administrator_changes','server_administrator_assignments','server_resource_links','server_creation_receipts','server_lifecycle_changes','whitelist_support_sources','whitelist_support_heads','whitelist_reminder_deliveries','whitelist_reminder_scopes','server_appeal_receipts','server_ban_receipts','server_ban_appeals','server_bans','server_rule_revisions'];
BEGIN
    PERFORM 1 FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
    IF NOT FOUND OR NOT EXISTS(SELECT 1 FROM laslog.server_suppression_roots WHERE server_id=root AND scope_version=1) THEN RAISE EXCEPTION 'Verified suppression root required'; END IF;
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
    UPDATE laslog.gateway_service_principals SET revision=revision+1,
        updated_at=greatest(updated_at,(SELECT deleted_at FROM laslog.server_suppression_roots WHERE server_id=root))
        WHERE state='ACTIVE' AND gateway_id IN(SELECT gateway_id FROM laslog.gateway_server_scopes WHERE server_id=root);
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
