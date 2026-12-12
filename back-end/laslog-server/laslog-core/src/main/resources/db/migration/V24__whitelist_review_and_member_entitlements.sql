ALTER TABLE laslog.whitelist_applications DROP CONSTRAINT whitelist_applications_state_check;
ALTER TABLE laslog.whitelist_applications ADD CONSTRAINT whitelist_applications_state_check CHECK(state IN ('SUBMITTED','WITHDRAWN','CLOSED','APPROVED','REJECTED'));
ALTER TABLE laslog.whitelist_applications DROP CONSTRAINT whitelist_applications_check;
ALTER TABLE laslog.whitelist_applications ADD CONSTRAINT whitelist_applications_check CHECK(
    (state='SUBMITTED' AND ended_at IS NULL AND end_reason IS NULL)
    OR (state='WITHDRAWN' AND ended_at IS NOT NULL AND end_reason='VOLUNTARY_WITHDRAWAL')
    OR (state='CLOSED' AND ended_at IS NOT NULL AND end_reason='MEMBERSHIP_REMOVAL')
    OR (state='APPROVED' AND ended_at IS NOT NULL AND end_reason='APPLICATION_APPROVED')
    OR (state='REJECTED' AND ended_at IS NOT NULL AND end_reason='APPLICATION_REJECTED'));
CREATE OR REPLACE FUNCTION laslog.protect_whitelist_application() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Application history is immutable'; END IF;
    IF OLD.state<>'SUBMITTED' OR NEW.state NOT IN ('WITHDRAWN','CLOSED','APPROVED','REJECTED')
        OR (NEW.application_id,NEW.principal_id,NEW.server_id,NEW.acceptance_id,NEW.rules_id,NEW.rules_version,NEW.statement,NEW.source,NEW.submitted_at)
            IS DISTINCT FROM (OLD.application_id,OLD.principal_id,OLD.server_id,OLD.acceptance_id,OLD.rules_id,OLD.rules_version,OLD.statement,OLD.source,OLD.submitted_at)
        OR NEW.revision<>OLD.revision+1 THEN RAISE EXCEPTION 'Invalid application transition'; END IF;
    RETURN NEW;
END $$;
CREATE TABLE laslog.whitelist_entitlements (
    entitlement_id uuid PRIMARY KEY,
    principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    server_id uuid NOT NULL REFERENCES laslog.managed_servers(server_id),
    application_id uuid NOT NULL UNIQUE,
    source varchar(24) NOT NULL CHECK(source='APPLICATION_APPROVAL'),
    eligibility varchar(8) NOT NULL CHECK(eligibility='MEMBER'),
    created_at timestamptz NOT NULL,
    expires_at timestamptz,
    state varchar(24) NOT NULL CHECK(state IN ('ACTIVE','EXPIRED','MEMBERSHIP_REMOVAL')),
    revision bigint NOT NULL DEFAULT 0 CHECK(revision>=0),
    ended_at timestamptz,
    CHECK(expires_at IS NULL OR expires_at>created_at),
    CHECK((state='ACTIVE')=(ended_at IS NULL)),
    CHECK(ended_at IS NULL OR ended_at>=created_at),
    FOREIGN KEY(application_id,principal_id,server_id) REFERENCES laslog.whitelist_applications(application_id,principal_id,server_id),
    UNIQUE(entitlement_id,application_id,principal_id,server_id)
);
CREATE UNIQUE INDEX whitelist_one_active_entitlement ON laslog.whitelist_entitlements(principal_id,server_id) WHERE state='ACTIVE';
CREATE INDEX whitelist_entitlement_expiry ON laslog.whitelist_entitlements(expires_at,server_id) WHERE state='ACTIVE' AND expires_at IS NOT NULL;
CREATE FUNCTION laslog.protect_whitelist_entitlement() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Entitlement history is immutable'; END IF;
    IF OLD.state<>'ACTIVE' OR NEW.state NOT IN ('EXPIRED','MEMBERSHIP_REMOVAL')
        OR (NEW.entitlement_id,NEW.principal_id,NEW.server_id,NEW.application_id,NEW.source,NEW.eligibility,NEW.created_at,NEW.expires_at)
            IS DISTINCT FROM (OLD.entitlement_id,OLD.principal_id,OLD.server_id,OLD.application_id,OLD.source,OLD.eligibility,OLD.created_at,OLD.expires_at)
        OR NEW.revision<>OLD.revision+1 THEN RAISE EXCEPTION 'Invalid entitlement transition'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER whitelist_entitlement_history BEFORE UPDATE OR DELETE ON laslog.whitelist_entitlements
    FOR EACH ROW EXECUTE FUNCTION laslog.protect_whitelist_entitlement();
