CREATE TABLE laslog.notification_preferences (
    principal_id uuid PRIMARY KEY REFERENCES laslog.platform_profiles(principal_id),
    whitelist_reminders_enabled boolean NOT NULL,
    revision bigint NOT NULL CHECK(revision>0), updated_at timestamptz NOT NULL
);
CREATE SEQUENCE laslog.whitelist_reminder_scan_order;
CREATE TABLE laslog.whitelist_reminder_scopes (
    principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    server_id uuid NOT NULL REFERENCES laslog.managed_servers(server_id),
    checked_order bigint NOT NULL DEFAULT 0 CHECK(checked_order>=0),
    PRIMARY KEY(principal_id,server_id)
);
CREATE INDEX whitelist_reminder_rotation ON laslog.whitelist_reminder_scopes(checked_order,principal_id,server_id);
CREATE TABLE laslog.whitelist_reminder_deliveries (
    event_id uuid PRIMARY KEY,
    principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    server_id uuid NOT NULL REFERENCES laslog.managed_servers(server_id),
    effective_until timestamptz NOT NULL, stage_days integer NOT NULL CHECK(stage_days IN(30,7,1)),
    created_at timestamptz NOT NULL CHECK(created_at<effective_until),
    UNIQUE(principal_id,server_id,effective_until,stage_days)
);
CREATE FUNCTION laslog.queue_whitelist_reminder_scope() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE affected integer;
BEGIN
    -- Qualification-only heads are not whitelist sources. Real entitlement FKs own resource identity.
    IF NOT EXISTS(SELECT 1 FROM laslog.whitelist_entitlements WHERE principal_id=NEW.principal_id AND server_id=NEW.server_id) THEN
        RETURN NULL;
    END IF;
    INSERT INTO laslog.whitelist_reminder_scopes(principal_id,server_id) VALUES(NEW.principal_id,NEW.server_id)
        ON CONFLICT(principal_id,server_id) DO UPDATE SET checked_order=laslog.whitelist_reminder_scopes.checked_order;
    GET DIAGNOSTICS affected=ROW_COUNT;
    IF affected<>1 THEN RAISE EXCEPTION 'Reminder discovery write missing'; END IF;
    RETURN NULL;
END $$;
CREATE TRIGGER whitelist_reminder_scope_queue AFTER INSERT OR UPDATE ON laslog.whitelist_support_heads
    FOR EACH ROW EXECUTE FUNCTION laslog.queue_whitelist_reminder_scope();
INSERT INTO laslog.whitelist_reminder_scopes(principal_id,server_id)
    SELECT h.principal_id,h.server_id FROM laslog.whitelist_support_heads h
    JOIN laslog.platform_profiles p USING(principal_id) JOIN laslog.managed_servers s USING(server_id)
    WHERE EXISTS(SELECT 1 FROM laslog.whitelist_entitlements e WHERE e.principal_id=h.principal_id AND e.server_id=h.server_id);
COMMENT ON TABLE laslog.whitelist_reminder_deliveries IS 'Historical union-deadline/stage receipt, not current support or game ALLOW; atomic with local inbox delivery.';
CREATE TRIGGER whitelist_reminder_delivery_append_only BEFORE UPDATE OR DELETE ON laslog.whitelist_reminder_deliveries
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
