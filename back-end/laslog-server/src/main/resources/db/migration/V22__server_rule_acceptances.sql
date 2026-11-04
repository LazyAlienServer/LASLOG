ALTER TABLE laslog.server_rule_revisions ADD CONSTRAINT server_rules_acceptance_reference
    UNIQUE(server_id,rules_id,version);
CREATE TABLE laslog.server_rule_acceptances (
    acceptance_id uuid PRIMARY KEY,
    principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    server_id uuid NOT NULL,
    rules_id uuid NOT NULL,
    rules_version bigint NOT NULL CHECK(rules_version>0),
    accepted_at timestamptz NOT NULL,
    source varchar(16) NOT NULL CHECK(source='SELF_CONFIRMED'),
    FOREIGN KEY(server_id,rules_id,rules_version)
        REFERENCES laslog.server_rule_revisions(server_id,rules_id,version),
    UNIQUE(principal_id,server_id,rules_id)
);
CREATE TRIGGER server_rule_acceptances_immutable BEFORE UPDATE OR DELETE ON laslog.server_rule_acceptances
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
COMMENT ON TABLE laslog.server_rule_acceptances IS
    'W07-B own immutable acknowledgement of exact plain rules; no membership, visitor qualification, whitelist or game grant.';
