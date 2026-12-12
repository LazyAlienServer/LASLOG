ALTER TABLE laslog.whitelist_entitlements ALTER COLUMN application_id DROP NOT NULL;
ALTER TABLE laslog.whitelist_entitlements DROP CONSTRAINT whitelist_entitlements_source_check;
ALTER TABLE laslog.whitelist_entitlements ADD CONSTRAINT whitelist_entitlements_source_check
    CHECK((source='APPLICATION_APPROVAL' AND application_id IS NOT NULL) OR (source='DIRECT_GRANT' AND application_id IS NULL));
ALTER TABLE laslog.whitelist_entitlements DROP CONSTRAINT whitelist_entitlements_state_check;
ALTER TABLE laslog.whitelist_entitlements ADD CONSTRAINT whitelist_entitlements_state_check
    CHECK(state IN ('ACTIVE','EXPIRED','MEMBERSHIP_REMOVAL','ADMINISTRATIVE_REMOVAL','VOLUNTARY_SURRENDER'));
ALTER TABLE laslog.whitelist_entitlements ADD CONSTRAINT entitlement_governance_reference UNIQUE(entitlement_id,principal_id,server_id);
ALTER TABLE laslog.whitelist_entitlement_changes DROP CONSTRAINT whitelist_entitlement_changes_action_check;
ALTER TABLE laslog.whitelist_entitlement_changes ADD CONSTRAINT whitelist_entitlement_changes_action_check
    CHECK(action IN ('CREATED','EXPIRED','MEMBERSHIP_REMOVAL','ADMINISTRATIVE_REMOVAL','VOLUNTARY_SURRENDER'));
CREATE OR REPLACE FUNCTION laslog.protect_whitelist_entitlement() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Entitlement history is immutable'; END IF;
    IF OLD.state<>'ACTIVE' OR NEW.state NOT IN ('EXPIRED','MEMBERSHIP_REMOVAL','ADMINISTRATIVE_REMOVAL','VOLUNTARY_SURRENDER')
        OR (NEW.entitlement_id,NEW.principal_id,NEW.server_id,NEW.application_id,NEW.source,NEW.eligibility,NEW.created_at,NEW.expires_at)
            IS DISTINCT FROM (OLD.entitlement_id,OLD.principal_id,OLD.server_id,OLD.application_id,OLD.source,OLD.eligibility,OLD.created_at,OLD.expires_at)
        OR NEW.revision<>OLD.revision+1 THEN RAISE EXCEPTION 'Invalid entitlement transition'; END IF;
    RETURN NEW;
