-- Deferred invitation attachments are not authority. They retain only exact consent and seal evidence.
ALTER TABLE laslog.onboarding_invitations ADD COLUMN attachments_revoked_at timestamptz;
CREATE TABLE laslog.invitation_deferred_bundles (
    invitation_id uuid NOT NULL,
    principal_id uuid NOT NULL,
    state varchar(8) NOT NULL CHECK (state IN ('PENDING','APPLIED','CLOSED')),
    reason varchar(32) NOT NULL,
    package_digest varchar(64) NOT NULL CHECK (package_digest ~ '^[0-9a-f]{64}$'),
    activate_before timestamptz,
    revision bigint NOT NULL DEFAULT 0 CHECK (revision >= 0),
    attempt_count integer NOT NULL DEFAULT 0 CHECK (attempt_count >= 0),
    next_attempt_at timestamptz,
    created_at timestamptz NOT NULL,
    completed_at timestamptz,
    PRIMARY KEY(invitation_id, principal_id),
    FOREIGN KEY(invitation_id, principal_id) REFERENCES laslog.invitation_redemptions(invitation_id, principal_id),
    CHECK ((state='PENDING' AND completed_at IS NULL AND next_attempt_at IS NOT NULL AND reason IN ('NOT_READY','CONSENT_STALE','RETRY','EVIDENCE_CONFLICT'))
        OR (state='APPLIED' AND completed_at IS NOT NULL AND next_attempt_at IS NULL AND attempt_count=0 AND reason='APPLIED')
        OR (state='CLOSED' AND completed_at IS NOT NULL AND next_attempt_at IS NULL AND attempt_count=0
            AND reason IN ('REVOKED','SCOPE_REVOKED','RECIPIENT_TERMINAL','MEMBERSHIP_ENDED','DEADLINE','RESTORE_UNVERIFIED')))
);
CREATE INDEX invitation_deferred_deadlines ON laslog.invitation_deferred_bundles(activate_before, invitation_id, principal_id)
    WHERE state='PENDING' AND activate_before IS NOT NULL;
CREATE INDEX invitation_deferred_actor_due ON laslog.invitation_deferred_bundles(principal_id, next_attempt_at, invitation_id)
    WHERE state='PENDING' AND reason NOT IN ('CONSENT_STALE','EVIDENCE_CONFLICT');
CREATE INDEX invitation_deferred_actor_pending ON laslog.invitation_deferred_bundles(principal_id, invitation_id)
    WHERE state='PENDING';
CREATE INDEX invitation_deferred_pending ON laslog.invitation_deferred_bundles(invitation_id, principal_id)
    WHERE state='PENDING';
CREATE INDEX invitation_deferred_pending_age ON laslog.invitation_deferred_bundles(created_at, invitation_id, principal_id)
    WHERE state='PENDING';

CREATE TABLE laslog.invitation_deferred_server_consents (
    invitation_id uuid NOT NULL,
    principal_id uuid NOT NULL,
    server_id uuid NOT NULL,
    rules_id uuid NOT NULL,
    rules_version bigint NOT NULL CHECK (rules_version > 0),
    server_revision bigint NOT NULL CHECK (server_revision >= 0),
    consented_at timestamptz NOT NULL,
    PRIMARY KEY(invitation_id, principal_id, server_id),
    FOREIGN KEY(invitation_id, principal_id) REFERENCES laslog.invitation_deferred_bundles(invitation_id, principal_id) ON DELETE CASCADE,
    FOREIGN KEY(invitation_id, server_id) REFERENCES laslog.member_invitation_servers(invitation_id, server_id)
);
CREATE INDEX invitation_deferred_consent_scope ON laslog.invitation_deferred_server_consents(server_id);

CREATE FUNCTION laslog.guard_invitation_deferred_consent() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    PERFORM singleton FROM laslog.platform_authority_gate WHERE singleton FOR SHARE;
    IF NOT FOUND OR (TG_OP='UPDATE' AND (OLD.invitation_id,OLD.principal_id,OLD.server_id) IS DISTINCT FROM (NEW.invitation_id,NEW.principal_id,NEW.server_id))
        OR laslog.profile_is_suppressed(NEW.principal_id)
        OR NOT EXISTS(SELECT 1 FROM laslog.invitation_deferred_bundles b WHERE b.invitation_id=NEW.invitation_id
            AND b.principal_id=NEW.principal_id AND b.state='PENDING') THEN
        RAISE EXCEPTION 'Only a pending invitation permits exact server consent';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER invitation_deferred_consent_guard BEFORE INSERT OR UPDATE ON laslog.invitation_deferred_server_consents
    FOR EACH ROW EXECUTE FUNCTION laslog.guard_invitation_deferred_consent();

