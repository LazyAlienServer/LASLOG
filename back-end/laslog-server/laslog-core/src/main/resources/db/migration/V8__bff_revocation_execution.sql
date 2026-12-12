ALTER TABLE laslog.local_login_sessions ADD COLUMN sso_client_id varchar(512);

CREATE TABLE laslog.token_revocation_tasks (
    task_id uuid PRIMARY KEY,
    registration_id varchar(128) NOT NULL,
    issuer varchar(2048) NOT NULL,
    client_id varchar(512) NOT NULL,
    token_hint varchar(16) NOT NULL CHECK (token_hint IN ('access_token','refresh_token')),
    digest_key_id varchar(128) NOT NULL,
    token_digest varchar(64) NOT NULL CHECK (token_digest ~ '^[0-9a-f]{64}$'),
    encryption_generation uuid NOT NULL,
    key_id varchar(128), nonce bytea, ciphertext bytea,
    state varchar(24) NOT NULL CHECK (state IN ('PENDING','RUNNING','ACKNOWLEDGED','FAILED')),
    attempts integer NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at timestamptz NOT NULL,
    lease_id uuid, lease_until timestamptz,
    accepted_at timestamptz NOT NULL,
    completed_at timestamptz,
    result_code varchar(32),
    retain_until timestamptz,
    secret_retain_until timestamptz,
    UNIQUE (registration_id,issuer,client_id,token_hint,digest_key_id,token_digest),
    CHECK ((key_id IS NULL AND nonce IS NULL AND ciphertext IS NULL)
        OR (key_id IS NOT NULL AND nonce IS NOT NULL AND ciphertext IS NOT NULL
            AND octet_length(nonce)=12 AND octet_length(ciphertext) BETWEEN 17 AND 262144)),
    CHECK ((state='RUNNING' AND lease_id IS NOT NULL AND lease_until IS NOT NULL)
        OR (state<>'RUNNING' AND lease_id IS NULL AND lease_until IS NULL)),
    CHECK ((state IN ('PENDING','RUNNING') AND completed_at IS NULL AND retain_until IS NULL AND ciphertext IS NOT NULL)
        OR (state IN ('ACKNOWLEDGED','FAILED') AND completed_at IS NOT NULL AND retain_until IS NOT NULL)),
    CHECK (state<>'ACKNOWLEDGED' OR ciphertext IS NULL),
    CHECK (state<>'FAILED' OR secret_retain_until IS NOT NULL)
);
CREATE INDEX token_revocation_tasks_due ON laslog.token_revocation_tasks(next_attempt_at,task_id)
    WHERE state IN ('PENDING','RUNNING');

ALTER TABLE laslog.token_revocation_jobs DROP CONSTRAINT token_revocation_jobs_state_check;
ALTER TABLE laslog.token_revocation_jobs ALTER COLUMN key_id DROP NOT NULL;
ALTER TABLE laslog.token_revocation_jobs ALTER COLUMN nonce DROP NOT NULL;
ALTER TABLE laslog.token_revocation_jobs ALTER COLUMN ciphertext DROP NOT NULL;
ALTER TABLE laslog.token_revocation_jobs ADD COLUMN task_id uuid REFERENCES laslog.token_revocation_tasks(task_id);
ALTER TABLE laslog.token_revocation_jobs ADD COLUMN completed_at timestamptz;
ALTER TABLE laslog.token_revocation_jobs ADD COLUMN retain_until timestamptz;
ALTER TABLE laslog.token_revocation_jobs ADD COLUMN import_next_at timestamptz NOT NULL DEFAULT '-infinity';
ALTER TABLE laslog.token_revocation_jobs ADD COLUMN import_code varchar(32);
ALTER TABLE laslog.token_revocation_jobs ADD CONSTRAINT token_revocation_jobs_execution_state
    CHECK (state IN ('PENDING','ACKNOWLEDGED','FAILED'));
ALTER TABLE laslog.token_revocation_jobs ADD CONSTRAINT token_revocation_jobs_material
    CHECK ((key_id IS NULL AND nonce IS NULL AND ciphertext IS NULL)
        OR (key_id IS NOT NULL AND nonce IS NOT NULL AND ciphertext IS NOT NULL));
COMMENT ON TABLE laslog.token_revocation_tasks IS
    'Known-token RFC7009 task; ACKNOWLEDGED means protocol completion, never unknown successor-family cleanup.';
