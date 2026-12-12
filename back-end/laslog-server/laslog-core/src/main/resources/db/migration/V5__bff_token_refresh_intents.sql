ALTER TABLE laslog.session_authorized_clients ADD COLUMN revision bigint NOT NULL DEFAULT 0
    CHECK (revision >= 0);

CREATE TABLE laslog.session_token_refresh_intents (
    attempt_id uuid PRIMARY KEY,
    login_id uuid NOT NULL REFERENCES laslog.local_login_sessions(login_id),
    registration_id varchar(128) NOT NULL,
    process_generation uuid NOT NULL,
    expected_revision bigint NOT NULL CHECK (expected_revision >= 0),
    state varchar(16) NOT NULL CHECK (state IN ('PENDING', 'APPLIED', 'QUEUED', 'UNCERTAIN')),
    started_at timestamptz NOT NULL,
    resolved_at timestamptz,
    CHECK ((state = 'PENDING' AND resolved_at IS NULL) OR (state <> 'PENDING' AND resolved_at IS NOT NULL))
);
CREATE UNIQUE INDEX session_token_refresh_one_pending
    ON laslog.session_token_refresh_intents(login_id, registration_id) WHERE state = 'PENDING';

ALTER TABLE laslog.token_revocation_jobs
    DROP CONSTRAINT token_revocation_jobs_login_id_registration_id_key;
ALTER TABLE laslog.token_revocation_jobs
    ADD COLUMN source_id uuid NOT NULL DEFAULT '00000000-0000-0000-0000-000000000000';
ALTER TABLE laslog.token_revocation_jobs
    ADD CONSTRAINT token_revocation_jobs_source_unique UNIQUE (login_id, registration_id, source_id);

COMMENT ON TABLE laslog.session_token_refresh_intents IS
    'Committed before external refresh; unresolved attempts forbid reuse of the old snapshot. UNCERTAIN requires investigation.';