CREATE FUNCTION laslog.guard_invitation_deferred_bundle() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    PERFORM singleton FROM laslog.platform_authority_gate WHERE singleton FOR SHARE;
    IF NOT FOUND OR (NEW.state<>'CLOSED' AND laslog.profile_is_suppressed(NEW.principal_id)) THEN RAISE EXCEPTION 'Deferred invitation recipient is unavailable'; END IF;
    IF TG_OP='UPDATE' AND (OLD.state<>'PENDING' OR NEW.revision<>OLD.revision+1) THEN
        RAISE EXCEPTION 'Deferred invitation changes require the next pending revision';
    END IF;
    IF TG_OP='INSERT' AND NEW.state<>'PENDING' THEN RAISE EXCEPTION 'Deferred invitation must begin pending'; END IF;
    IF TG_OP='UPDATE' AND (OLD.invitation_id,OLD.principal_id,OLD.package_digest,OLD.activate_before,OLD.created_at)
        IS DISTINCT FROM (NEW.invitation_id,NEW.principal_id,NEW.package_digest,NEW.activate_before,NEW.created_at) THEN
        RAISE EXCEPTION 'Deferred invitation seal is immutable';
    END IF;
    IF NEW.state='PENDING' AND NOT EXISTS (
        SELECT 1 FROM laslog.invitation_redemptions r JOIN laslog.onboarding_invitations i USING(invitation_id)
        WHERE r.invitation_id=NEW.invitation_id AND r.principal_id=NEW.principal_id AND i.grant_snapshot_sealed
            AND i.state<>'REVOKED' AND i.attachments_revoked_at IS NULL
            AND (i.target_principal_id IS NULL OR i.target_principal_id=NEW.principal_id)
            AND (i.kind='SCOPED_VISITOR' OR (i.kind='MEMBER_INVITATION' AND r.relationship='MEMBER'))
    ) THEN RAISE EXCEPTION 'Deferred invitation requires a sealed redemption'; END IF;
    IF NEW.state='APPLIED' AND NOT EXISTS (
        SELECT 1 FROM laslog.onboarding_invitations i WHERE i.invitation_id=NEW.invitation_id AND (
            (i.kind='SCOPED_VISITOR' AND (SELECT count(*) FROM laslog.invitation_assignment_sources s
                WHERE s.invitation_id=NEW.invitation_id AND s.principal_id=NEW.principal_id) =
                (SELECT count(*) FROM laslog.invitation_grant_snapshots g WHERE g.invitation_id=NEW.invitation_id)
                AND EXISTS(SELECT 1 FROM laslog.invitation_grant_snapshots g WHERE g.invitation_id=NEW.invitation_id))
            OR (i.kind='MEMBER_INVITATION' AND (SELECT count(*) FROM laslog.member_invitation_entitlements s
                WHERE s.invitation_id=NEW.invitation_id AND s.principal_id=NEW.principal_id) =
                (SELECT server_count FROM laslog.member_invitation_seals h WHERE h.invitation_id=NEW.invitation_id))
        )
    ) THEN RAISE EXCEPTION 'Applied invitation requires complete owning source evidence'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER invitation_deferred_bundle_guard BEFORE INSERT OR UPDATE ON laslog.invitation_deferred_bundles
    FOR EACH ROW EXECUTE FUNCTION laslog.guard_invitation_deferred_bundle();

CREATE FUNCTION laslog.check_terminal_invitation_consent() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS(SELECT 1 FROM laslog.invitation_deferred_server_consents c
            WHERE c.invitation_id=NEW.invitation_id AND c.principal_id=NEW.principal_id) THEN
        RAISE EXCEPTION 'Terminal deferred invitation retains temporary consents';
    END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER terminal_invitation_consent_scrubbed AFTER UPDATE ON laslog.invitation_deferred_bundles
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW WHEN (NEW.state<>'PENDING')
    EXECUTE FUNCTION laslog.check_terminal_invitation_consent();

CREATE FUNCTION laslog.close_pending_invitation(invite uuid,close_reason text) RETURNS void LANGUAGE plpgsql AS $$
BEGIN
    WITH closed AS (UPDATE laslog.invitation_deferred_bundles SET state='CLOSED',reason=close_reason,
        completed_at=clock_timestamp(),revision=revision+1,attempt_count=0,next_attempt_at=NULL
        WHERE invitation_id=invite AND state='PENDING' RETURNING principal_id)
    DELETE FROM laslog.invitation_deferred_server_consents c USING closed
        WHERE c.invitation_id=invite AND c.principal_id=closed.principal_id;
