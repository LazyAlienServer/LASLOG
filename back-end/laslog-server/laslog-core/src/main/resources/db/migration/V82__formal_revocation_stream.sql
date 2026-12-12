-- V81 was shadow evidence only: neither its scope/epoch nor any prefix, receipt, or fact
-- is authority for the formal recipient. Require an independently pinned zero genesis.
DROP TABLE laslog.shadow_stream_receipts, laslog.shadow_stream_facts,
    laslog.shadow_stream_epochs, laslog.shadow_streams;

CREATE TABLE laslog.formal_streams (
    stream_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    issuer varchar(512) COLLATE "C" NOT NULL CHECK (issuer <> ''),
    recipient varchar(100) COLLATE "C" NOT NULL CHECK (recipient <> ''),
    epoch varchar(64) COLLATE "C" NOT NULL CHECK (epoch ~ '^[A-Za-z0-9._~-]{1,64}$'),
    applied_through bigint NOT NULL DEFAULT 0 CHECK (applied_through >= 0),
    upstream_oldest bigint NOT NULL DEFAULT 1 CHECK (upstream_oldest > 0),
    upstream_through bigint NOT NULL DEFAULT 0 CHECK (upstream_through BETWEEN 0 AND 9223372036854775806),
    admission_generation uuid NOT NULL DEFAULT gen_random_uuid(),
    acknowledged_through bigint NOT NULL DEFAULT 0 CHECK (acknowledged_through >= 0),
    receipt_floor bigint NOT NULL DEFAULT 1 CHECK (receipt_floor > 0),
    caught_up boolean NOT NULL DEFAULT false,
    fence text CHECK (fence IN ('EPOCH_MISMATCH', 'HISTORY_LOST', 'HEAD_ROLLBACK', 'CONTRADICTION')),
    snapshot_id uuid,
    snapshot_cut bigint,
    recovery_through bigint,
    UNIQUE (issuer, recipient),
    CHECK (acknowledged_through <= applied_through AND applied_through <= upstream_through),
    CHECK (upstream_oldest <= upstream_through + 1 AND receipt_floor <= applied_through + 1),
    CHECK (fence IS NOT NULL OR upstream_oldest <= applied_through + 1),
    CHECK (fence IS NULL OR NOT caught_up),
    CHECK ((snapshot_id IS NULL) = (snapshot_cut IS NULL)),
    CHECK (recovery_through IS NULL OR (fence IS NOT DISTINCT FROM 'HISTORY_LOST'
        AND recovery_through = upstream_through AND upstream_oldest <= applied_through + 1)),
    CHECK (snapshot_cut IS NULL OR (recovery_through IS NOT NULL AND snapshot_cut = applied_through))
);

CREATE TABLE laslog.formal_stream_receipts (
    stream_id bigint NOT NULL REFERENCES laslog.formal_streams (stream_id),
    sequence bigint NOT NULL CHECK (sequence > 0),
    event_identity bytea NOT NULL CHECK (octet_length(event_identity) = 32),
    fingerprint bytea NOT NULL CHECK (octet_length(fingerprint) = 32),
    PRIMARY KEY (stream_id, sequence),
    UNIQUE (stream_id, event_identity)
);

CREATE TABLE laslog.formal_stream_facts (
    stream_id bigint NOT NULL REFERENCES laslog.formal_streams (stream_id),
    family text NOT NULL,
    invalidated_after bigint NOT NULL CHECK (invalidated_after >= 0),
    scope_ref uuid NOT NULL,
    kind text NOT NULL,
    authoritative_version bigint NOT NULL CHECK (authoritative_version > 0),
    PRIMARY KEY (stream_id, family, scope_ref),
    CHECK ((family = 'ACCOUNT' AND kind IN ('ACCOUNT_ALLOWED', 'ACCOUNT_DENIED', 'ACCOUNT_DELETED'))
        OR (family = 'PARTICIPATION' AND kind = 'PARTICIPATION_REVOKED'))
);
