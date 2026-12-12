ALTER TABLE laslog.managed_servers DROP CONSTRAINT managed_servers_application_intake_check;
ALTER TABLE laslog.managed_servers ADD CONSTRAINT managed_servers_application_intake_check CHECK(application_intake IN ('OPEN','PAUSED'));
ALTER TABLE laslog.managed_servers ADD CONSTRAINT managed_servers_open_requires_rules CHECK(application_intake<>'OPEN' OR current_rules_id IS NOT NULL);
ALTER TABLE laslog.server_rule_acceptances ADD CONSTRAINT acceptance_application_reference
    UNIQUE(acceptance_id,principal_id,server_id,rules_id,rules_version);
CREATE TABLE laslog.whitelist_applications (
    application_id uuid PRIMARY KEY,
    principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    server_id uuid NOT NULL REFERENCES laslog.managed_servers(server_id),
    acceptance_id uuid NOT NULL,
    rules_id uuid NOT NULL,
    rules_version bigint NOT NULL CHECK(rules_version>0),
    statement text NOT NULL CHECK(length(btrim(statement)) BETWEEN 1 AND 2000),
    source varchar(16) NOT NULL CHECK(source='MEMBER_SELF'),
    submitted_at timestamptz NOT NULL,
    state varchar(16) NOT NULL CHECK(state IN ('SUBMITTED','WITHDRAWN','CLOSED')),
    revision bigint NOT NULL DEFAULT 0 CHECK(revision>=0),
    ended_at timestamptz,
    end_reason varchar(32),
    FOREIGN KEY(acceptance_id,principal_id,server_id,rules_id,rules_version)
        REFERENCES laslog.server_rule_acceptances(acceptance_id,principal_id,server_id,rules_id,rules_version),
    CHECK((state='SUBMITTED' AND ended_at IS NULL AND end_reason IS NULL)
        OR (state='WITHDRAWN' AND ended_at IS NOT NULL AND end_reason='VOLUNTARY_WITHDRAWAL')
        OR (state='CLOSED' AND ended_at IS NOT NULL AND end_reason='MEMBERSHIP_REMOVAL')),
    CHECK(ended_at IS NULL OR ended_at>=submitted_at),
    UNIQUE(application_id,principal_id,server_id)
);
CREATE UNIQUE INDEX whitelist_one_pending ON laslog.whitelist_applications(principal_id,server_id) WHERE state='SUBMITTED';
CREATE INDEX whitelist_own_history ON laslog.whitelist_applications(principal_id,server_id,submitted_at DESC,application_id DESC);
CREATE FUNCTION laslog.protect_whitelist_application() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Application history is immutable'; END IF;
    IF OLD.state<>'SUBMITTED' OR NEW.state NOT IN ('WITHDRAWN','CLOSED')
        OR (NEW.application_id,NEW.principal_id,NEW.server_id,NEW.acceptance_id,NEW.rules_id,NEW.rules_version,NEW.statement,NEW.source,NEW.submitted_at)
            IS DISTINCT FROM (OLD.application_id,OLD.principal_id,OLD.server_id,OLD.acceptance_id,OLD.rules_id,OLD.rules_version,OLD.statement,OLD.source,OLD.submitted_at)
        OR NEW.revision<>OLD.revision+1 THEN RAISE EXCEPTION 'Invalid application transition'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER whitelist_application_history BEFORE UPDATE OR DELETE ON laslog.whitelist_applications
    FOR EACH ROW EXECUTE FUNCTION laslog.protect_whitelist_application();
CREATE TABLE laslog.whitelist_submission_receipts (
    principal_id uuid NOT NULL,
    server_id uuid NOT NULL,
    idempotency_key varchar(128) NOT NULL,
    fingerprint varchar(64) NOT NULL CHECK(fingerprint ~ '^[0-9a-f]{64}$'),
    application_id uuid NOT NULL,
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL CHECK(expires_at=created_at+interval '24 hours'),
    PRIMARY KEY(principal_id,server_id,idempotency_key),
    FOREIGN KEY(application_id,principal_id,server_id) REFERENCES laslog.whitelist_applications(application_id,principal_id,server_id)
);
INSERT INTO laslog.platform_responsibility_domains VALUES('server-applications');
COMMENT ON TABLE laslog.whitelist_applications IS 'W07-C member initial submission/withdrawal/closure only; no approval, entitlement, visitor or gameplay grant.';