END $$;
CREATE FUNCTION laslog.close_invitation_deferred_bundle() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    PERFORM laslog.close_pending_invitation(OLD.invitation_id,'SCOPE_REVOKED');
    RETURN OLD;
END $$;
CREATE FUNCTION laslog.close_invitation_deferred_revoke() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.attachments_revoked_at IS NOT NULL AND NEW.attachments_revoked_at IS DISTINCT FROM OLD.attachments_revoked_at THEN
        RAISE EXCEPTION 'Explicit invitation revocation cannot change';
    END IF;
    IF NEW.state='REVOKED' AND OLD.state IS DISTINCT FROM NEW.state OR NEW.attachments_revoked_at IS DISTINCT FROM OLD.attachments_revoked_at THEN
        PERFORM laslog.close_pending_invitation(NEW.invitation_id,'REVOKED');
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER invitation_deferred_revoke_close AFTER UPDATE OF state,attachments_revoked_at ON laslog.onboarding_invitations
    FOR EACH ROW EXECUTE FUNCTION laslog.close_invitation_deferred_revoke();
CREATE TRIGGER invitation_deferred_scoped_delete_close BEFORE DELETE ON laslog.invitation_grant_snapshots
    FOR EACH ROW EXECUTE FUNCTION laslog.close_invitation_deferred_bundle();
CREATE TRIGGER invitation_deferred_member_delete_close BEFORE DELETE ON laslog.member_invitation_servers
    FOR EACH ROW EXECUTE FUNCTION laslog.close_invitation_deferred_bundle();

-- Wrap the V79 profile erasure so every trusted-deletion replay also closes and scrubs pending consent.
ALTER FUNCTION laslog.erase_suppressed_profile(uuid) RENAME TO erase_suppressed_profile_private;
CREATE FUNCTION laslog.erase_suppressed_profile(id uuid) RETURNS void LANGUAGE plpgsql AS $$
BEGIN
    PERFORM laslog.erase_suppressed_profile_private(id);
    UPDATE laslog.invitation_deferred_bundles SET state='CLOSED',reason='RECIPIENT_TERMINAL',completed_at=clock_timestamp(),
        revision=revision+1,attempt_count=0,next_attempt_at=NULL
    WHERE principal_id=id AND state='PENDING';
    DELETE FROM laslog.invitation_deferred_server_consents WHERE principal_id=id;
END;
$$;

CREATE FUNCTION laslog.close_pending_member_invites_on_exit() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    WITH closed AS (UPDATE laslog.invitation_deferred_bundles b SET state='CLOSED',reason='MEMBERSHIP_ENDED',
        completed_at=clock_timestamp(),revision=b.revision+1,attempt_count=0,next_attempt_at=NULL
        FROM laslog.onboarding_invitations i WHERE b.invitation_id=i.invitation_id AND i.kind='MEMBER_INVITATION'
        AND b.principal_id=OLD.principal_id AND b.state='PENDING' RETURNING b.invitation_id,b.principal_id)
    DELETE FROM laslog.invitation_deferred_server_consents c USING closed
        WHERE (c.invitation_id,c.principal_id)=(closed.invitation_id,closed.principal_id);
    RETURN NEW;
END $$;
CREATE TRIGGER invitation_deferred_member_exit AFTER UPDATE OF member ON laslog.platform_profiles
    FOR EACH ROW WHEN (OLD.member AND NOT NEW.member) EXECUTE FUNCTION laslog.close_pending_member_invites_on_exit();
COMMENT ON TABLE laslog.invitation_deferred_bundles IS 'Invitation-domain deferred activation only; PENDING never grants or qualifies access.';

-- Root deletion removes the sealed snapshot first; its trigger must close every matching bundle.
-- Register the owned consent rows in the existing exact inventory and assert none survive.
DO $$ DECLARE definition text;
    token text := '''member_invitation_entitlements'',''member_invitation_servers''';
BEGIN
    SELECT pg_get_functiondef('laslog.purge_suppressed_server(uuid)'::regprocedure) INTO definition;
    IF cardinality(string_to_array(definition,token))<>2 THEN RAISE EXCEPTION 'Expected SERVER invitation owners not found exactly once'; END IF;
    EXECUTE replace(definition,token,token||',''invitation_deferred_server_consents''');
END $$;
