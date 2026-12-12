CREATE TABLE laslog.profile_avatars (
    principal_id uuid PRIMARY KEY REFERENCES laslog.platform_profiles(principal_id) ON DELETE CASCADE,
    png bytea NOT NULL CHECK (octet_length(png) BETWEEN 1 AND 327680)
);
CREATE TABLE laslog.profile_contacts (
    principal_id uuid PRIMARY KEY REFERENCES laslog.platform_profiles(principal_id) ON DELETE CASCADE,
    qq varchar(12) NOT NULL CHECK (qq COLLATE "C" ~ '^[1-9][0-9]{4,11}$')
);

-- PRINCIPAL_WORKS is emitted only for trusted permanent account deletion. Recognize both the
-- live trusted account marker and the independently verified root installed during restore.
CREATE FUNCTION laslog.profile_is_suppressed(id uuid) RETURNS boolean LANGUAGE sql STABLE AS $$
    SELECT EXISTS (SELECT 1 FROM laslog.platform_principals p WHERE p.principal_id = id AND (
        p.terminal OR EXISTS (SELECT 1 FROM laslog.project_trusted_deleted_subjects d
            WHERE d.issuer = p.issuer AND d.subject = p.subject)))
        OR EXISTS (SELECT 1 FROM laslog.personal_work_suppression_roots r WHERE r.principal_id = id)
$$;

CREATE FUNCTION laslog.erase_suppressed_profile(id uuid) RETURNS void LANGUAGE plpgsql AS $$
BEGIN
    PERFORM singleton FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
    IF NOT FOUND OR NOT laslog.profile_is_suppressed(id) THEN RAISE EXCEPTION 'Trusted profile suppression required'; END IF;
    -- Consistent lock order with self mutations, also when recovering from an older backup.
    PERFORM principal_id FROM laslog.platform_profiles WHERE principal_id = id FOR UPDATE;
    DELETE FROM laslog.profile_avatars WHERE principal_id = id;
    DELETE FROM laslog.profile_contacts WHERE principal_id = id;
    UPDATE laslog.platform_profiles SET display_name = NULL, bio = NULL, profile_updated_at = NULL
        WHERE principal_id = id AND (display_name IS NOT NULL OR bio IS NOT NULL OR profile_updated_at IS NOT NULL);
    IF EXISTS (SELECT 1 FROM laslog.profile_avatars WHERE principal_id = id)
       OR EXISTS (SELECT 1 FROM laslog.profile_contacts WHERE principal_id = id)
       OR EXISTS (SELECT 1 FROM laslog.platform_profiles WHERE principal_id = id
           AND (display_name IS NOT NULL OR bio IS NOT NULL OR profile_updated_at IS NOT NULL)) THEN
        RAISE EXCEPTION 'Incomplete profile suppression';
    END IF;
END;
$$;

CREATE FUNCTION laslog.erase_profile_on_terminal_fact() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE id uuid;
BEGIN
    IF TG_TABLE_NAME = 'project_trusted_deleted_subjects' THEN
        SELECT principal_id INTO id FROM laslog.platform_principals WHERE issuer = NEW.issuer AND subject = NEW.subject;
    ELSE
        id := NEW.principal_id;
    END IF;
    IF id IS NOT NULL THEN PERFORM laslog.erase_suppressed_profile(id); END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER profile_erase_on_trusted_deletion AFTER INSERT ON laslog.project_trusted_deleted_subjects
    FOR EACH ROW EXECUTE FUNCTION laslog.erase_profile_on_terminal_fact();
-- The root owner verifies the ledger tuple before invoking this exact replay function. Run the
-- profile step every time, including replay where the local root row is an idempotent conflict.
CREATE OR REPLACE FUNCTION laslog.purge_personal_works(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE work uuid;total integer:=0;
BEGIN
    PERFORM singleton FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
    IF NOT FOUND OR NOT EXISTS(SELECT 1 FROM laslog.personal_work_suppression_roots WHERE principal_id=root AND scope_version=1) THEN RAISE EXCEPTION 'Verified PRINCIPAL_WORKS root required';END IF;
    PERFORM laslog.erase_suppressed_profile(root);
    FOR work IN SELECT work_id FROM laslog.works WHERE owner_type='PERSONAL' AND owner_principal_id=root ORDER BY work_id FOR UPDATE LOOP
        INSERT INTO laslog.work_purge_context VALUES(txid_current(),work);total:=total+laslog.purge_work_contents(work);DELETE FROM laslog.work_purge_context WHERE transaction_id=txid_current() AND work_id=work;
    END LOOP;RETURN total;
END;
$$;
CREATE TRIGGER profile_erase_on_terminal_principal AFTER INSERT OR UPDATE OF terminal ON laslog.platform_principals
    FOR EACH ROW WHEN (NEW.terminal) EXECUTE FUNCTION laslog.erase_profile_on_terminal_fact();

CREATE FUNCTION laslog.guard_profile_private_data() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    PERFORM singleton FROM laslog.platform_authority_gate WHERE singleton FOR SHARE;
    IF NOT FOUND OR laslog.profile_is_suppressed(NEW.principal_id) THEN RAISE EXCEPTION 'Profile is unavailable'; END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER profile_avatar_private_data BEFORE INSERT OR UPDATE ON laslog.profile_avatars
    FOR EACH ROW EXECUTE FUNCTION laslog.guard_profile_private_data();
CREATE TRIGGER profile_contact_private_data BEFORE INSERT OR UPDATE ON laslog.profile_contacts
    FOR EACH ROW EXECUTE FUNCTION laslog.guard_profile_private_data();
CREATE TRIGGER profile_text_private_data BEFORE INSERT OR UPDATE OF display_name,bio,profile_updated_at ON laslog.platform_profiles
    FOR EACH ROW WHEN (NEW.display_name IS NOT NULL OR NEW.bio IS NOT NULL OR NEW.profile_updated_at IS NOT NULL)
    EXECUTE FUNCTION laslog.guard_profile_private_data();

SELECT laslog.erase_suppressed_profile(p.principal_id)
    FROM laslog.platform_profiles p WHERE laslog.profile_is_suppressed(p.principal_id);