CREATE TABLE laslog.whitelist_application_reviews (
    application_id uuid PRIMARY KEY,
    principal_id uuid NOT NULL,
    server_id uuid NOT NULL,
    decision varchar(8) NOT NULL CHECK(decision IN ('APPROVE','REJECT')),
    reviewer_principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    reviewed_at timestamptz NOT NULL,
    note varchar(512),
    self_review boolean NOT NULL,
    entitlement_id uuid,
    CHECK(self_review=(principal_id=reviewer_principal_id)),
    CHECK((decision='APPROVE')=(entitlement_id IS NOT NULL)),
    CHECK((decision<>'REJECT' AND NOT (self_review AND decision='APPROVE')) OR (note IS NOT NULL AND length(btrim(note))>0)),
    FOREIGN KEY(application_id,principal_id,server_id) REFERENCES laslog.whitelist_applications(application_id,principal_id,server_id),
    FOREIGN KEY(entitlement_id,application_id,principal_id,server_id) REFERENCES laslog.whitelist_entitlements(entitlement_id,application_id,principal_id,server_id)
);
CREATE TRIGGER whitelist_review_append_only BEFORE UPDATE OR DELETE ON laslog.whitelist_application_reviews
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE FUNCTION laslog.verify_whitelist_review_integrity() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE app laslog.whitelist_applications%ROWTYPE; review laslog.whitelist_application_reviews%ROWTYPE;
BEGIN
    SELECT * INTO app FROM laslog.whitelist_applications WHERE application_id=NEW.application_id;
    SELECT * INTO review FROM laslog.whitelist_application_reviews WHERE application_id=NEW.application_id;
    IF app.state IN ('APPROVED','REJECTED') THEN
        IF review.application_id IS NULL OR review.reviewed_at<>app.ended_at
            OR (app.state='APPROVED')<>(review.decision='APPROVE') THEN RAISE EXCEPTION 'Incomplete application review'; END IF;
    ELSIF review.application_id IS NOT NULL THEN RAISE EXCEPTION 'Review without terminal application'; END IF;
    IF TG_TABLE_NAME='whitelist_entitlements' AND app.state<>'APPROVED' THEN RAISE EXCEPTION 'Entitlement without approved application'; END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER whitelist_application_review_integrity AFTER INSERT OR UPDATE ON laslog.whitelist_applications
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION laslog.verify_whitelist_review_integrity();
CREATE CONSTRAINT TRIGGER whitelist_review_integrity AFTER INSERT ON laslog.whitelist_application_reviews
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION laslog.verify_whitelist_review_integrity();
CREATE CONSTRAINT TRIGGER whitelist_entitlement_source_integrity AFTER INSERT ON laslog.whitelist_entitlements
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION laslog.verify_whitelist_review_integrity();
CREATE TABLE laslog.whitelist_entitlement_changes (
    event_id uuid PRIMARY KEY,
    entitlement_id uuid NOT NULL,
    principal_id uuid NOT NULL,
    server_id uuid NOT NULL,
    actor_kind varchar(8) NOT NULL CHECK(actor_kind IN ('HUMAN','SYSTEM')),
    actor_issuer varchar(2048) NOT NULL,
    actor_subject uuid,
    action varchar(24) NOT NULL CHECK(action IN ('CREATED','EXPIRED','MEMBERSHIP_REMOVAL')),
    occurred_at timestamptz NOT NULL,
    retain_until timestamptz NOT NULL CHECK(retain_until>occurred_at),
    CHECK((actor_kind='HUMAN')=(actor_subject IS NOT NULL))
);
CREATE TRIGGER whitelist_entitlement_changes_append_only BEFORE UPDATE OR DELETE ON laslog.whitelist_entitlement_changes
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
INSERT INTO laslog.platform_responsibility_domains VALUES('server-entitlements');
COMMENT ON TABLE laslog.whitelist_entitlements IS 'W07-D independent member approval records. No game admission/connection or visitor grant; terminal expiry/demotion effects are local.';
