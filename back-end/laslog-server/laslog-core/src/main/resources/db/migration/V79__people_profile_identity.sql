-- Additive upgrade: existing memberships, assignments and contact values are not rewritten.
ALTER TABLE laslog.platform_principals ADD CONSTRAINT platform_principal_issuer_id UNIQUE (issuer, principal_id);
-- The new unique btree covers the same leading columns as the V48 picker index.
DROP INDEX laslog.platform_principal_picker_issuer;
ALTER TABLE laslog.platform_profiles ADD COLUMN handle_changed_at timestamptz;
CREATE TABLE laslog.profile_handle_claims (
    issuer varchar(2048) NOT NULL,
    canonical_handle varchar(32) COLLATE "C" NOT NULL,
    principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    is_current boolean NOT NULL,
    PRIMARY KEY (issuer, canonical_handle),
    FOREIGN KEY (issuer, principal_id) REFERENCES laslog.platform_principals(issuer, principal_id),
    CHECK (length(canonical_handle) BETWEEN 3 AND 32 AND canonical_handle ~ '^[a-z0-9]+([-_][a-z0-9]+)*$'
        AND canonical_handle NOT IN ('me','admin','system','deleted','unknown','api','las','sso'))
);
CREATE UNIQUE INDEX profile_current_handle ON laslog.profile_handle_claims(principal_id) WHERE is_current;
CREATE INDEX profile_handle_owner ON laslog.profile_handle_claims(principal_id);
ALTER TABLE laslog.profile_avatars ADD COLUMN thumb_png bytea CHECK (octet_length(thumb_png) BETWEEN 1 AND 24576);
CREATE INDEX profile_avatar_missing_thumbnail ON laslog.profile_avatars(principal_id) WHERE thumb_png IS NULL;

-- Readiness is not an authorization, disclosure or account-status decision.
CREATE FUNCTION laslog.people_ready(id uuid) RETURNS boolean LANGUAGE sql STABLE STRICT AS $$
    SELECT EXISTS (SELECT 1 FROM laslog.platform_profiles p WHERE p.principal_id = id
        AND EXISTS (SELECT FROM laslog.profile_handle_claims h WHERE h.principal_id = id AND h.is_current)
        AND (NOT p.member OR EXISTS (SELECT FROM laslog.profile_contacts q WHERE q.principal_id = id)))
$$;

CREATE TRIGGER handle_claim_private_data BEFORE INSERT OR UPDATE ON laslog.profile_handle_claims
    FOR EACH ROW EXECUTE FUNCTION laslog.guard_profile_private_data();
CREATE FUNCTION laslog.protect_handle_ownership() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF NOT laslog.profile_is_suppressed(OLD.principal_id) THEN RAISE EXCEPTION 'A live name claim cannot be released'; END IF;
        RETURN OLD;
    END IF;
    IF (NEW.issuer, NEW.canonical_handle, NEW.principal_id) IS DISTINCT FROM (OLD.issuer, OLD.canonical_handle, OLD.principal_id) THEN
        RAISE EXCEPTION 'A name claim cannot be transferred';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER handle_claim_ownership BEFORE UPDATE OR DELETE ON laslog.profile_handle_claims
    FOR EACH ROW EXECUTE FUNCTION laslog.protect_handle_ownership();
CREATE TRIGGER profile_handle_time_private_data BEFORE INSERT OR UPDATE OF handle_changed_at ON laslog.platform_profiles
    FOR EACH ROW WHEN (NEW.handle_changed_at IS NOT NULL) EXECUTE FUNCTION laslog.guard_profile_private_data();

-- The current claim and its cooldown timestamp move together. Check the final transaction
-- state so renaming can retire the old current before creating/reactivating the new one.
CREATE FUNCTION laslog.check_current_profile_handle() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE id uuid;
BEGIN
    id := CASE WHEN TG_OP = 'DELETE' THEN OLD.principal_id ELSE NEW.principal_id END;
    IF EXISTS (SELECT FROM laslog.platform_profiles p WHERE p.principal_id = id AND
        (p.handle_changed_at IS NOT NULL) <> EXISTS (SELECT FROM laslog.profile_handle_claims h WHERE h.principal_id = id AND h.is_current)) THEN
        RAISE EXCEPTION 'Inconsistent current profile handle';
    END IF;
    RETURN NULL;
END;
$$;
CREATE CONSTRAINT TRIGGER current_handle_timestamp AFTER INSERT OR UPDATE OR DELETE ON laslog.profile_handle_claims
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION laslog.check_current_profile_handle();
CREATE CONSTRAINT TRIGGER profile_timestamp_current_handle AFTER INSERT OR UPDATE OF handle_changed_at ON laslog.platform_profiles
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION laslog.check_current_profile_handle();

CREATE OR REPLACE FUNCTION laslog.erase_suppressed_profile(id uuid) RETURNS void LANGUAGE plpgsql AS $$
BEGIN
    PERFORM singleton FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
    IF NOT FOUND OR NOT laslog.profile_is_suppressed(id) THEN RAISE EXCEPTION 'Trusted profile suppression required'; END IF;
    PERFORM principal_id FROM laslog.platform_profiles WHERE principal_id = id FOR UPDATE;
    DELETE FROM laslog.profile_handle_claims WHERE principal_id = id;
    DELETE FROM laslog.profile_avatars WHERE principal_id = id;
    DELETE FROM laslog.profile_contacts WHERE principal_id = id;
    UPDATE laslog.platform_profiles SET handle_changed_at = NULL, display_name = NULL, bio = NULL, profile_updated_at = NULL
        WHERE principal_id = id AND (handle_changed_at IS NOT NULL OR display_name IS NOT NULL OR bio IS NOT NULL OR profile_updated_at IS NOT NULL);
    IF EXISTS (SELECT FROM laslog.profile_handle_claims WHERE principal_id = id)
       OR EXISTS (SELECT FROM laslog.profile_avatars WHERE principal_id = id)
       OR EXISTS (SELECT FROM laslog.profile_contacts WHERE principal_id = id)
       OR EXISTS (SELECT FROM laslog.platform_profiles WHERE principal_id = id AND
           (handle_changed_at IS NOT NULL OR display_name IS NOT NULL OR bio IS NOT NULL OR profile_updated_at IS NOT NULL)) THEN
        RAISE EXCEPTION 'Incomplete profile suppression';
    END IF;
END;
$$;