END $$;
CREATE TABLE laslog.whitelist_direct_grants (
    entitlement_id uuid PRIMARY KEY,
    principal_id uuid NOT NULL,
    server_id uuid NOT NULL,
    grantor_principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    reason varchar(512) NOT NULL CHECK(length(btrim(reason))>0),
    self_grant boolean NOT NULL CHECK(self_grant=(principal_id=grantor_principal_id)),
    granted_at timestamptz NOT NULL,
    UNIQUE(entitlement_id,server_id,grantor_principal_id),
    FOREIGN KEY(entitlement_id,principal_id,server_id) REFERENCES laslog.whitelist_entitlements(entitlement_id,principal_id,server_id)
);
CREATE TRIGGER whitelist_direct_grant_append_only BEFORE UPDATE OR DELETE ON laslog.whitelist_direct_grants
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TABLE laslog.whitelist_entitlement_endings (
    entitlement_id uuid PRIMARY KEY,
    principal_id uuid NOT NULL,
    server_id uuid NOT NULL,
    actor_principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    action varchar(24) NOT NULL CHECK(action IN ('ADMINISTRATIVE_REMOVAL','VOLUNTARY_SURRENDER')),
    reason varchar(512),
    ended_at timestamptz NOT NULL,
    email_status varchar(24),
    CHECK((action='ADMINISTRATIVE_REMOVAL' AND reason IS NOT NULL AND length(btrim(reason))>0 AND email_status IS NOT NULL AND email_status='CHANNEL_UNAVAILABLE')
        OR (action='VOLUNTARY_SURRENDER' AND actor_principal_id=principal_id AND reason IS NULL AND email_status IS NULL)),
    FOREIGN KEY(entitlement_id,principal_id,server_id) REFERENCES laslog.whitelist_entitlements(entitlement_id,principal_id,server_id)
);
CREATE TRIGGER whitelist_entitlement_ending_append_only BEFORE UPDATE OR DELETE ON laslog.whitelist_entitlement_endings
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TABLE laslog.whitelist_direct_grant_receipts (
    actor_id uuid NOT NULL,
    server_id uuid NOT NULL,
    idempotency_key varchar(128) NOT NULL,
    fingerprint varchar(64) NOT NULL CHECK(fingerprint ~ '^[0-9a-f]{64}$'),
    entitlement_id uuid NOT NULL,
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL CHECK(expires_at=created_at+interval '24 hours'),
    PRIMARY KEY(actor_id,server_id,idempotency_key),
    FOREIGN KEY(entitlement_id,server_id,actor_id) REFERENCES laslog.whitelist_direct_grants(entitlement_id,server_id,grantor_principal_id)
);
CREATE OR REPLACE FUNCTION laslog.verify_whitelist_review_integrity() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE app laslog.whitelist_applications%ROWTYPE; review laslog.whitelist_application_reviews%ROWTYPE;
BEGIN
    IF TG_TABLE_NAME='whitelist_entitlements' THEN
        IF NEW.source='DIRECT_GRANT' THEN RETURN NULL; END IF;
    END IF;
    SELECT * INTO app FROM laslog.whitelist_applications WHERE application_id=NEW.application_id;
    SELECT * INTO review FROM laslog.whitelist_application_reviews WHERE application_id=NEW.application_id;
    IF app.state IN ('APPROVED','REJECTED') THEN
        IF review.application_id IS NULL OR review.reviewed_at<>app.ended_at
            OR (app.state='APPROVED')<>(review.decision='APPROVE') THEN RAISE EXCEPTION 'Incomplete application review'; END IF;
    ELSIF review.application_id IS NOT NULL THEN RAISE EXCEPTION 'Review without terminal application'; END IF;
    IF TG_TABLE_NAME='whitelist_entitlements' AND app.state<>'APPROVED' THEN RAISE EXCEPTION 'Entitlement without approved application'; END IF;
    RETURN NULL;
END $$;
CREATE FUNCTION laslog.verify_entitlement_governance() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE entitlement laslog.whitelist_entitlements%ROWTYPE; grant_row laslog.whitelist_direct_grants%ROWTYPE; ending laslog.whitelist_entitlement_endings%ROWTYPE;
BEGIN
    SELECT * INTO entitlement FROM laslog.whitelist_entitlements WHERE entitlement_id=NEW.entitlement_id;
    SELECT * INTO grant_row FROM laslog.whitelist_direct_grants WHERE entitlement_id=NEW.entitlement_id;
    SELECT * INTO ending FROM laslog.whitelist_entitlement_endings WHERE entitlement_id=NEW.entitlement_id;
    IF entitlement.source='DIRECT_GRANT' THEN
        IF grant_row.entitlement_id IS NULL OR grant_row.granted_at<>entitlement.created_at THEN RAISE EXCEPTION 'Incomplete direct grant'; END IF;
    ELSIF grant_row.entitlement_id IS NOT NULL THEN RAISE EXCEPTION 'Direct source on application entitlement'; END IF;
    IF entitlement.state IN ('ADMINISTRATIVE_REMOVAL','VOLUNTARY_SURRENDER') THEN
        IF ending.entitlement_id IS NULL OR ending.action<>entitlement.state OR ending.ended_at<>entitlement.ended_at THEN RAISE EXCEPTION 'Incomplete entitlement ending'; END IF;
    ELSIF ending.entitlement_id IS NOT NULL THEN RAISE EXCEPTION 'Ending without matching terminal state'; END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER whitelist_entitlement_governance AFTER INSERT OR UPDATE ON laslog.whitelist_entitlements
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION laslog.verify_entitlement_governance();
CREATE CONSTRAINT TRIGGER whitelist_direct_grant_integrity AFTER INSERT ON laslog.whitelist_direct_grants
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION laslog.verify_entitlement_governance();
CREATE CONSTRAINT TRIGGER whitelist_ending_integrity AFTER INSERT ON laslog.whitelist_entitlement_endings
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION laslog.verify_entitlement_governance();
COMMENT ON TABLE laslog.whitelist_entitlement_endings IS 'W07-E exact terminal reason/evidence. CHANNEL_UNAVAILABLE is not email sent or queued; no game ACK.';
