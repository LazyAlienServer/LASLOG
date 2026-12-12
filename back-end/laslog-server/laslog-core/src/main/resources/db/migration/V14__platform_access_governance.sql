CREATE TABLE laslog.platform_responsibility_domains (
    domain_key varchar(48) PRIMARY KEY CHECK (domain_key ~ '^[a-z][a-z0-9_-]{0,47}$')
);
CREATE TABLE laslog.platform_access_changes (
    event_id uuid PRIMARY KEY,
    actor_issuer varchar(2048) NOT NULL,
    actor_subject uuid NOT NULL,
    target_principal_id uuid NOT NULL,
    action varchar(24) NOT NULL CHECK (action IN ('SUSPEND','RESTORE_ACCESS','DEMOTE')),
    before_member boolean NOT NULL,
    after_member boolean NOT NULL,
    before_suspended boolean NOT NULL,
    after_suspended boolean NOT NULL,
    authority_revision bigint NOT NULL CHECK (authority_revision > 0),
    impact_digest varchar(64) NOT NULL CHECK (impact_digest ~ '^[0-9a-f]{64}$'),
    reason varchar(512) NOT NULL CHECK (length(btrim(reason)) > 0),
    occurred_at timestamptz NOT NULL,
    retain_until timestamptz NOT NULL CHECK (retain_until > occurred_at),
    CHECK (before_member <> after_member OR before_suspended <> after_suspended)
);
CREATE TRIGGER platform_access_changes_append_only BEFORE UPDATE OR DELETE ON laslog.platform_access_changes
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
COMMENT ON TABLE laslog.platform_responsibility_domains IS 'Responsibility owners register by migration and must provide a matching atomic cleanup participant. No absent domain seed.';
