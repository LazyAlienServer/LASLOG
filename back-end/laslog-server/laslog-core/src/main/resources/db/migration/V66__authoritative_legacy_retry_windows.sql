-- Existing immutable RESULT ownership supplies the one-shot post-commit ticket.
-- Only the casefold expiry floor survives window deletion; no durable native/attempt correlation.
CREATE TABLE laslog.minecraft_retry_history(
 name_key varchar(16) PRIMARY KEY CHECK(name_key~'^[a-z0-9_]{1,16}$'),expires_at timestamptz NOT NULL
);
CREATE FUNCTION laslog.protect_retry_history() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='DELETE' OR NEW.name_key<>OLD.name_key OR NEW.expires_at<=OLD.expires_at THEN RAISE EXCEPTION 'Retry expiry floor cannot rewind or disappear';END IF;RETURN NEW;
END $$;
CREATE TRIGGER minecraft_retry_history_guard BEFORE UPDATE OR DELETE ON laslog.minecraft_retry_history FOR EACH ROW EXECUTE FUNCTION laslog.protect_retry_history();
-- Existing unsupported/fixture windows retain their own original floor; they are not new eligible failures.
INSERT INTO laslog.minecraft_retry_history SELECT name_key,expires_at FROM laslog.minecraft_retry_windows;
