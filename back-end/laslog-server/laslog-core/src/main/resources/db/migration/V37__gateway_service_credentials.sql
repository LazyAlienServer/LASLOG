CREATE TABLE laslog.gateway_service_principals (
    gateway_id uuid PRIMARY KEY,
    name varchar(128) NOT NULL,
    state varchar(16) NOT NULL CHECK(state IN ('ACTIVE','REVOKED')),
    revision bigint NOT NULL CHECK(revision>=0),
    credential_generation bigint NOT NULL CHECK(credential_generation>=1),
    digest_key_id varchar(128),
    credential_digest char(64),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    revoked_at timestamptz,
    CHECK((state='ACTIVE' AND digest_key_id IS NOT NULL AND credential_digest IS NOT NULL AND credential_digest~'^[0-9a-f]{64}$' AND revoked_at IS NULL)
        OR (state='REVOKED' AND digest_key_id IS NULL AND credential_digest IS NULL AND revoked_at IS NOT NULL))
);
CREATE TABLE laslog.gateway_server_scopes (
    gateway_id uuid NOT NULL REFERENCES laslog.gateway_service_principals(gateway_id),
    server_id uuid NOT NULL REFERENCES laslog.managed_servers(server_id),
    PRIMARY KEY(gateway_id,server_id)
);
CREATE INDEX gateway_server_scope_owner ON laslog.gateway_server_scopes(server_id,gateway_id);
CREATE TABLE laslog.gateway_mutation_receipts (
    receipt_id uuid PRIMARY KEY,
    actor_id uuid NOT NULL,
    operation varchar(16) NOT NULL CHECK(operation IN ('CREATE','ROTATE','REVOKE','SCOPES')),
    resource_id uuid NOT NULL,
    idempotency_key varchar(128) NOT NULL,
    fingerprint char(64) CHECK(fingerprint~'^[0-9a-f]{64}$'),
    fingerprint_erased boolean NOT NULL DEFAULT false,
    gateway_id uuid NOT NULL REFERENCES laslog.gateway_service_principals(gateway_id),
    result_revision bigint NOT NULL CHECK(result_revision>=0),
    result_generation bigint NOT NULL CHECK(result_generation>=1),
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL CHECK(expires_at=created_at+interval '24 hours'),
    UNIQUE(actor_id,operation,resource_id,idempotency_key),
    CHECK(fingerprint IS NOT NULL OR fingerprint_erased),
    CHECK(NOT fingerprint_erased OR fingerprint IS NULL)
);
CREATE FUNCTION laslog.protect_gateway_identity() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.state='REVOKED' OR NEW.gateway_id<>OLD.gateway_id OR NEW.created_at<>OLD.created_at
        OR NEW.name<>OLD.name OR NEW.revision<>OLD.revision+1
        OR NEW.credential_generation<OLD.credential_generation OR NEW.credential_generation>OLD.credential_generation+1
        OR (NEW.state='ACTIVE' AND ((NEW.credential_generation=OLD.credential_generation AND
            (NEW.digest_key_id IS DISTINCT FROM OLD.digest_key_id OR NEW.credential_digest IS DISTINCT FROM OLD.credential_digest))
            OR (NEW.credential_generation<>OLD.credential_generation AND NEW.credential_digest=OLD.credential_digest)))
        THEN RAISE EXCEPTION 'Invalid gateway lifecycle transition'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER gateway_identity_transition BEFORE UPDATE ON laslog.gateway_service_principals
    FOR EACH ROW EXECUTE FUNCTION laslog.protect_gateway_identity();
CREATE TRIGGER gateway_identity_nonreuse BEFORE DELETE ON laslog.gateway_service_principals
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TRIGGER gateway_receipt_immutable BEFORE UPDATE OR DELETE ON laslog.gateway_mutation_receipts
    FOR EACH ROW WHEN(NOT laslog.business_text_change_allowed('gateway_mutation_receipts',to_jsonb(OLD))) EXECUTE FUNCTION laslog.reject_platform_audit_change();

