-- Preserve UTC observations; order outstanding attempts against owner transitions independently.
CREATE SEQUENCE laslog.gateway_attempt_evidence_order AS bigint;
ALTER TABLE laslog.gateway_login_attempts ADD COLUMN evidence_order bigint;
CREATE FUNCTION laslog.stamp_gateway_attempt_evidence_order() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    NEW.evidence_order=nextval('laslog.gateway_attempt_evidence_order');RETURN NEW;
END $$;
CREATE TRIGGER stamp_gateway_attempt_evidence_order BEFORE INSERT ON laslog.gateway_login_attempts FOR EACH ROW EXECUTE FUNCTION laslog.stamp_gateway_attempt_evidence_order();

ALTER TABLE laslog.minecraft_identity_links ADD COLUMN release_order bigint;
CREATE OR REPLACE FUNCTION laslog.protect_minecraft_link() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF TG_OP='DELETE' OR OLD.state<>'ACTIVE' OR NEW.state<>'RELEASED' OR NEW.ended_at IS NULL OR OLD.management_revision=9223372036854775807
        OR (to_jsonb(OLD)-ARRAY['state','ended_at','management_revision']) IS DISTINCT FROM (to_jsonb(NEW)-ARRAY['state','ended_at','management_revision'])
        THEN RAISE EXCEPTION 'Minecraft link identity/owner cannot transfer';END IF;
    NEW.management_revision=OLD.management_revision+1;
    IF NEW.mode='PREMIUM' THEN NEW.release_order=nextval('laslog.gateway_attempt_evidence_order');END IF;
    RETURN NEW;
END $$;
DROP INDEX laslog.minecraft_premium_release_cutoff;
CREATE INDEX minecraft_premium_release_order ON laslog.minecraft_identity_links(identity_uuid,release_order) WHERE mode='PREMIUM' AND state='RELEASED';

-- The expiry floor remains a real deadline; a pre-window attempt is never fresh again.
ALTER TABLE laslog.minecraft_retry_history ADD COLUMN evidence_order bigint NOT NULL DEFAULT 0;
CREATE OR REPLACE FUNCTION laslog.protect_retry_history() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF TG_OP='DELETE' OR (TG_OP='UPDATE' AND (NEW.name_key<>OLD.name_key OR NEW.expires_at<=OLD.expires_at)) THEN
        RAISE EXCEPTION 'Retry expiry floor cannot rewind or disappear';
    END IF;
    NEW.evidence_order=nextval('laslog.gateway_attempt_evidence_order');RETURN NEW;
END $$;
DROP TRIGGER minecraft_retry_history_guard ON laslog.minecraft_retry_history;
CREATE TRIGGER minecraft_retry_history_guard BEFORE INSERT OR UPDATE OR DELETE ON laslog.minecraft_retry_history FOR EACH ROW EXECUTE FUNCTION laslog.protect_retry_history();
