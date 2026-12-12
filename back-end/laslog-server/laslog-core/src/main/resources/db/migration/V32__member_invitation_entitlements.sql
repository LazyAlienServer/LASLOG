ALTER TABLE laslog.whitelist_entitlements DROP CONSTRAINT whitelist_entitlements_source_check;
ALTER TABLE laslog.whitelist_entitlements ADD CONSTRAINT whitelist_entitlements_source_check
    CHECK((source='APPLICATION_APPROVAL' AND application_id IS NOT NULL) OR (source IN ('DIRECT_GRANT','MEMBER_INVITATION') AND application_id IS NULL));
ALTER TABLE laslog.whitelist_entitlements ADD CONSTRAINT member_invitation_eligibility CHECK(source<>'MEMBER_INVITATION' OR eligibility='MEMBER');
CREATE TABLE laslog.member_invitation_seals (
    invitation_id uuid PRIMARY KEY REFERENCES laslog.onboarding_invitations(invitation_id),
    issuer_principal_id uuid NOT NULL,
    reason varchar(512) NOT NULL CHECK(length(btrim(reason))>0),
    server_count integer NOT NULL CHECK(server_count BETWEEN 1 AND 10)
);
CREATE TABLE laslog.member_invitation_servers (
    invitation_id uuid NOT NULL REFERENCES laslog.member_invitation_seals(invitation_id),
    server_id uuid NOT NULL, expires_at timestamptz,
    PRIMARY KEY(invitation_id,server_id)
);
CREATE TABLE laslog.member_invitation_entitlements (
    entitlement_id uuid PRIMARY KEY,
    invitation_id uuid NOT NULL,
    principal_id uuid NOT NULL,
    server_id uuid NOT NULL,
    acceptance_id uuid NOT NULL, rules_id uuid NOT NULL, rules_version bigint NOT NULL,
    granted_at timestamptz NOT NULL,
    UNIQUE(invitation_id,principal_id,server_id),
    FOREIGN KEY(invitation_id,server_id) REFERENCES laslog.member_invitation_servers(invitation_id,server_id),
    FOREIGN KEY(invitation_id,principal_id) REFERENCES laslog.invitation_redemptions(invitation_id,principal_id),
    FOREIGN KEY(entitlement_id,principal_id,server_id) REFERENCES laslog.whitelist_entitlements(entitlement_id,principal_id,server_id),
    FOREIGN KEY(acceptance_id,principal_id,server_id,rules_id,rules_version) REFERENCES laslog.server_rule_acceptances(acceptance_id,principal_id,server_id,rules_id,rules_version)
);
CREATE TRIGGER member_invitation_seals_immutable BEFORE UPDATE OR DELETE ON laslog.member_invitation_seals FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TRIGGER member_invitation_servers_immutable BEFORE UPDATE OR DELETE ON laslog.member_invitation_servers FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TRIGGER member_invitation_entitlements_immutable BEFORE UPDATE OR DELETE ON laslog.member_invitation_entitlements FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE FUNCTION laslog.verify_member_invitation_seal() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE invitation laslog.onboarding_invitations%ROWTYPE; seal laslog.member_invitation_seals%ROWTYPE;
BEGIN
    SELECT * INTO invitation FROM laslog.onboarding_invitations WHERE invitation_id=NEW.invitation_id;
    SELECT * INTO seal FROM laslog.member_invitation_seals WHERE invitation_id=NEW.invitation_id;
    IF invitation.kind<>'MEMBER_INVITATION' OR invitation.max_redemptions<>1 OR invitation.issuer_principal_id<>seal.issuer_principal_id
        OR seal.server_count IS DISTINCT FROM (SELECT count(*)::integer FROM laslog.member_invitation_servers WHERE invitation_id=NEW.invitation_id)
        THEN RAISE EXCEPTION 'Incomplete member invitation configuration'; END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER member_invitation_seal_integrity AFTER INSERT ON laslog.member_invitation_seals DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION laslog.verify_member_invitation_seal();
CREATE CONSTRAINT TRIGGER member_invitation_server_integrity AFTER INSERT ON laslog.member_invitation_servers DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION laslog.verify_member_invitation_seal();
DROP TRIGGER whitelist_entitlement_source_integrity ON laslog.whitelist_entitlements;
CREATE CONSTRAINT TRIGGER whitelist_entitlement_source_integrity AFTER INSERT ON laslog.whitelist_entitlements
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW WHEN(NEW.source<>'MEMBER_INVITATION') EXECUTE FUNCTION laslog.verify_whitelist_review_integrity();
CREATE FUNCTION laslog.verify_member_invitation_entitlement() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE entitlement laslog.whitelist_entitlements%ROWTYPE; source laslog.member_invitation_entitlements%ROWTYPE; offer laslog.member_invitation_servers%ROWTYPE;
BEGIN
    SELECT * INTO entitlement FROM laslog.whitelist_entitlements WHERE entitlement_id=NEW.entitlement_id;
    SELECT * INTO source FROM laslog.member_invitation_entitlements WHERE entitlement_id=NEW.entitlement_id;
    IF entitlement.source='MEMBER_INVITATION' THEN
        SELECT * INTO offer FROM laslog.member_invitation_servers WHERE invitation_id=source.invitation_id AND server_id=entitlement.server_id;
        IF source.entitlement_id IS NULL OR source.granted_at<>entitlement.created_at OR offer.invitation_id IS NULL
            OR offer.expires_at IS DISTINCT FROM entitlement.expires_at THEN RAISE EXCEPTION 'Incomplete member invitation entitlement source'; END IF;
    ELSIF source.entitlement_id IS NOT NULL THEN RAISE EXCEPTION 'Invitation evidence on another source'; END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER member_invitation_entitlement_integrity AFTER INSERT ON laslog.whitelist_entitlements DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION laslog.verify_member_invitation_entitlement();
CREATE CONSTRAINT TRIGGER member_invitation_source_integrity AFTER INSERT ON laslog.member_invitation_entitlements DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION laslog.verify_member_invitation_entitlement();
