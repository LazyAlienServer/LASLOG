ALTER TABLE laslog.whitelist_applications ADD COLUMN renewal_entitlement_id uuid;
ALTER TABLE laslog.whitelist_applications ADD COLUMN submitted_expires_at timestamptz;
ALTER TABLE laslog.whitelist_applications ADD CONSTRAINT renewal_original_owner
    FOREIGN KEY(renewal_entitlement_id,principal_id,server_id) REFERENCES laslog.whitelist_entitlements(entitlement_id,principal_id,server_id);
ALTER TABLE laslog.whitelist_applications ADD CONSTRAINT renewal_submission_shape CHECK(
    (renewal_entitlement_id IS NULL AND submitted_expires_at IS NULL)
    OR (renewal_entitlement_id IS NOT NULL AND submitted_expires_at IS NOT NULL
        AND submitted_at<submitted_expires_at AND submitted_at>=submitted_expires_at-interval '720 hours'));
CREATE UNIQUE INDEX whitelist_one_pending_renewal ON laslog.whitelist_applications(renewal_entitlement_id) WHERE state='SUBMITTED' AND renewal_entitlement_id IS NOT NULL;
CREATE FUNCTION laslog.verify_renewal_submission() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE original laslog.whitelist_entitlements%ROWTYPE;
BEGIN
    IF NEW.renewal_entitlement_id IS NULL THEN RETURN NEW; END IF;
    SELECT * INTO original FROM laslog.whitelist_entitlements WHERE entitlement_id=NEW.renewal_entitlement_id;
    IF original.entitlement_id IS NULL OR original.state<>'ACTIVE' OR original.expires_at IS DISTINCT FROM NEW.submitted_expires_at
        OR (original.principal_id,original.server_id) IS DISTINCT FROM (NEW.principal_id,NEW.server_id)
        OR NEW.submitted_at<original.created_at THEN RAISE EXCEPTION 'Invalid renewal submission source'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER whitelist_renewal_submission BEFORE INSERT ON laslog.whitelist_applications
    FOR EACH ROW EXECUTE FUNCTION laslog.verify_renewal_submission();
ALTER TABLE laslog.whitelist_applications DROP CONSTRAINT whitelist_applications_check;
ALTER TABLE laslog.whitelist_applications ADD CONSTRAINT whitelist_applications_check CHECK(
    (state='SUBMITTED' AND ended_at IS NULL AND end_reason IS NULL)
    OR (state='WITHDRAWN' AND ended_at IS NOT NULL AND end_reason='VOLUNTARY_WITHDRAWAL')
    OR (state='CLOSED' AND ended_at IS NOT NULL AND (end_reason='MEMBERSHIP_REMOVAL' OR (renewal_entitlement_id IS NOT NULL AND end_reason='ENTITLEMENT_ENDED')))
    OR (state='APPROVED' AND ended_at IS NOT NULL AND end_reason='APPLICATION_APPROVED')
    OR (state='REJECTED' AND ended_at IS NOT NULL AND end_reason='APPLICATION_REJECTED'));
CREATE OR REPLACE FUNCTION laslog.protect_whitelist_application() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Application history is immutable'; END IF;
    IF OLD.state<>'SUBMITTED' OR NEW.state NOT IN ('WITHDRAWN','CLOSED','APPROVED','REJECTED')
        OR (NEW.application_id,NEW.principal_id,NEW.server_id,NEW.acceptance_id,NEW.rules_id,NEW.rules_version,NEW.statement,NEW.source,NEW.submitted_at,NEW.renewal_entitlement_id,NEW.submitted_expires_at)
            IS DISTINCT FROM (OLD.application_id,OLD.principal_id,OLD.server_id,OLD.acceptance_id,OLD.rules_id,OLD.rules_version,OLD.statement,OLD.source,OLD.submitted_at,OLD.renewal_entitlement_id,OLD.submitted_expires_at)
        OR NEW.revision<>OLD.revision+1 THEN RAISE EXCEPTION 'Invalid application transition'; END IF;
    RETURN NEW;
END $$;
DO $$ DECLARE constraint_name text; BEGIN
    FOR constraint_name IN SELECT conname FROM pg_constraint WHERE conrelid='laslog.whitelist_application_reviews'::regclass AND confrelid='laslog.whitelist_entitlements'::regclass LOOP
        EXECUTE format('ALTER TABLE laslog.whitelist_application_reviews DROP CONSTRAINT %I',constraint_name);
    END LOOP;
END $$;
ALTER TABLE laslog.whitelist_application_reviews ADD CONSTRAINT review_result_entitlement_owner
    FOREIGN KEY(entitlement_id,principal_id,server_id) REFERENCES laslog.whitelist_entitlements(entitlement_id,principal_id,server_id);
CREATE TABLE laslog.whitelist_renewal_outcomes (
    application_id uuid PRIMARY KEY,
    principal_id uuid NOT NULL,
    server_id uuid NOT NULL,
    original_entitlement_id uuid NOT NULL,
    entitlement_id uuid NOT NULL,
    mode varchar(8) NOT NULL CHECK(mode IN ('EXTENDED','REPLACED')),
    revision bigint NOT NULL CHECK(revision>=0),
    expires_at timestamptz,
    CHECK((mode='EXTENDED')=(original_entitlement_id=entitlement_id)),
    FOREIGN KEY(application_id,principal_id,server_id) REFERENCES laslog.whitelist_applications(application_id,principal_id,server_id),
    FOREIGN KEY(original_entitlement_id,principal_id,server_id) REFERENCES laslog.whitelist_entitlements(entitlement_id,principal_id,server_id),
    FOREIGN KEY(entitlement_id,principal_id,server_id) REFERENCES laslog.whitelist_entitlements(entitlement_id,principal_id,server_id)
);
CREATE TRIGGER whitelist_renewal_outcome_append_only BEFORE UPDATE OR DELETE ON laslog.whitelist_renewal_outcomes
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
ALTER TABLE laslog.whitelist_entitlement_extensions ADD COLUMN renewal_application_id uuid;
ALTER TABLE laslog.whitelist_entitlement_extensions ADD CONSTRAINT renewal_extension_application_owner
    FOREIGN KEY(renewal_application_id,principal_id,server_id) REFERENCES laslog.whitelist_applications(application_id,principal_id,server_id);