CREATE OR REPLACE FUNCTION laslog.business_text_catalogue() RETURNS TABLE(relation_name text,id_column text,field_name text,resource_kind text,public_field text,deadline_sql text,filter_sql text)
LANGUAGE sql IMMUTABLE AS $$ VALUES
    ('whitelist_applications','application_id','statement','APPLICATION','statement','laslog.application_text_until(t.application_id)','true'),
    ('whitelist_application_reviews','application_id','note','APPLICATION','review.note','laslog.application_text_until(t.application_id)','t.actor_kind=''HUMAN'''),
    ('whitelist_direct_grants','entitlement_id','reason','ENTITLEMENT','grant.reason','laslog.entitlement_text_until(t.entitlement_id)','true'),
    ('whitelist_entitlement_endings','entitlement_id','reason','ENTITLEMENT','ending.reason','laslog.entitlement_text_until(t.entitlement_id)','true'),
    ('whitelist_entitlement_extensions','extension_id','reason','EXTENSION','reason','laslog.entitlement_text_until(t.entitlement_id)','t.reason IS DISTINCT FROM ''RENEWAL_APPROVAL'''),
    ('member_invitation_seals','invitation_id','reason','MEMBER_INVITATION','reason','laslog.member_invitation_text_until(t.invitation_id)','true'),
    ('server_bans','ban_id','reason','BAN','reason','laslog.ban_text_until(t.ban_id)','true'),
    ('server_bans','ban_id','ending_reason','BAN','endingReason','laslog.ban_text_until(t.ban_id)','t.ending_reason IS DISTINCT FROM ''APPEAL_ACCEPTED'''),
    ('server_ban_appeals','appeal_id','statement','APPEAL','statement','laslog.ban_text_until(t.ban_id)','t.state<>''SUBMITTED'''),
    ('server_ban_appeals','appeal_id','note','APPEAL','note','laslog.ban_text_until(t.ban_id)','t.state<>''SUBMITTED'''),
    ('server_lifecycle_changes','event_id','reason','SERVER_LIFECYCLE','reason','t.retain_until','true'),
    ('server_administrator_changes','event_id','reason','SERVER_ROLE_CHANGE','reason','t.retain_until','t.actor_kind=''HUMAN'''),
    ('visitor_assignment_changes','event_id','reason','VISITOR_CHANGE','reason','t.retain_until','t.actor_subject IS NOT NULL'),
    ('platform_access_changes','event_id','reason','PLATFORM_ACCESS_CHANGE','reason','t.retain_until','true'),
    ('server_deletion_changes','event_id','reason','SERVER_DELETION_CHANGE','reason','t.retain_until','true'),
    ('whitelist_cooldown_overrides','override_id','reason','COOLDOWN_OVERRIDE','reason','(t.ended_at AT TIME ZONE ''UTC''+interval ''2 years'') AT TIME ZONE ''UTC''','true'),
    ('whitelist_submission_receipts','application_id','fingerprint','RECEIPT','fingerprint','t.expires_at','true'),
    ('whitelist_direct_grant_receipts','entitlement_id','fingerprint','RECEIPT','fingerprint','t.expires_at','true'),
    ('server_ban_receipts','ban_id','fingerprint','RECEIPT','fingerprint','t.expires_at','true'),
    ('server_appeal_receipts','appeal_id','fingerprint','RECEIPT','fingerprint','t.expires_at','true'),
    ('invitation_issue_receipts','invitation_id','fingerprint','RECEIPT','fingerprint','t.expires_at','true'),
    ('server_creation_receipts','server_id','fingerprint','RECEIPT','fingerprint','t.expires_at','true'),
    ('gateway_mutation_receipts','receipt_id','fingerprint','RECEIPT','fingerprint','t.expires_at','true')
$$;
CREATE TRIGGER business_text_flags BEFORE INSERT OR UPDATE OR DELETE ON laslog.gateway_mutation_receipts
    FOR EACH ROW EXECUTE FUNCTION laslog.protect_business_text_flags();
DO $$ DECLARE spec record; query text=''; BEGIN
    FOR spec IN SELECT * FROM laslog.business_text_catalogue() LOOP
        IF query<>'' THEN query=query||' UNION ALL '; END IF;
        query=query||format('SELECT %L::text relation_name,%L::text id_column,%L::text field_name,%L::text resource_kind,%L::text public_field,t.%I record_id,t.ctid::text row_token,(%s)::timestamptz expires_at,t.%I IS NOT NULL has_text,t.%I erased FROM laslog.%I t WHERE (%s) OR t.%I',
            spec.relation_name,spec.id_column,spec.field_name,spec.resource_kind,spec.public_field,spec.id_column,spec.deadline_sql,spec.field_name,spec.field_name||'_erased',spec.relation_name,spec.filter_sql,spec.field_name||'_erased');
    END LOOP;
    EXECUTE 'CREATE OR REPLACE VIEW laslog.business_text_fields AS '||query;
END $$;

-- Extend the owning root-purge manifest explicitly; V1-V36 remain unchanged.
CREATE OR REPLACE FUNCTION laslog.purge_suppressed_server(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE table_name text; affected integer; remaining integer; total integer=0;
    manifest text[]=ARRAY['gateway_server_scopes','member_invitation_entitlements','member_invitation_servers','whitelist_renewal_outcomes','whitelist_entitlement_extensions','whitelist_cooldown_override_sources','whitelist_cooldown_overrides','whitelist_direct_grant_receipts','whitelist_direct_grants','whitelist_entitlement_endings','whitelist_entitlement_changes','whitelist_application_reviews','whitelist_entitlements','whitelist_submission_receipts','whitelist_applications','server_rule_acceptances','server_administrator_changes','server_administrator_assignments','server_resource_links','server_creation_receipts','server_lifecycle_changes','whitelist_support_sources','whitelist_support_heads','whitelist_reminder_deliveries','whitelist_reminder_scopes','server_appeal_receipts','server_ban_receipts','server_ban_appeals','server_bans','server_rule_revisions'];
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
    -- Scope removal changes the stable management representation and invalidates captured service proofs.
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
