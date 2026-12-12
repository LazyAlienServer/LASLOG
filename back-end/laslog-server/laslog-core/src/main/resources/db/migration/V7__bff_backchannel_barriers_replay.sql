ALTER TABLE laslog.local_login_sessions ADD COLUMN sso_registration_id varchar(128)
    CHECK (sso_registration_id IS NULL OR length(btrim(sso_registration_id)) > 0);
CREATE INDEX local_login_sessions_logout_scope
    ON laslog.local_login_sessions(issuer, sso_registration_id, sso_sid, login_id)
    WHERE state = 'ACTIVE';

CREATE TABLE laslog.oidc_session_logout_guards (
    issuer varchar(2048) NOT NULL,
    registration_id varchar(128) NOT NULL,
    sid varchar(512) NOT NULL CHECK (length(btrim(sid)) > 0),
    revoked_until timestamptz,
    PRIMARY KEY (issuer, registration_id, sid)
);

CREATE TABLE laslog.oidc_logout_replay (
    issuer varchar(2048) NOT NULL,
    registration_id varchar(128) NOT NULL,
    jti varchar(512) NOT NULL CHECK (length(btrim(jti)) > 0),
    content_digest varchar(43) NOT NULL CHECK (content_digest ~ '^[A-Za-z0-9_-]{43}$'),
    state varchar(16) NOT NULL CHECK (state IN ('READY', 'RUNNING', 'SUCCEEDED')),
    lease_id uuid,
    lease_until timestamptz,
    retain_until timestamptz NOT NULL,
    completed_at timestamptz,
    PRIMARY KEY (issuer, registration_id, jti),
    CHECK ((state = 'RUNNING' AND lease_id IS NOT NULL AND lease_until IS NOT NULL)
        OR (state <> 'RUNNING' AND lease_id IS NULL AND lease_until IS NULL)),
    CHECK ((state = 'SUCCEEDED' AND completed_at IS NOT NULL)
        OR (state <> 'SUCCEEDED' AND completed_at IS NULL))
);
COMMENT ON TABLE laslog.oidc_session_logout_guards IS
    'Verified sid invalidation barrier; persists across business restart. Retention comes from explicit adapter policy.';
COMMENT ON TABLE laslog.oidc_logout_replay IS
    'Validated delivery digest/lease/local-execution receipt only; no raw Logout Token or remote-revocation success.';
