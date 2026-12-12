CREATE TABLE laslog.session_refresh_result_receipts (
    attempt_id uuid PRIMARY KEY REFERENCES laslog.session_token_refresh_intents(attempt_id),
    key_id varchar(128) NOT NULL CHECK (length(btrim(key_id)) > 0),
    result_digest varchar(64) NOT NULL CHECK (result_digest ~ '^[0-9a-f]{64}$'),
    disposition varchar(8) NOT NULL CHECK (disposition IN ('APPLIED','QUEUED')),
    accepted_at timestamptz NOT NULL
);

COMMENT ON TABLE laslog.session_refresh_result_receipts IS
    'Local snapshot acceptance only; digest-bound replay is independent of later refreshes/session end and not remote revocation success.';
