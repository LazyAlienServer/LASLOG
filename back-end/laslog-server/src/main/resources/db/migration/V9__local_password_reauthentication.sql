CREATE TABLE laslog.local_password_reauthentication (
    login_id uuid PRIMARY KEY REFERENCES laslog.local_login_sessions(login_id),
    process_generation uuid NOT NULL,
    transaction_id uuid NOT NULL UNIQUE,
    state varchar(16) NOT NULL CHECK (state IN ('PREPARED', 'BOUND', 'CONSUMED', 'FAILED')),
    return_path varchar(32) NOT NULL CHECK (return_path IN ('/', '/workspace')),
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL CHECK (expires_at = created_at + interval '5 minutes'),
    state_digest varchar(64) CHECK (state_digest ~ '^[0-9a-f]{64}$'),
    auth_time timestamptz,
    evidence_expires_at timestamptz,
    CHECK ((state = 'PREPARED' AND state_digest IS NULL) OR state <> 'PREPARED'),
    CHECK (state NOT IN ('BOUND','CONSUMED') OR state_digest IS NOT NULL),
    CHECK ((state = 'CONSUMED' AND auth_time IS NOT NULL
        AND evidence_expires_at = auth_time + interval '15 minutes')
        OR (state <> 'CONSUMED' AND auth_time IS NULL AND evidence_expires_at IS NULL))
);
COMMENT ON TABLE laslog.local_password_reauthentication IS
    'One current browser-login-bound password transaction/evidence slot. No passwords, OAuth state, nonce, PKCE or identity tokens. Restart/end removes usability.';
