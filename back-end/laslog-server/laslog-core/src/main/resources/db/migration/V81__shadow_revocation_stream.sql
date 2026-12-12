-- Isolated evidence only. No authentication or business request path reads these tables.
CREATE TABLE laslog.shadow_streams (
    stream_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    issuer varchar(512) COLLATE "C" NOT NULL CHECK (issuer <> ''),
    recipient varchar(128) COLLATE "C" NOT NULL CHECK (recipient <> ''),
    epoch varchar(128) COLLATE "C" NOT NULL CHECK (epoch <> ''),
    applied_through bigint NOT NULL DEFAULT 0 CHECK (applied_through >= 0),
    upstream_oldest bigint NOT NULL DEFAULT 1 CHECK (upstream_oldest > 0),
    upstream_through bigint NOT NULL DEFAULT 0 CHECK (upstream_through BETWEEN 0 AND 9223372036854775806),
    receipt_floor bigint NOT NULL DEFAULT 1 CHECK (receipt_floor > 0),
    fence varchar(24) CHECK (fence IN ('EPOCH_MISMATCH','HISTORY_LOST','HEAD_ROLLBACK','CONTRADICTION','CAPACITY_EXCEEDED')),
    participation_limit integer NOT NULL CHECK (participation_limit > 0),
    participation_count integer NOT NULL DEFAULT 0 CHECK (participation_count BETWEEN 0 AND participation_limit),
    UNIQUE (issuer, recipient),
    CHECK (applied_through <= upstream_through),
    CHECK (upstream_oldest <= upstream_through + 1),
    CHECK (receipt_floor <= applied_through + 1),
    CHECK (fence IS NOT NULL OR upstream_oldest <= applied_through + 1)
);

CREATE TABLE laslog.shadow_stream_epochs (
    stream_id bigint NOT NULL REFERENCES laslog.shadow_streams(stream_id),
    epoch varchar(128) COLLATE "C" NOT NULL CHECK (epoch <> ''),
    retired_at timestamptz,
    PRIMARY KEY (stream_id, epoch)
);
CREATE UNIQUE INDEX shadow_stream_one_current_epoch ON laslog.shadow_stream_epochs(stream_id) WHERE retired_at IS NULL;
ALTER TABLE laslog.shadow_streams ADD FOREIGN KEY (stream_id, epoch)
    REFERENCES laslog.shadow_stream_epochs(stream_id, epoch) DEFERRABLE INITIALLY DEFERRED;

-- Recent receipt commitments verify ACK-loss replay without storing raw event IDs or payloads.
CREATE TABLE laslog.shadow_stream_receipts (
    stream_id bigint NOT NULL,
    epoch varchar(128) COLLATE "C" NOT NULL,
    sequence bigint NOT NULL CHECK (sequence > 0),
    event_identity bytea NOT NULL CHECK (octet_length(event_identity) = 32),
    fingerprint bytea NOT NULL CHECK (octet_length(fingerprint) = 32),
    received_at timestamptz NOT NULL,
    PRIMARY KEY (stream_id, epoch, sequence),
    UNIQUE (stream_id, epoch, event_identity),
    FOREIGN KEY (stream_id, epoch) REFERENCES laslog.shadow_stream_epochs(stream_id, epoch)
);

CREATE TABLE laslog.shadow_stream_facts (
    stream_id bigint NOT NULL,
    epoch varchar(128) COLLATE "C" NOT NULL,
    subject_ref varchar(256) COLLATE "C" NOT NULL CHECK (subject_ref <> ''),
    family varchar(16) NOT NULL,
    kind varchar(24) NOT NULL,
    authoritative_version bigint NOT NULL CHECK (authoritative_version > 0),
    sequence bigint NOT NULL CHECK (sequence > 0),
    PRIMARY KEY (stream_id, epoch, family, subject_ref),
    FOREIGN KEY (stream_id, epoch) REFERENCES laslog.shadow_stream_epochs(stream_id, epoch),
    CHECK ((family = 'ACCOUNT' AND kind IN ('ACCOUNT_ALLOWED','ACCOUNT_DENIED','ACCOUNT_DELETED'))
        OR (family = 'PARTICIPATION' AND kind = 'PARTICIPATION_REVOKED'))
);
