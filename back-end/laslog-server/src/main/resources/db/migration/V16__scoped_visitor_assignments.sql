ALTER TABLE laslog.platform_audit_events ADD COLUMN actor_kind varchar(8) NOT NULL DEFAULT 'HUMAN' CHECK (actor_kind IN ('HUMAN','SYSTEM'));
ALTER TABLE laslog.platform_audit_events ALTER COLUMN actor_subject DROP NOT NULL;
ALTER TABLE laslog.platform_audit_events ADD CONSTRAINT platform_audit_actor_identity CHECK ((actor_kind='HUMAN' AND actor_subject IS NOT NULL) OR (actor_kind='SYSTEM' AND actor_subject IS NULL));
CREATE TABLE laslog.visitor_resource_domains (
    scope_type varchar(16) PRIMARY KEY CHECK (scope_type IN ('SERVER','PROJECT','WORK','ANNOUNCEMENT','POLL'))
);
CREATE TABLE laslog.visitor_access_assignments (
    assignment_id uuid PRIMARY KEY,
    principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    capability varchar(48) NOT NULL,
    scope_type varchar(16) NOT NULL,
    scope_id uuid NOT NULL,
    created_at timestamptz NOT NULL,
    expires_at timestamptz,
    state varchar(16) NOT NULL CHECK (state IN ('ACTIVE','REVOKED','EXPIRED')),
    revision bigint NOT NULL DEFAULT 0 CHECK (revision >= 0),
    ended_at timestamptz,
    CHECK (expires_at IS NULL OR expires_at > created_at),
    CHECK ((state='ACTIVE')=(ended_at IS NULL)),
    CHECK ((capability IN ('server.content.read','server.access.qualify') AND scope_type='SERVER')
        OR (capability='project.content.read' AND scope_type='PROJECT')
        OR (capability='work.read' AND scope_type='WORK')
        OR (capability='announcement.read' AND scope_type='ANNOUNCEMENT')
        OR (capability IN ('poll.read','poll.vote') AND scope_type='POLL'))
);
CREATE INDEX visitor_assignment_principal ON laslog.visitor_access_assignments(principal_id,created_at,assignment_id);
CREATE INDEX visitor_assignment_effective ON laslog.visitor_access_assignments(principal_id,capability,scope_id) WHERE state='ACTIVE';
CREATE INDEX visitor_assignment_expiry ON laslog.visitor_access_assignments(expires_at,assignment_id) WHERE state='ACTIVE' AND expires_at IS NOT NULL;
CREATE TABLE laslog.visitor_assignment_changes (
    event_id uuid PRIMARY KEY,
    assignment_id uuid NOT NULL,
    principal_id uuid NOT NULL,
    actor_issuer varchar(2048) NOT NULL,
    actor_subject uuid,
    action varchar(16) NOT NULL CHECK (action IN ('CREATED','EXPIRY_CHANGED','REVOKED','EXPIRED')),
    before_expires_at timestamptz,
    after_expires_at timestamptz,
    reason varchar(512) NOT NULL,
    authority_revision bigint NOT NULL CHECK (authority_revision > 0),
    occurred_at timestamptz NOT NULL,
    retain_until timestamptz NOT NULL CHECK (retain_until > occurred_at)
);
CREATE TRIGGER visitor_assignment_changes_append_only BEFORE UPDATE OR DELETE ON laslog.visitor_assignment_changes
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
COMMENT ON TABLE laslog.visitor_resource_domains IS 'Actual owning domains register by migration and must supply matching storage-backed visitor resource adapters; initially empty.';
COMMENT ON TABLE laslog.visitor_access_assignments IS 'Independent scoped capability only; content admission and per-domain eligibility still required. No role, membership or Minecraft allow.';
