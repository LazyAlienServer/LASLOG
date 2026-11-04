CREATE TABLE laslog.bff_process_generation (
    singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    generation uuid
);
INSERT INTO laslog.bff_process_generation(singleton) VALUES (true);

CREATE TABLE laslog.local_login_sessions (
    login_id uuid PRIMARY KEY,
    process_generation uuid NOT NULL,
    issuer varchar(2048) NOT NULL CHECK (length(btrim(issuer)) > 0),
    subject uuid NOT NULL,
    sso_sid varchar(512),
    http_session_digest varchar(64) NOT NULL CHECK (http_session_digest ~ '^[0-9a-f]{64}$'),
    created_at timestamptz NOT NULL,
    idle_expires_at timestamptz NOT NULL,
    absolute_expires_at timestamptz NOT NULL,
    state varchar(8) NOT NULL CHECK (state IN ('ACTIVE', 'ENDED')),
    ended_at timestamptz,
    CHECK (created_at < idle_expires_at AND idle_expires_at <= absolute_expires_at),
    CHECK ((state = 'ACTIVE' AND ended_at IS NULL) OR (state = 'ENDED' AND ended_at IS NOT NULL)),
    UNIQUE (process_generation, http_session_digest)
);
CREATE INDEX local_login_sessions_identity ON laslog.local_login_sessions(issuer, subject) WHERE state = 'ACTIVE';

CREATE TABLE laslog.session_authorized_clients (
    login_id uuid NOT NULL REFERENCES laslog.local_login_sessions(login_id),
    registration_id varchar(128) NOT NULL CHECK (length(btrim(registration_id)) > 0),
    process_generation uuid NOT NULL,
    key_id varchar(128) NOT NULL CHECK (length(btrim(key_id)) > 0),
    nonce bytea NOT NULL CHECK (octet_length(nonce) = 12),
    ciphertext bytea NOT NULL CHECK (octet_length(ciphertext) BETWEEN 17 AND 262144),
    PRIMARY KEY (login_id, registration_id)
);

CREATE TABLE laslog.token_revocation_jobs (
    job_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    login_id uuid NOT NULL REFERENCES laslog.local_login_sessions(login_id),
    registration_id varchar(128) NOT NULL,
    process_generation uuid NOT NULL,
    key_id varchar(128) NOT NULL,
    nonce bytea NOT NULL CHECK (octet_length(nonce) = 12),
    ciphertext bytea NOT NULL CHECK (octet_length(ciphertext) BETWEEN 17 AND 262144),
    state varchar(16) NOT NULL DEFAULT 'PENDING' CHECK (state = 'PENDING'),
    accepted_at timestamptz NOT NULL,
    UNIQUE (login_id, registration_id)
);

COMMENT ON TABLE laslog.local_login_sessions IS
    'Restricted local login metadata only; no human profile or business authority. Restart ends login.';
COMMENT ON TABLE laslog.token_revocation_jobs IS
    'Encrypted local revocation intent; PENDING is not remote success. Worker leases/receipts remain pending.';