CREATE UNIQUE INDEX whitelist_renewal_extension_application ON laslog.whitelist_entitlement_extensions(renewal_application_id) WHERE renewal_application_id IS NOT NULL;
CREATE OR REPLACE FUNCTION laslog.verify_whitelist_review_integrity() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE app laslog.whitelist_applications%ROWTYPE; review laslog.whitelist_application_reviews%ROWTYPE;
    outcome laslog.whitelist_renewal_outcomes%ROWTYPE; result_row laslog.whitelist_entitlements%ROWTYPE; extension laslog.whitelist_entitlement_extensions%ROWTYPE;
    original laslog.whitelist_entitlements%ROWTYPE; application_ref uuid;
BEGIN
    IF TG_TABLE_NAME='whitelist_entitlements' THEN
        IF NEW.source='DIRECT_GRANT' THEN RETURN NULL; END IF;
    END IF;
    IF TG_TABLE_NAME='whitelist_entitlement_extensions' THEN
        IF NEW.renewal_application_id IS NULL THEN RETURN NULL; END IF;
        application_ref=NEW.renewal_application_id;
    ELSE application_ref=NEW.application_id;
    END IF;
    SELECT * INTO app FROM laslog.whitelist_applications WHERE application_id=application_ref;
    SELECT * INTO review FROM laslog.whitelist_application_reviews WHERE application_id=application_ref;
    SELECT * INTO outcome FROM laslog.whitelist_renewal_outcomes WHERE application_id=application_ref;
    IF TG_TABLE_NAME='whitelist_entitlement_extensions' AND (app.state<>'APPROVED' OR app.renewal_entitlement_id IS NULL OR outcome.application_id IS NULL OR outcome.mode<>'EXTENDED') THEN RAISE EXCEPTION 'Extension without approved renewal'; END IF;
    IF app.state IN ('APPROVED','REJECTED') THEN
        IF review.application_id IS NULL OR review.reviewed_at<>app.ended_at OR (app.state='APPROVED')<>(review.decision='APPROVE') THEN RAISE EXCEPTION 'Incomplete application review'; END IF;
    ELSIF review.application_id IS NOT NULL THEN RAISE EXCEPTION 'Review without terminal application'; END IF;
    IF TG_TABLE_NAME='whitelist_entitlements' AND app.state<>'APPROVED' THEN RAISE EXCEPTION 'Entitlement without approved application'; END IF;
    IF app.state='APPROVED' THEN
        SELECT * INTO result_row FROM laslog.whitelist_entitlements WHERE entitlement_id=review.entitlement_id;
        IF app.renewal_entitlement_id IS NULL THEN
            IF result_row.application_id IS DISTINCT FROM app.application_id OR result_row.source<>'APPLICATION_APPROVAL' OR outcome.application_id IS NOT NULL THEN RAISE EXCEPTION 'Invalid initial approval source'; END IF;
        ELSE
            IF outcome.application_id IS NULL OR outcome.original_entitlement_id<>app.renewal_entitlement_id OR outcome.entitlement_id<>review.entitlement_id THEN RAISE EXCEPTION 'Missing renewal outcome'; END IF;
            IF outcome.mode='EXTENDED' THEN
                SELECT * INTO extension FROM laslog.whitelist_entitlement_extensions WHERE entitlement_id=outcome.entitlement_id AND revision=outcome.revision;
                IF extension.extension_id IS NULL OR extension.renewal_application_id IS DISTINCT FROM app.application_id
                    OR extension.actor_principal_id<>review.reviewer_principal_id OR extension.expires_at IS DISTINCT FROM outcome.expires_at
                    OR extension.extended_at<app.submitted_at OR extension.extended_at>app.ended_at THEN RAISE EXCEPTION 'Missing renewal extension evidence'; END IF;
            ELSE
                SELECT * INTO original FROM laslog.whitelist_entitlements WHERE entitlement_id=app.renewal_entitlement_id;
                IF result_row.application_id IS DISTINCT FROM app.application_id OR result_row.source<>'APPLICATION_APPROVAL' OR outcome.revision<>0
                    OR result_row.expires_at IS DISTINCT FROM outcome.expires_at OR original.state<>'EXPIRED' OR original.expires_at IS NULL
                    OR original.expires_at>result_row.created_at OR result_row.created_at<app.submitted_at
                    THEN RAISE EXCEPTION 'Invalid renewal replacement source'; END IF;
            END IF;
        END IF;
    ELSIF outcome.application_id IS NOT NULL THEN RAISE EXCEPTION 'Outcome without approved renewal'; END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER whitelist_renewal_outcome_integrity AFTER INSERT ON laslog.whitelist_renewal_outcomes
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION laslog.verify_whitelist_review_integrity();
CREATE CONSTRAINT TRIGGER whitelist_renewal_extension_integrity AFTER INSERT ON laslog.whitelist_entitlement_extensions
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION laslog.verify_whitelist_review_integrity();
COMMENT ON TABLE laslog.whitelist_renewal_outcomes IS 'W07-G immutable exact renewal effect; EXTENDED preserves original entitlement source, REPLACED never revives expired records.';
