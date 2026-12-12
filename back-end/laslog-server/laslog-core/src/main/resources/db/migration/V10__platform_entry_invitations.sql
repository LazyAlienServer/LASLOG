ALTER TABLE laslog.local_login_sessions ADD COLUMN service_access_epoch varchar(64);

CREATE TABLE laslog.platform_authority_gate (
    singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    revision bigint NOT NULL DEFAULT 0 CHECK (revision >= 0),
    initialized boolean NOT NULL DEFAULT false
);
INSERT INTO laslog.platform_authority_gate(singleton) VALUES (true);

CREATE TABLE laslog.platform_principals (
    principal_id uuid PRIMARY KEY,
    issuer varchar(2048) NOT NULL CHECK (length(btrim(issuer)) > 0),
    subject uuid NOT NULL,
    terminal boolean NOT NULL DEFAULT false,
    UNIQUE (issuer,subject)
);
CREATE TABLE laslog.platform_profiles (
    principal_id uuid PRIMARY KEY REFERENCES laslog.platform_principals(principal_id),
    entered_at timestamptz NOT NULL,
    member boolean NOT NULL,
    suspended boolean NOT NULL DEFAULT false,
    revision bigint NOT NULL DEFAULT 0 CHECK (revision >= 0)
);
CREATE TABLE laslog.platform_administrators (
    principal_id uuid PRIMARY KEY REFERENCES laslog.platform_profiles(principal_id),
    active boolean NOT NULL,
    established_at timestamptz NOT NULL
);

CREATE TABLE laslog.onboarding_invitations (
    invitation_id uuid PRIMARY KEY,
    issuer_principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    kind varchar(24) NOT NULL CHECK (kind IN ('MEMBER_INVITATION','BASIC_VISITOR')),
    target_principal_id uuid REFERENCES laslog.platform_profiles(principal_id),
    max_redemptions integer NOT NULL CHECK (max_redemptions BETWEEN 1 AND 1000),
    redeemed_count integer NOT NULL DEFAULT 0 CHECK (redeemed_count >= 0 AND redeemed_count <= max_redemptions),
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL CHECK (expires_at > created_at AND expires_at <= created_at + interval '30 days'),
    state varchar(16) NOT NULL DEFAULT 'ACTIVE' CHECK (state IN ('ACTIVE','EXHAUSTED','REVOKED')),
    revoked_at timestamptz,
    key_id varchar(128) NOT NULL,
    token_digest varchar(64) NOT NULL CHECK (token_digest ~ '^[0-9a-f]{64}$'),
    CHECK (kind <> 'MEMBER_INVITATION' OR max_redemptions = 1),
    CHECK (target_principal_id IS NULL OR max_redemptions = 1),
    CHECK ((state = 'REVOKED') = (revoked_at IS NOT NULL)),
    CHECK (state <> 'EXHAUSTED' OR redeemed_count = max_redemptions)
);
CREATE TABLE laslog.invitation_redemptions (
    invitation_id uuid NOT NULL REFERENCES laslog.onboarding_invitations(invitation_id),
    principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    redeemed_at timestamptz NOT NULL,
    relationship varchar(8) NOT NULL CHECK (relationship IN ('VISITOR','MEMBER')),
    PRIMARY KEY (invitation_id,principal_id)
);
CREATE TABLE laslog.invitation_issue_receipts (
    actor_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    idempotency_key varchar(128) NOT NULL,
    fingerprint varchar(64) NOT NULL,
    invitation_id uuid NOT NULL REFERENCES laslog.onboarding_invitations(invitation_id),
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL,
    CHECK (fingerprint ~ '^[0-9a-f]{64}$' AND expires_at = created_at + interval '1 day'),
    PRIMARY KEY(actor_id,idempotency_key)
);

CREATE TABLE laslog.platform_audit_events (
    event_id uuid PRIMARY KEY,
    actor_issuer varchar(2048) NOT NULL,
    actor_subject uuid NOT NULL,
    action varchar(48) NOT NULL,
    target_id uuid,
    outcome varchar(16) NOT NULL CHECK (outcome IN ('SUCCEEDED','DENIED','UNAVAILABLE')),
    reason varchar(64) NOT NULL,
    before_relationship varchar(16),
    after_relationship varchar(16),
    request_id varchar(128) NOT NULL,
    occurred_at timestamptz NOT NULL,
    retain_until timestamptz NOT NULL CHECK (retain_until > occurred_at)
);
CREATE TABLE laslog.platform_notification_outbox (
    event_id uuid NOT NULL REFERENCES laslog.platform_audit_events(event_id),
    recipient_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    kind varchar(48) NOT NULL,
    state varchar(16) NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING','DELIVERED')),
    created_at timestamptz NOT NULL,
    PRIMARY KEY(event_id,recipient_id)
);
CREATE FUNCTION laslog.reject_platform_audit_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Platform audit is append-only';
END;
$$;
CREATE TRIGGER platform_audit_append_only BEFORE UPDATE OR DELETE ON laslog.platform_audit_events
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
COMMENT ON TABLE laslog.platform_profiles IS 'Business entry only through explicit invitation/bootstrap; login creates no profile.';
COMMENT ON TABLE laslog.onboarding_invitations IS 'W05-A basic visitor/member only. No scoped visitor grants or server entitlements implemented.';
COMMENT ON TABLE laslog.platform_notification_outbox IS 'Committed notification intent; PENDING is not delivery. No email channel.';
