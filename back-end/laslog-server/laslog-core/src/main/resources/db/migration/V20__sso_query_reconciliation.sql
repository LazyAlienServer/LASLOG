CREATE TABLE laslog.sso_reconciliation_workers (
    issuer varchar(2048) PRIMARY KEY,
    generation uuid NOT NULL,
    last_discovered_at timestamptz,
    capacity_exceeded boolean NOT NULL DEFAULT false
);
CREATE TABLE laslog.sso_query_cooldowns (
    issuer varchar(2048) PRIMARY KEY,
    cooldown_until timestamptz NOT NULL
);
CREATE TABLE laslog.sso_reconciliation_tasks (
    issuer varchar(2048) NOT NULL,
    subject uuid NOT NULL,
    active boolean NOT NULL,
    discovered_at timestamptz NOT NULL,
    source_seen_at timestamptz NOT NULL,
    state varchar(16) NOT NULL DEFAULT 'READY' CHECK(state IN ('READY','LEASED','STOPPED','TERMINAL')),
    next_at timestamptz NOT NULL,
    lease_id uuid,
    lease_until timestamptz,
    lease_generation uuid,
    failures integer NOT NULL DEFAULT 0 CHECK(failures BETWEEN 0 AND 30),
    last_query_started_at timestamptz,
    last_succeeded_at timestamptz,
    last_query_id uuid,
    last_outcome varchar(32),
    PRIMARY KEY(issuer,subject),
    CHECK((state='LEASED')=(lease_id IS NOT NULL AND lease_until IS NOT NULL AND lease_generation IS NOT NULL)),
    CHECK(state='LEASED' OR (lease_id IS NULL AND lease_until IS NULL AND lease_generation IS NULL))
);
CREATE INDEX sso_reconciliation_due ON laslog.sso_reconciliation_tasks(issuer,active,next_at,subject) WHERE state='READY';
CREATE INDEX sso_reconciliation_leases ON laslog.sso_reconciliation_tasks(issuer,lease_until) WHERE state='LEASED';
COMMENT ON TABLE laslog.sso_reconciliation_tasks IS 'Deduplicated known-subject query work; no credentials, business grants, game connection or domain deletion receipt.';
