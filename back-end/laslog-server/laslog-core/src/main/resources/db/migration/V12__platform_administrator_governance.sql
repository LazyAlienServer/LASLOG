CREATE TABLE laslog.platform_administrator_changes (
    event_id uuid PRIMARY KEY,
    actor_issuer varchar(2048) NOT NULL,
    actor_subject uuid NOT NULL,
    target_principal_id uuid NOT NULL,
    target_issuer varchar(2048) NOT NULL,
    target_subject uuid NOT NULL,
    before_active boolean NOT NULL,
    after_active boolean NOT NULL,
    authority_revision bigint NOT NULL CHECK (authority_revision > 0),
    occurred_at timestamptz NOT NULL,
    CHECK (before_active <> after_active)
);
CREATE TRIGGER platform_administrator_changes_append_only BEFORE UPDATE OR DELETE ON laslog.platform_administrator_changes
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TABLE laslog.platform_administrator_change_reasons (
    event_id uuid PRIMARY KEY REFERENCES laslog.platform_administrator_changes(event_id),
    reason varchar(512) NOT NULL CHECK (length(btrim(reason)) > 0),
    retain_until timestamptz NOT NULL
);
CREATE TRIGGER platform_administrator_reasons_append_only BEFORE UPDATE OR DELETE ON laslog.platform_administrator_change_reasons
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
COMMENT ON TABLE laslog.platform_administrator_changes IS 'Permanent minimal assignment change evidence; no free reason, credentials or profile snapshot.';
COMMENT ON TABLE laslog.platform_administrator_change_reasons IS 'Two-calendar-year free reason evidence; governed expiry purge remains separate from minimal permanent history.';
