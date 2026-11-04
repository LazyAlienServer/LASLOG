ALTER TABLE laslog.managed_servers ADD CONSTRAINT archived_server_pauses_intake CHECK(state<>'ARCHIVED' OR application_intake='PAUSED');
ALTER TABLE laslog.whitelist_applications DROP CONSTRAINT whitelist_applications_check;
ALTER TABLE laslog.whitelist_applications ADD CONSTRAINT whitelist_applications_check CHECK(
    (state='SUBMITTED' AND ended_at IS NULL AND end_reason IS NULL)
    OR (state='WITHDRAWN' AND ended_at IS NOT NULL AND end_reason='VOLUNTARY_WITHDRAWAL')
    OR (state='CLOSED' AND ended_at IS NOT NULL AND (end_reason IN ('MEMBERSHIP_REMOVAL','SERVER_ARCHIVED')
        OR (source='VISITOR_SELF' AND end_reason='VISITOR_ACCESS_ENDED')
        OR (renewal_entitlement_id IS NOT NULL AND end_reason='ENTITLEMENT_ENDED')))
    OR (state='APPROVED' AND ended_at IS NOT NULL AND end_reason='APPLICATION_APPROVED')
    OR (state='REJECTED' AND ended_at IS NOT NULL AND end_reason='APPLICATION_REJECTED'));
CREATE TABLE laslog.server_lifecycle_changes (
    event_id uuid PRIMARY KEY,
    server_id uuid NOT NULL,
    action varchar(8) NOT NULL CHECK(action IN ('ARCHIVE','RESTORE')),
    actor_principal_id uuid NOT NULL,
    reason varchar(512) NOT NULL CHECK(length(btrim(reason))>0),
    revision bigint NOT NULL CHECK(revision>0),
    closed_applications integer NOT NULL CHECK(closed_applications BETWEEN 0 AND 1000),
    email_status varchar(24) NOT NULL CHECK(email_status='CHANNEL_UNAVAILABLE'),
    occurred_at timestamptz NOT NULL,
    retain_until timestamptz NOT NULL CHECK(retain_until>occurred_at),
    CHECK(action='ARCHIVE' OR closed_applications=0),
    UNIQUE(server_id,revision)
);
CREATE TRIGGER server_lifecycle_changes_append_only BEFORE UPDATE OR DELETE ON laslog.server_lifecycle_changes
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
COMMENT ON TABLE laslog.server_lifecycle_changes IS 'W07-J local reversible lifecycle evidence, no deletion countdown or physical game ACK; retained evidence follows separate deletion/retention governance.';
