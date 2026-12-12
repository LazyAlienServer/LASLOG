INSERT INTO laslog.visitor_resource_domains VALUES('SERVER');
ALTER TABLE laslog.whitelist_applications DROP CONSTRAINT whitelist_applications_source_check;
ALTER TABLE laslog.whitelist_applications ADD CONSTRAINT whitelist_applications_source_check CHECK(source IN ('MEMBER_SELF','VISITOR_SELF'));
ALTER TABLE laslog.whitelist_applications DROP CONSTRAINT whitelist_applications_check;
ALTER TABLE laslog.whitelist_applications ADD CONSTRAINT whitelist_applications_check CHECK(
    (state='SUBMITTED' AND ended_at IS NULL AND end_reason IS NULL)
    OR (state='WITHDRAWN' AND ended_at IS NOT NULL AND end_reason='VOLUNTARY_WITHDRAWAL')
    OR (state='CLOSED' AND ended_at IS NOT NULL AND (end_reason='MEMBERSHIP_REMOVAL'
        OR (source='VISITOR_SELF' AND end_reason='VISITOR_ACCESS_ENDED')
        OR (renewal_entitlement_id IS NOT NULL AND end_reason='ENTITLEMENT_ENDED')))
    OR (state='APPROVED' AND ended_at IS NOT NULL AND end_reason='APPLICATION_APPROVED')
    OR (state='REJECTED' AND ended_at IS NOT NULL AND end_reason='APPLICATION_REJECTED'));
ALTER TABLE laslog.whitelist_entitlements DROP CONSTRAINT whitelist_entitlements_eligibility_check;
ALTER TABLE laslog.whitelist_entitlements ADD CONSTRAINT whitelist_entitlements_eligibility_check CHECK(eligibility IN ('MEMBER','VISITOR'));
ALTER TABLE laslog.whitelist_entitlements DROP CONSTRAINT whitelist_entitlements_state_check;
ALTER TABLE laslog.whitelist_entitlements ADD CONSTRAINT whitelist_entitlements_state_check
    CHECK(state IN ('ACTIVE','EXPIRED','MEMBERSHIP_REMOVAL','ADMINISTRATIVE_REMOVAL','VOLUNTARY_SURRENDER','VISITOR_ACCESS_ENDED'));
ALTER TABLE laslog.whitelist_entitlements ADD CONSTRAINT entitlement_eligibility_ending
    CHECK((state<>'MEMBERSHIP_REMOVAL' OR eligibility='MEMBER') AND (state<>'VISITOR_ACCESS_ENDED' OR eligibility='VISITOR'));
ALTER TABLE laslog.whitelist_entitlement_changes DROP CONSTRAINT whitelist_entitlement_changes_action_check;
ALTER TABLE laslog.whitelist_entitlement_changes ADD CONSTRAINT whitelist_entitlement_changes_action_check
    CHECK(action IN ('CREATED','EXPIRED','MEMBERSHIP_REMOVAL','ADMINISTRATIVE_REMOVAL','VOLUNTARY_SURRENDER','EXTENDED','VISITOR_ACCESS_ENDED'));
CREATE OR REPLACE FUNCTION laslog.protect_whitelist_entitlement() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Entitlement history is immutable'; END IF;
    IF OLD.state<>'ACTIVE' OR NEW.revision<>OLD.revision+1
        OR (NEW.entitlement_id,NEW.principal_id,NEW.server_id,NEW.application_id,NEW.source,NEW.eligibility,NEW.created_at)
            IS DISTINCT FROM (OLD.entitlement_id,OLD.principal_id,OLD.server_id,OLD.application_id,OLD.source,OLD.eligibility,OLD.created_at)
        THEN RAISE EXCEPTION 'Invalid entitlement transition'; END IF;
    IF NEW.state='ACTIVE' THEN
        IF OLD.expires_at IS NULL OR (NEW.expires_at IS NOT NULL AND NEW.expires_at<=OLD.expires_at)
            OR NEW.ended_at IS NOT NULL THEN RAISE EXCEPTION 'Invalid entitlement extension'; END IF;
    ELSIF NEW.state NOT IN ('EXPIRED','MEMBERSHIP_REMOVAL','ADMINISTRATIVE_REMOVAL','VOLUNTARY_SURRENDER','VISITOR_ACCESS_ENDED')
        OR NEW.expires_at IS DISTINCT FROM OLD.expires_at THEN RAISE EXCEPTION 'Invalid entitlement ending'; END IF;
    RETURN NEW;
END $$;
CREATE FUNCTION laslog.verify_whitelist_eligibility_origin() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE app laslog.whitelist_applications%ROWTYPE; original laslog.whitelist_entitlements%ROWTYPE;
BEGIN
    IF TG_TABLE_NAME='whitelist_applications' THEN
        IF NEW.renewal_entitlement_id IS NULL THEN RETURN NEW; END IF;
        SELECT * INTO original FROM laslog.whitelist_entitlements WHERE entitlement_id=NEW.renewal_entitlement_id;
        IF (NEW.source='VISITOR_SELF')<>(original.eligibility='VISITOR') THEN RAISE EXCEPTION 'Renewal eligibility origin mismatch'; END IF;
    ELSIF NEW.source='APPLICATION_APPROVAL' THEN
        SELECT * INTO app FROM laslog.whitelist_applications WHERE application_id=NEW.application_id;
        IF (NEW.eligibility='VISITOR')<>(app.source='VISITOR_SELF') THEN RAISE EXCEPTION 'Approval eligibility origin mismatch'; END IF;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER whitelist_application_eligibility_origin BEFORE INSERT ON laslog.whitelist_applications
    FOR EACH ROW EXECUTE FUNCTION laslog.verify_whitelist_eligibility_origin();
CREATE TRIGGER whitelist_entitlement_eligibility_origin BEFORE INSERT ON laslog.whitelist_entitlements
    FOR EACH ROW EXECUTE FUNCTION laslog.verify_whitelist_eligibility_origin();
COMMENT ON TABLE laslog.visitor_resource_domains IS 'Installed storage owners; SERVER supports qualification only, not server.content.read. No game ACK.';
