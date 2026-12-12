ALTER TABLE laslog.observed_sso_access ADD COLUMN security_effects_eligible boolean NOT NULL DEFAULT true;

CREATE OR REPLACE FUNCTION laslog.apply_subject_sso_security_fence() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE next_revision bigint;
BEGIN
    -- An expired authenticated response may retain ordering evidence, but cannot
    -- apply a new refusal or clear an existing security fence.
    IF NOT NEW.security_effects_eligible THEN RETURN NEW; END IF;
    INSERT INTO laslog.sso_login_security_revisions(issuer) VALUES(NEW.issuer) ON CONFLICT DO NOTHING;
    IF NOT NEW.conflicted AND NEW.decision='DENIED' THEN
        UPDATE laslog.sso_login_security_revisions SET revision=revision+1 WHERE issuer=NEW.issuer RETURNING revision INTO next_revision;
        INSERT INTO laslog.sso_login_subject_fences(issuer,subject,invalidated_revision,blocked)
            VALUES(NEW.issuer,NEW.subject,next_revision,true)
            ON CONFLICT(issuer,subject) DO UPDATE SET invalidated_revision=EXCLUDED.invalidated_revision,blocked=true;
        PERFORM laslog.invalidate_local_sso_security(NEW.issuer,NEW.subject,NEW.reason);
    ELSIF NOT NEW.conflicted AND NEW.decision='ALLOWED' THEN
        UPDATE laslog.sso_login_subject_fences SET blocked=false WHERE issuer=NEW.issuer AND subject=NEW.subject;
    END IF;
    RETURN NEW;
END;
$$;
COMMENT ON COLUMN laslog.observed_sso_access.security_effects_eligible IS
    'False for expired query watermarks: ordering/deletion evidence only, never new security invalidation or restoration.';
