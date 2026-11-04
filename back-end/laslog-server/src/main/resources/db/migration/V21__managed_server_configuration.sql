CREATE TABLE laslog.managed_servers (
    server_id uuid PRIMARY KEY,
    name varchar(64) NOT NULL CHECK(length(btrim(name)) BETWEEN 1 AND 64),
    summary varchar(500),
    state varchar(16) NOT NULL DEFAULT 'ACTIVE' CHECK(state IN ('ACTIVE','ARCHIVED')),
    application_intake varchar(8) NOT NULL DEFAULT 'PAUSED' CHECK(application_intake='PAUSED'),
    revision bigint NOT NULL DEFAULT 0 CHECK(revision>=0),
    current_rules_id uuid,
    rules_version bigint NOT NULL DEFAULT 0 CHECK(rules_version>=0),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    CHECK((current_rules_id IS NULL)=(rules_version=0))
);
CREATE TABLE laslog.server_rule_revisions (
    rules_id uuid PRIMARY KEY,
    server_id uuid NOT NULL REFERENCES laslog.managed_servers(server_id),
    version bigint NOT NULL CHECK(version>0),
    body text NOT NULL CHECK(length(btrim(body)) BETWEEN 1 AND 10000),
    publisher_principal_id uuid NOT NULL,
    published_at timestamptz NOT NULL,
    UNIQUE(server_id,version),
    UNIQUE(server_id,rules_id)
);
ALTER TABLE laslog.managed_servers ADD CONSTRAINT server_current_rules_owner FOREIGN KEY(server_id,current_rules_id)
    REFERENCES laslog.server_rule_revisions(server_id,rules_id);
CREATE TRIGGER server_rules_immutable BEFORE UPDATE OR DELETE ON laslog.server_rule_revisions
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TABLE laslog.server_resource_links (
    server_id uuid NOT NULL REFERENCES laslog.managed_servers(server_id),
    position integer NOT NULL CHECK(position BETWEEN 0 AND 19),
    label varchar(64) NOT NULL CHECK(length(btrim(label))>0),
    url varchar(2048) NOT NULL CHECK(url ~* '^https://'),
    PRIMARY KEY(server_id,position)
);
CREATE TABLE laslog.server_administrator_assignments (
    assignment_id uuid PRIMARY KEY,
    server_id uuid NOT NULL REFERENCES laslog.managed_servers(server_id),
    principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    created_at timestamptz NOT NULL,
    expires_at timestamptz,
    state varchar(24) NOT NULL CHECK(state IN ('ACTIVE','REVOKED','EXPIRED','MEMBERSHIP_REMOVAL')),
    ended_at timestamptz,
    CHECK(expires_at IS NULL OR expires_at>created_at),
    CHECK((state='ACTIVE')=(ended_at IS NULL))
);
CREATE UNIQUE INDEX server_admin_one_active ON laslog.server_administrator_assignments(server_id,principal_id) WHERE state='ACTIVE';
CREATE INDEX server_admin_principal_scope ON laslog.server_administrator_assignments(principal_id,server_id);
CREATE INDEX server_admin_expiry ON laslog.server_administrator_assignments(expires_at,server_id) WHERE state='ACTIVE' AND expires_at IS NOT NULL;
CREATE TABLE laslog.server_administrator_changes (
    event_id uuid PRIMARY KEY,
    assignment_id uuid NOT NULL,
    server_id uuid NOT NULL,
    principal_id uuid NOT NULL,
    actor_kind varchar(8) NOT NULL CHECK(actor_kind IN ('HUMAN','SYSTEM')),
    actor_issuer varchar(2048) NOT NULL,
    actor_subject uuid,
    action varchar(24) NOT NULL CHECK(action IN ('CREATED','REVOKED','EXPIRED','MEMBERSHIP_REMOVAL')),
    reason varchar(512) NOT NULL,
    occurred_at timestamptz NOT NULL,
    retain_until timestamptz NOT NULL CHECK(retain_until>occurred_at),
    CHECK((actor_kind='HUMAN')=(actor_subject IS NOT NULL))
);
CREATE TRIGGER server_admin_changes_append_only BEFORE UPDATE OR DELETE ON laslog.server_administrator_changes
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TABLE laslog.server_creation_receipts (
    actor_id uuid NOT NULL,
    idempotency_key varchar(128) NOT NULL,
    fingerprint varchar(64) NOT NULL CHECK(fingerprint ~ '^[0-9a-f]{64}$'),
    server_id uuid NOT NULL REFERENCES laslog.managed_servers(server_id),
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL CHECK(expires_at=created_at+interval '24 hours'),
    PRIMARY KEY(actor_id,idempotency_key)
);
INSERT INTO laslog.platform_responsibility_domains(domain_key) VALUES('servers');
ALTER TABLE laslog.local_password_reauthentication DROP CONSTRAINT local_password_reauthentication_return_path_check;
ALTER TABLE laslog.local_password_reauthentication ADD CONSTRAINT local_password_reauthentication_return_path_check
    CHECK(return_path IN ('/','/workspace','/servers'));
COMMENT ON TABLE laslog.managed_servers IS 'W07-A management configuration only; PAUSED intake, no whitelist, credential, connection or gameplay seed.';
