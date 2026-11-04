ALTER TABLE laslog.onboarding_invitations DROP CONSTRAINT onboarding_invitations_kind_check;
ALTER TABLE laslog.onboarding_invitations ADD CONSTRAINT onboarding_invitations_kind_check CHECK(kind IN ('MEMBER_INVITATION','BASIC_VISITOR','SCOPED_VISITOR'));
ALTER TABLE laslog.onboarding_invitations ADD COLUMN grant_snapshot_sealed boolean NOT NULL DEFAULT true;
CREATE TABLE laslog.invitation_grant_snapshots (
    invitation_id uuid NOT NULL REFERENCES laslog.onboarding_invitations(invitation_id),
    position integer NOT NULL CHECK(position BETWEEN 0 AND 9),
    capability varchar(48) NOT NULL,
    scope_type varchar(16) NOT NULL,
    scope_id uuid NOT NULL,
    expires_at timestamptz,
    PRIMARY KEY(invitation_id,position),
    UNIQUE(invitation_id,capability,scope_id),
    CHECK ((capability IN ('server.content.read','server.access.qualify') AND scope_type='SERVER')
        OR (capability='project.content.read' AND scope_type='PROJECT')
        OR (capability='work.read' AND scope_type='WORK')
        OR (capability='announcement.read' AND scope_type='ANNOUNCEMENT')
        OR (capability IN ('poll.read','poll.vote') AND scope_type='POLL'))
);
CREATE TABLE laslog.invitation_assignment_sources (
    invitation_id uuid NOT NULL,
    position integer NOT NULL,
    principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    assignment_id uuid NOT NULL UNIQUE REFERENCES laslog.visitor_access_assignments(assignment_id),
    PRIMARY KEY(invitation_id,principal_id,position),
    FOREIGN KEY(invitation_id,position) REFERENCES laslog.invitation_grant_snapshots(invitation_id,position)
);
CREATE FUNCTION laslog.reject_invitation_snapshot_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'Invitation grant snapshot/source is immutable'; END;
$$;
CREATE TRIGGER invitation_grant_snapshot_immutable BEFORE UPDATE OR DELETE ON laslog.invitation_grant_snapshots FOR EACH ROW EXECUTE FUNCTION laslog.reject_invitation_snapshot_change();
CREATE TRIGGER invitation_assignment_source_immutable BEFORE UPDATE OR DELETE ON laslog.invitation_assignment_sources FOR EACH ROW EXECUTE FUNCTION laslog.reject_invitation_snapshot_change();
CREATE FUNCTION laslog.validate_scoped_snapshot() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS(SELECT 1 FROM laslog.onboarding_invitations WHERE invitation_id=NEW.invitation_id AND kind='SCOPED_VISITOR' AND NOT grant_snapshot_sealed AND redeemed_count=0) THEN
        RAISE EXCEPTION 'Only scoped visitor invitations contain visitor grant snapshots';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER invitation_grant_snapshot_kind BEFORE INSERT ON laslog.invitation_grant_snapshots FOR EACH ROW EXECUTE FUNCTION laslog.validate_scoped_snapshot();
CREATE FUNCTION laslog.validate_invitation_assignment_source() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS(SELECT 1 FROM laslog.invitation_grant_snapshots s JOIN laslog.visitor_access_assignments a ON a.assignment_id=NEW.assignment_id
        JOIN laslog.invitation_redemptions r ON r.invitation_id=s.invitation_id AND r.principal_id=NEW.principal_id
        WHERE s.invitation_id=NEW.invitation_id AND s.position=NEW.position AND a.principal_id=NEW.principal_id
        AND a.capability=s.capability AND a.scope_type=s.scope_type AND a.scope_id=s.scope_id AND a.expires_at IS NOT DISTINCT FROM s.expires_at) THEN
        RAISE EXCEPTION 'Invitation assignment source must match the accepted snapshot and principal';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER invitation_assignment_source_match BEFORE INSERT ON laslog.invitation_assignment_sources FOR EACH ROW EXECUTE FUNCTION laslog.validate_invitation_assignment_source();
CREATE FUNCTION laslog.protect_scoped_invitation_configuration() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.grant_snapshot_sealed AND NOT NEW.grant_snapshot_sealed THEN RAISE EXCEPTION 'Invitation snapshot cannot be reopened'; END IF;
    IF (OLD.kind='SCOPED_VISITOR' OR NEW.kind='SCOPED_VISITOR') AND
       ROW(OLD.kind,OLD.issuer_principal_id,OLD.target_principal_id,OLD.max_redemptions,OLD.created_at,OLD.expires_at,OLD.key_id,OLD.token_digest)
       IS DISTINCT FROM ROW(NEW.kind,NEW.issuer_principal_id,NEW.target_principal_id,NEW.max_redemptions,NEW.created_at,NEW.expires_at,NEW.key_id,NEW.token_digest) THEN
        RAISE EXCEPTION 'Scoped invitation configuration is immutable';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER scoped_invitation_configuration_immutable BEFORE UPDATE ON laslog.onboarding_invitations FOR EACH ROW EXECUTE FUNCTION laslog.protect_scoped_invitation_configuration();
COMMENT ON TABLE laslog.invitation_grant_snapshots IS 'Immutable per-link scoped visitor capability/absolute deadline snapshot, actual resource owners still authoritative.';
