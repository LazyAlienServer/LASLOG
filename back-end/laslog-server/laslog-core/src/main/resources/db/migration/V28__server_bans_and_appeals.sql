CREATE TABLE laslog.server_bans (
    ban_id uuid PRIMARY KEY,
    principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    server_id uuid NOT NULL REFERENCES laslog.managed_servers(server_id),
    creator_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    reason varchar(512) NOT NULL CHECK(length(btrim(reason))>0),
    created_at timestamptz NOT NULL,
    expires_at timestamptz CHECK(expires_at IS NULL OR expires_at>created_at),
    state varchar(16) NOT NULL CHECK(state IN ('ACTIVE','LIFTED','EXPIRED','APPEAL_ACCEPTED')),
    revision bigint NOT NULL DEFAULT 0 CHECK(revision>=0),
    ended_at timestamptz,
    ending_actor_id uuid REFERENCES laslog.platform_profiles(principal_id),
    ending_reason varchar(512),
    email_status varchar(24) NOT NULL CHECK(email_status='CHANNEL_UNAVAILABLE'),
    CHECK(creator_id<>principal_id),
    CHECK((state='ACTIVE')=(ended_at IS NULL)),
    CHECK((state='ACTIVE' AND ended_at IS NULL AND ending_actor_id IS NULL AND ending_reason IS NULL)
        OR (state='EXPIRED' AND expires_at IS NOT NULL AND ended_at>=expires_at AND ending_actor_id IS NULL AND ending_reason IS NULL)
        OR (state IN ('LIFTED','APPEAL_ACCEPTED') AND ended_at>=created_at AND ending_actor_id IS NOT NULL AND ending_actor_id<>principal_id AND ending_reason IS NOT NULL AND length(btrim(ending_reason))>0)),
    UNIQUE(ban_id,principal_id,server_id),
    UNIQUE(ban_id,server_id,creator_id)
);
CREATE UNIQUE INDEX server_one_active_ban ON laslog.server_bans(principal_id,server_id) WHERE state='ACTIVE';
CREATE INDEX server_ban_expiry ON laslog.server_bans(expires_at,server_id) WHERE state='ACTIVE' AND expires_at IS NOT NULL;
CREATE TABLE laslog.server_ban_appeals (
    appeal_id uuid PRIMARY KEY,
    ban_id uuid NOT NULL,
    principal_id uuid NOT NULL,
    server_id uuid NOT NULL,
    statement text NOT NULL CHECK(length(btrim(statement)) BETWEEN 1 AND 2000),
    submitted_at timestamptz NOT NULL,
    state varchar(16) NOT NULL CHECK(state IN ('SUBMITTED','ACCEPTED','REJECTED','WITHDRAWN','MOOT')),
    revision bigint NOT NULL DEFAULT 0 CHECK(revision>=0),
    ended_at timestamptz,
    reviewer_id uuid REFERENCES laslog.platform_profiles(principal_id),
    note varchar(512),
    CHECK((state='SUBMITTED')=(ended_at IS NULL)),
    CHECK((state='SUBMITTED' AND ended_at IS NULL AND reviewer_id IS NULL AND note IS NULL)
        OR (state IN ('WITHDRAWN','MOOT') AND ended_at>=submitted_at AND reviewer_id IS NULL AND note IS NULL)
        OR (state='ACCEPTED' AND ended_at>=submitted_at AND reviewer_id IS NOT NULL AND reviewer_id<>principal_id)
        OR (state='REJECTED' AND ended_at>=submitted_at AND reviewer_id IS NOT NULL AND reviewer_id<>principal_id AND note IS NOT NULL AND length(btrim(note))>0)),
    FOREIGN KEY(ban_id,principal_id,server_id) REFERENCES laslog.server_bans(ban_id,principal_id,server_id),
    UNIQUE(appeal_id,ban_id,principal_id,server_id)
);
CREATE UNIQUE INDEX server_one_pending_appeal ON laslog.server_ban_appeals(ban_id) WHERE state='SUBMITTED';
CREATE TABLE laslog.server_ban_receipts (
    actor_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),server_id uuid NOT NULL,
    idempotency_key varchar(128) NOT NULL,fingerprint varchar(64) NOT NULL CHECK(fingerprint ~ '^[0-9a-f]{64}$'),
    ban_id uuid NOT NULL,created_at timestamptz NOT NULL,expires_at timestamptz NOT NULL CHECK(expires_at=created_at+interval '24 hours'),
    FOREIGN KEY(ban_id,server_id,actor_id) REFERENCES laslog.server_bans(ban_id,server_id,creator_id),
    PRIMARY KEY(actor_id,server_id,idempotency_key)
);
CREATE TABLE laslog.server_appeal_receipts (
    principal_id uuid NOT NULL,ban_id uuid NOT NULL,idempotency_key varchar(128) NOT NULL,fingerprint varchar(64) NOT NULL CHECK(fingerprint ~ '^[0-9a-f]{64}$'),
    appeal_id uuid NOT NULL,server_id uuid NOT NULL,created_at timestamptz NOT NULL,expires_at timestamptz NOT NULL CHECK(expires_at=created_at+interval '24 hours'),
    PRIMARY KEY(principal_id,ban_id,idempotency_key),
    FOREIGN KEY(appeal_id,ban_id,principal_id,server_id) REFERENCES laslog.server_ban_appeals(appeal_id,ban_id,principal_id,server_id)
);
CREATE FUNCTION laslog.protect_server_ban() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Ban history is immutable'; END IF;
    IF OLD.state<>'ACTIVE' OR NEW.state='ACTIVE' OR NEW.revision<>OLD.revision+1
        OR (NEW.ban_id,NEW.principal_id,NEW.server_id,NEW.creator_id,NEW.reason,NEW.created_at,NEW.expires_at,NEW.email_status)
            IS DISTINCT FROM (OLD.ban_id,OLD.principal_id,OLD.server_id,OLD.creator_id,OLD.reason,OLD.created_at,OLD.expires_at,OLD.email_status)
        THEN RAISE EXCEPTION 'Invalid ban transition'; END IF; RETURN NEW;
