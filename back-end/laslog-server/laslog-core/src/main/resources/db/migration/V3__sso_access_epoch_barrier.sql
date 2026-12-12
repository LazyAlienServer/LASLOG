ALTER TABLE laslog.observed_sso_access ADD COLUMN state_epoch varchar(64);

CREATE TABLE laslog.sso_deleted_principals (
    issuer varchar(2048) NOT NULL,
    subject uuid NOT NULL,
    first_observed_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (issuer, subject)
);

INSERT INTO laslog.sso_deleted_principals(issuer, subject)
SELECT issuer, subject FROM laslog.observed_sso_access WHERE reason = 'ACCOUNT_DELETED'
ON CONFLICT DO NOTHING;

-- V2 observations have no recovery namespace and cannot be safely carried across startup.
DELETE FROM laslog.observed_sso_access;
ALTER TABLE laslog.observed_sso_access ALTER COLUMN state_epoch SET NOT NULL;
ALTER TABLE laslog.observed_sso_access ADD CONSTRAINT observed_sso_access_epoch_not_blank
    CHECK (length(btrim(state_epoch)) > 0);

CREATE TABLE laslog.sso_access_epoch_barrier (
    issuer varchar(2048) PRIMARY KEY,
    current_epoch varchar(64),
    generation uuid NOT NULL,
    blocked boolean NOT NULL DEFAULT false,
    CHECK (current_epoch IS NULL OR length(btrim(current_epoch)) > 0),
    CHECK (current_epoch IS NOT NULL OR blocked)
);

CREATE TABLE laslog.sso_retired_access_epochs (
    issuer varchar(2048) NOT NULL REFERENCES laslog.sso_access_epoch_barrier(issuer) ON DELETE CASCADE,
    state_epoch varchar(64) NOT NULL,
    retired_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (issuer, state_epoch)
);

COMMENT ON TABLE laslog.sso_access_epoch_barrier IS
    'Durable issuer generation barrier; unexpected epochs block observations until explicit reconciliation.';
