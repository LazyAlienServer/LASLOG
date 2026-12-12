CREATE TABLE laslog.whitelist_entitlement_extensions (
    extension_id uuid PRIMARY KEY,
    entitlement_id uuid NOT NULL,
    principal_id uuid NOT NULL,
    server_id uuid NOT NULL,
    actor_principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    previous_expires_at timestamptz NOT NULL,
    expires_at timestamptz,
    revision bigint NOT NULL CHECK(revision>0),
    reason varchar(512) NOT NULL CHECK(length(btrim(reason))>0),
    extended_at timestamptz NOT NULL CHECK(extended_at<previous_expires_at),
    CHECK(expires_at IS NULL OR expires_at>previous_expires_at),
    UNIQUE(entitlement_id,revision),
    FOREIGN KEY(entitlement_id,principal_id,server_id) REFERENCES laslog.whitelist_entitlements(entitlement_id,principal_id,server_id)
);
CREATE TRIGGER whitelist_extension_append_only BEFORE UPDATE OR DELETE ON laslog.whitelist_entitlement_extensions
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE OR REPLACE FUNCTION laslog.protect_whitelist_entitlement() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Entitlement history is immutable'; END IF;
    IF OLD.state<>'ACTIVE' OR NEW.revision<>OLD.revision+1
        OR (NEW.entitlement_id,NEW.principal_id,NEW.server_id,NEW.application_id,NEW.source,NEW.eligibility,NEW.created_at)
            IS DISTINCT FROM (OLD.entitlement_id,OLD.principal_id,OLD.server_id,OLD.application_id,OLD.source,OLD.eligibility,OLD.created_at)
        THEN RAISE EXCEPTION 'Invalid entitlement transition'; END IF;
    IF NEW.state='ACTIVE' THEN
        IF OLD.expires_at IS NULL OR (NEW.expires_at IS NOT NULL AND NEW.expires_at<=OLD.expires_at)
            OR NEW.ended_at IS NOT NULL THEN RAISE EXCEPTION 'Invalid entitlement extension'; END IF;
    ELSIF NEW.state NOT IN ('EXPIRED','MEMBERSHIP_REMOVAL','ADMINISTRATIVE_REMOVAL','VOLUNTARY_SURRENDER')
        OR NEW.expires_at IS DISTINCT FROM OLD.expires_at THEN RAISE EXCEPTION 'Invalid entitlement ending'; END IF;
    RETURN NEW;
END $$;
CREATE FUNCTION laslog.verify_entitlement_extension() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE evidence laslog.whitelist_entitlement_extensions%ROWTYPE; entitlement laslog.whitelist_entitlements%ROWTYPE;
BEGIN
    IF TG_TABLE_NAME='whitelist_entitlements' THEN
        IF NEW.state<>'ACTIVE' THEN RETURN NULL; END IF;
        SELECT * INTO evidence FROM laslog.whitelist_entitlement_extensions WHERE entitlement_id=NEW.entitlement_id AND revision=NEW.revision;
        IF evidence.extension_id IS NULL OR evidence.previous_expires_at IS DISTINCT FROM OLD.expires_at
            OR evidence.expires_at IS DISTINCT FROM NEW.expires_at THEN RAISE EXCEPTION 'Extension evidence missing'; END IF;
    ELSE
        SELECT * INTO entitlement FROM laslog.whitelist_entitlements WHERE entitlement_id=NEW.entitlement_id;
        IF entitlement.state<>'ACTIVE' OR entitlement.revision<>NEW.revision OR entitlement.expires_at IS DISTINCT FROM NEW.expires_at
            THEN RAISE EXCEPTION 'Extension does not match entitlement'; END IF;
    END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER whitelist_extension_transition AFTER UPDATE ON laslog.whitelist_entitlements
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION laslog.verify_entitlement_extension();
CREATE CONSTRAINT TRIGGER whitelist_extension_integrity AFTER INSERT ON laslog.whitelist_entitlement_extensions
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION laslog.verify_entitlement_extension();
ALTER TABLE laslog.whitelist_entitlement_changes DROP CONSTRAINT whitelist_entitlement_changes_action_check;
ALTER TABLE laslog.whitelist_entitlement_changes ADD CONSTRAINT whitelist_entitlement_changes_action_check
    CHECK(action IN ('CREATED','EXPIRED','MEMBERSHIP_REMOVAL','ADMINISTRATIVE_REMOVAL','VOLUNTARY_SURRENDER','EXTENDED'));