END $$;
CREATE TRIGGER server_ban_history BEFORE UPDATE OR DELETE ON laslog.server_bans FOR EACH ROW EXECUTE FUNCTION laslog.protect_server_ban();
CREATE FUNCTION laslog.protect_server_appeal() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Appeal history is immutable'; END IF;
    IF OLD.state<>'SUBMITTED' OR NEW.state='SUBMITTED' OR NEW.revision<>OLD.revision+1
        OR (NEW.appeal_id,NEW.ban_id,NEW.principal_id,NEW.server_id,NEW.statement,NEW.submitted_at)
            IS DISTINCT FROM (OLD.appeal_id,OLD.ban_id,OLD.principal_id,OLD.server_id,OLD.statement,OLD.submitted_at)
        THEN RAISE EXCEPTION 'Invalid appeal transition'; END IF; RETURN NEW;
END $$;
CREATE TRIGGER server_appeal_history BEFORE UPDATE OR DELETE ON laslog.server_ban_appeals FOR EACH ROW EXECUTE FUNCTION laslog.protect_server_appeal();
CREATE FUNCTION laslog.verify_server_ban_appeal() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE ban laslog.server_bans%ROWTYPE; accepted_count integer;
BEGIN
    SELECT * INTO ban FROM laslog.server_bans WHERE ban_id=NEW.ban_id;
    SELECT count(*) INTO accepted_count FROM laslog.server_ban_appeals WHERE ban_id=NEW.ban_id AND state='ACCEPTED';
    IF (ban.state='APPEAL_ACCEPTED')<>(accepted_count=1) OR accepted_count>1 THEN RAISE EXCEPTION 'Incomplete accepted appeal'; END IF;
    IF ban.state<>'ACTIVE' AND EXISTS(SELECT 1 FROM laslog.server_ban_appeals WHERE ban_id=NEW.ban_id AND state='SUBMITTED') THEN RAISE EXCEPTION 'Pending appeal on ended ban'; END IF;
    IF TG_TABLE_NAME='server_ban_appeals' THEN
        IF NEW.state='ACCEPTED' AND (NEW.reviewer_id IS DISTINCT FROM ban.ending_actor_id OR NEW.ended_at IS DISTINCT FROM ban.ended_at) THEN RAISE EXCEPTION 'Accepted appeal mismatch'; END IF;
    END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER server_ban_appeal_integrity AFTER INSERT OR UPDATE ON laslog.server_bans DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION laslog.verify_server_ban_appeal();
CREATE CONSTRAINT TRIGGER server_appeal_integrity AFTER INSERT OR UPDATE ON laslog.server_ban_appeals DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION laslog.verify_server_ban_appeal();
ALTER TABLE laslog.whitelist_application_reviews ALTER COLUMN reviewer_principal_id DROP NOT NULL;
ALTER TABLE laslog.whitelist_application_reviews ADD COLUMN actor_kind varchar(8) NOT NULL DEFAULT 'HUMAN';
ALTER TABLE laslog.whitelist_application_reviews ADD COLUMN ban_id uuid;
ALTER TABLE laslog.whitelist_application_reviews ADD CONSTRAINT application_ban_rejection_owner FOREIGN KEY(ban_id,principal_id,server_id) REFERENCES laslog.server_bans(ban_id,principal_id,server_id);
ALTER TABLE laslog.whitelist_application_reviews ADD CONSTRAINT application_review_actor CHECK(
    (actor_kind='HUMAN' AND reviewer_principal_id IS NOT NULL AND ban_id IS NULL)
    OR (actor_kind='SYSTEM' AND reviewer_principal_id IS NULL AND ban_id IS NOT NULL AND decision='REJECT' AND NOT self_review AND note='SERVER_BANNED'));
CREATE FUNCTION laslog.verify_ban_application_rejection() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE causing_ban laslog.server_bans%ROWTYPE;
BEGIN
    IF NEW.actor_kind<>'SYSTEM' THEN RETURN NULL; END IF;
    SELECT * INTO causing_ban FROM laslog.server_bans WHERE ban_id=NEW.ban_id;
    IF causing_ban.ban_id IS NULL OR causing_ban.created_at<>NEW.reviewed_at THEN RAISE EXCEPTION 'System rejection must reference exact ban creation'; END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER application_ban_rejection_integrity AFTER INSERT ON laslog.whitelist_application_reviews
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION laslog.verify_ban_application_rejection();
CREATE TRIGGER server_ban_receipt_append_only BEFORE UPDATE OR DELETE ON laslog.server_ban_receipts FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TRIGGER server_appeal_receipt_append_only BEFORE UPDATE OR DELETE ON laslog.server_appeal_receipts FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
COMMENT ON TABLE laslog.server_bans IS 'W07-H independent account/server restrictions; no membership cleanup, game execution ACK or email delivery.';
