CREATE TABLE laslog.observed_sso_access (
    issuer varchar(2048) NOT NULL,
    subject uuid NOT NULL,
    state_version bigint NOT NULL CHECK (state_version >= 0),
    decision varchar(16) NOT NULL CHECK (decision IN ('ALLOWED', 'DENIED')),
    reason varchar(64) NOT NULL CHECK (reason IN (
        'ACTIVE', 'PRINCIPAL_NOT_FOUND', 'ACCOUNT_DELETED', 'ACCOUNT_FROZEN',
        'DELETION_PENDING', 'DELETION_HELD', 'PASSWORD_CHANGE_REQUIRED',
        'CREDENTIALS_DISABLED', 'ACCOUNT_STATE_INVALID')),
    changed_at timestamptz,
    query_id uuid NOT NULL,
    query_started_at timestamptz NOT NULL,
    valid_until timestamptz NOT NULL,
    conflicted boolean NOT NULL DEFAULT false,
    PRIMARY KEY (issuer, subject),
    CHECK ((decision = 'ALLOWED') = (reason = 'ACTIVE')),
    CHECK ((reason = 'PRINCIPAL_NOT_FOUND' AND state_version = 0 AND changed_at IS NULL)
        OR (reason <> 'PRINCIPAL_NOT_FOUND' AND state_version > 0 AND changed_at IS NOT NULL)),
    CHECK (valid_until > query_started_at AND valid_until <= query_started_at + INTERVAL '1 minute')
);

COMMENT ON TABLE laslog.observed_sso_access IS
    'Version-ordered SSO eligibility observations; neither membership nor business permissions. Restart requires requery.';