CREATE TABLE laslog.whitelist_cooldown_overrides (
    override_id uuid PRIMARY KEY,
    principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    server_id uuid NOT NULL REFERENCES laslog.managed_servers(server_id),
    actor_principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    impact_digest varchar(64) NOT NULL CHECK(impact_digest ~ '^[0-9a-f]{64}$'),
    reason varchar(512) NOT NULL CHECK(length(btrim(reason))>0),
    ended_at timestamptz NOT NULL,
    UNIQUE(override_id,principal_id,server_id)
);
CREATE TABLE laslog.whitelist_cooldown_override_sources (
    override_id uuid NOT NULL,
    principal_id uuid NOT NULL,
    server_id uuid NOT NULL,
    kind varchar(24) NOT NULL CHECK(kind IN ('WITHDRAWAL','REJECTION','ADMINISTRATIVE_REMOVAL')),
    source_id uuid NOT NULL,
    source_ended_at timestamptz NOT NULL,
    cooldown_until timestamptz NOT NULL CHECK(cooldown_until>source_ended_at),
    PRIMARY KEY(kind,source_id),
    FOREIGN KEY(override_id,principal_id,server_id) REFERENCES laslog.whitelist_cooldown_overrides(override_id,principal_id,server_id)
);
CREATE TRIGGER cooldown_override_append_only BEFORE UPDATE OR DELETE ON laslog.whitelist_cooldown_overrides
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TRIGGER cooldown_override_source_append_only BEFORE UPDATE OR DELETE ON laslog.whitelist_cooldown_override_sources
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE FUNCTION laslog.verify_cooldown_override_source() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE principal uuid; server uuid; ended timestamptz; source_state text; event_time timestamptz;
BEGIN
    IF NEW.kind='ADMINISTRATIVE_REMOVAL' THEN
        SELECT e.principal_id,e.server_id,e.ended_at,e.state INTO principal,server,ended,source_state FROM laslog.whitelist_entitlements e WHERE e.entitlement_id=NEW.source_id;
    ELSE
        SELECT a.principal_id,a.server_id,a.ended_at,a.state INTO principal,server,ended,source_state FROM laslog.whitelist_applications a WHERE a.application_id=NEW.source_id;
    END IF;
    SELECT ended_at INTO event_time FROM laslog.whitelist_cooldown_overrides WHERE override_id=NEW.override_id;
    IF principal IS NULL OR (principal,server,ended) IS DISTINCT FROM (NEW.principal_id,NEW.server_id,NEW.source_ended_at)
        OR source_state<>(CASE NEW.kind WHEN 'WITHDRAWAL' THEN 'WITHDRAWN' WHEN 'REJECTION' THEN 'REJECTED' ELSE 'ADMINISTRATIVE_REMOVAL' END)
        OR NEW.cooldown_until<>ended+(CASE NEW.kind WHEN 'WITHDRAWAL' THEN interval '24 hours' ELSE interval '168 hours' END)
        OR event_time<ended OR event_time>=NEW.cooldown_until THEN RAISE EXCEPTION 'Invalid exact cooldown source'; END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER cooldown_override_source_integrity AFTER INSERT ON laslog.whitelist_cooldown_override_sources
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION laslog.verify_cooldown_override_source();
CREATE FUNCTION laslog.verify_cooldown_override_event() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE count_sources integer;
BEGIN
    SELECT count(*) INTO count_sources FROM laslog.whitelist_cooldown_override_sources WHERE override_id=NEW.override_id;
    IF count_sources NOT BETWEEN 1 AND 100 THEN RAISE EXCEPTION 'Cooldown override requires exact sources'; END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER cooldown_override_event_integrity AFTER INSERT ON laslog.whitelist_cooldown_overrides
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION laslog.verify_cooldown_override_event();
COMMENT ON TABLE laslog.whitelist_entitlement_extensions IS 'W07-F immutable direct extension facts; source/application remain unchanged. No renewal or game ACK.';
COMMENT ON TABLE laslog.whitelist_cooldown_override_sources IS 'Only exact inspected cooldown sources are waived; future/equal-time sources remain effective.';
