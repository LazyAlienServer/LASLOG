CREATE TABLE laslog.platform_host_claims (
    claim_id uuid PRIMARY KEY,
    mode varchar(16) NOT NULL CHECK (mode IN ('BOOTSTRAP','RECOVERY')),
    state varchar(24) NOT NULL CHECK (state IN ('ISSUED','BOUND','HOST_CONFIRMED','ACTIVATED','CLOSED')),
    issuer varchar(2048) NOT NULL,
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL CHECK (expires_at=created_at+interval '10 minutes'),
    host_operator varchar(256) NOT NULL,
    key_id varchar(128) NOT NULL,
    secret_digest varchar(64) NOT NULL CHECK (secret_digest ~ '^[0-9a-f]{64}$'),
    subject uuid,
    login_id uuid,
    process_generation uuid,
    bound_at timestamptz,
    confirmed_at timestamptz,
    host_receipt varchar(256),
    activated_at timestamptz,
    recovery_expires_at timestamptz,
    CHECK ((subject IS NULL AND login_id IS NULL AND process_generation IS NULL AND bound_at IS NULL)
        OR (subject IS NOT NULL AND login_id IS NOT NULL AND process_generation IS NOT NULL AND bound_at IS NOT NULL)),
    CHECK (state NOT IN ('HOST_CONFIRMED','ACTIVATED') OR (confirmed_at IS NOT NULL AND host_receipt IS NOT NULL)),
    CHECK (state <> 'ACTIVATED' OR activated_at IS NOT NULL),
    CHECK (recovery_expires_at IS NULL OR (mode='RECOVERY' AND recovery_expires_at=activated_at+interval '1 hour'))
);
CREATE UNIQUE INDEX platform_one_open_host_claim ON laslog.platform_host_claims((true))
    WHERE state IN ('ISSUED','BOUND','HOST_CONFIRMED','ACTIVATED');

CREATE TABLE laslog.platform_recovery_operations (
    operation_id uuid PRIMARY KEY,
    claim_id uuid NOT NULL REFERENCES laslog.platform_host_claims(claim_id),
    action varchar(24) NOT NULL CHECK (action IN ('ESTABLISH_SELF','SUSPEND_ADMIN','CLOSE_RECOVERY')),
    target_principal_id uuid,
    state varchar(24) NOT NULL CHECK (state IN ('PREPARED','HOST_CONFIRMED','APPLIED','CANCELLED')),
    reason varchar(512) NOT NULL,
    created_at timestamptz NOT NULL,
    host_operator varchar(256),
    host_receipt varchar(256),
    confirmed_at timestamptz,
    applied_at timestamptz,
    CHECK (state NOT IN ('HOST_CONFIRMED','APPLIED') OR (host_operator IS NOT NULL AND host_receipt IS NOT NULL)),
    CHECK (state<>'APPLIED' OR applied_at IS NOT NULL)
);
CREATE UNIQUE INDEX platform_one_pending_recovery_operation ON laslog.platform_recovery_operations(claim_id)
    WHERE state IN ('PREPARED','HOST_CONFIRMED');
CREATE TABLE laslog.platform_host_security_audit (
    event_id uuid PRIMARY KEY,
    claim_id uuid NOT NULL,
    operation_id uuid,
    phase varchar(32) NOT NULL,
    host_operator varchar(256),
    issuer varchar(2048) NOT NULL,
    subject uuid,
    target_principal_id uuid,
    occurred_at timestamptz NOT NULL,
    host_receipt varchar(256),
    reason varchar(512) NOT NULL,
    retain_until timestamptz NOT NULL
);
CREATE TRIGGER platform_host_audit_append_only BEFORE UPDATE OR DELETE ON laslog.platform_host_security_audit
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
COMMENT ON TABLE laslog.platform_host_claims IS 'Ten-minute host-issued single-use browser/login-bound claim; no authority before host receipt and explicit activation.';
COMMENT ON TABLE laslog.platform_host_security_audit IS 'Independent recovery audit, append-only to application operators; OS evidence is synchronous before activation.';
