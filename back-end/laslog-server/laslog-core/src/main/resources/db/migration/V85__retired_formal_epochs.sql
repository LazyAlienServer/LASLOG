-- Written only by the isolated offline maintenance transaction, never by the consumer.
CREATE TABLE laslog.formal_retired_epochs (
    issuer varchar(512) COLLATE "C" NOT NULL,
    recipient varchar(100) COLLATE "C" NOT NULL,
    epoch varchar(64) COLLATE "C" NOT NULL CHECK (epoch ~ '^[A-Za-z0-9._~-]{1,64}$'),
    next_epoch varchar(64) COLLATE "C" NOT NULL CHECK (next_epoch ~ '^[A-Za-z0-9._~-]{1,64}$' AND next_epoch <> epoch),
    admission_generation uuid NOT NULL,
    fence text NOT NULL CHECK (fence IN ('EPOCH_MISMATCH', 'HISTORY_LOST', 'HEAD_ROLLBACK', 'CONTRADICTION')),
    applied_through bigint NOT NULL,
    acknowledged_through bigint NOT NULL,
    upstream_oldest bigint NOT NULL,
    upstream_through bigint NOT NULL,
    new_upstream_oldest bigint NOT NULL,
    new_upstream_through bigint NOT NULL,
    signing_key_sha256 bytea NOT NULL CHECK (octet_length(signing_key_sha256) = 32),
    backup_sha256 bytea NOT NULL CHECK (octet_length(backup_sha256) = 32),
    terminal_inventory_sha256 bytea NOT NULL CHECK (octet_length(terminal_inventory_sha256) = 32),
    evidence_sha256 bytea NOT NULL CHECK (octet_length(evidence_sha256) = 32),
    ledger_id uuid NOT NULL,
    ledger_through bigint NOT NULL CHECK (ledger_through >= 0),
    retired_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    retired_by name NOT NULL DEFAULT session_user,
    PRIMARY KEY (issuer, recipient, epoch),
    CHECK (acknowledged_through >= 0 AND acknowledged_through <= applied_through
        AND applied_through <= upstream_through AND upstream_through < 9223372036854775807),
    CHECK (upstream_oldest BETWEEN 1 AND upstream_through + 1),
    CHECK (new_upstream_through BETWEEN 0 AND 9223372036854775806
        AND new_upstream_oldest BETWEEN 1 AND new_upstream_through + 1)
);

CREATE TABLE laslog.formal_retired_terminals (
    issuer varchar(512) COLLATE "C" NOT NULL,
    recipient varchar(100) COLLATE "C" NOT NULL,
    epoch varchar(64) COLLATE "C" NOT NULL,
    kind text NOT NULL CHECK (kind IN ('ACCOUNT_DELETED', 'PARTICIPATION_REVOKED')),
    scope_ref uuid NOT NULL,
    authoritative_version bigint NOT NULL CHECK (authoritative_version > 0),
    PRIMARY KEY (issuer, recipient, epoch, kind, scope_ref),
    FOREIGN KEY (issuer, recipient, epoch) REFERENCES laslog.formal_retired_epochs (issuer, recipient, epoch)
);

CREATE TRIGGER formal_retired_epochs_immutable BEFORE UPDATE OR DELETE ON laslog.formal_retired_epochs
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TRIGGER formal_retired_terminals_immutable BEFORE UPDATE OR DELETE ON laslog.formal_retired_terminals
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
REVOKE ALL ON laslog.formal_retired_epochs, laslog.formal_retired_terminals FROM PUBLIC;
