CREATE TABLE laslog.sso_login_security_revisions (
    issuer varchar(2048) PRIMARY KEY,
    revision bigint NOT NULL DEFAULT 0 CHECK (revision >= 0)
);
CREATE TABLE laslog.sso_login_subject_fences (
    issuer varchar(2048) NOT NULL,
    subject uuid NOT NULL,
    invalidated_revision bigint NOT NULL CHECK (invalidated_revision > 0),
    blocked boolean NOT NULL,
    PRIMARY KEY(issuer,subject)
);

CREATE FUNCTION laslog.invalidate_local_sso_security(p_issuer varchar,p_subject uuid,p_reason varchar) RETURNS void LANGUAGE plpgsql AS $$
DECLARE scope record; login_ids uuid[]; claim_ids uuid[]; event uuid; occurred timestamptz := clock_timestamp();
BEGIN
    PERFORM singleton FROM laslog.bff_process_generation WHERE singleton FOR SHARE;
    FOR scope IN SELECT DISTINCT issuer,sso_registration_id,sso_sid FROM laslog.local_login_sessions
        WHERE issuer=p_issuer AND (p_subject IS NULL OR subject=p_subject) AND state='ACTIVE'
          AND sso_registration_id IS NOT NULL AND sso_sid IS NOT NULL ORDER BY issuer,sso_registration_id,sso_sid
    LOOP
        INSERT INTO laslog.oidc_session_logout_guards(issuer,registration_id,sid)
            VALUES(scope.issuer,scope.sso_registration_id,scope.sso_sid) ON CONFLICT DO NOTHING;
        PERFORM sid FROM laslog.oidc_session_logout_guards WHERE issuer=scope.issuer
            AND registration_id=scope.sso_registration_id AND sid=scope.sso_sid FOR UPDATE;
    END LOOP;
    SELECT array_agg(login_id) INTO login_ids FROM
        (SELECT login_id FROM laslog.local_login_sessions WHERE issuer=p_issuer
            AND (p_subject IS NULL OR subject=p_subject) AND state='ACTIVE' ORDER BY login_id FOR UPDATE) locked;
    IF login_ids IS NOT NULL THEN
        UPDATE laslog.local_login_sessions SET state='ENDED',ended_at=occurred WHERE login_id=ANY(login_ids);
        UPDATE laslog.session_token_refresh_intents SET state='UNCERTAIN',resolved_at=occurred
            WHERE login_id=ANY(login_ids) AND state='PENDING';
        INSERT INTO laslog.token_revocation_jobs(login_id,registration_id,process_generation,key_id,nonce,ciphertext,accepted_at)
            SELECT login_id,registration_id,process_generation,key_id,nonce,ciphertext,occurred
                FROM laslog.session_authorized_clients WHERE login_id=ANY(login_ids)
            ON CONFLICT(login_id,registration_id,source_id) DO NOTHING;
        DELETE FROM laslog.session_authorized_clients WHERE login_id=ANY(login_ids);
        DELETE FROM laslog.local_password_reauthentication WHERE login_id=ANY(login_ids);
    END IF;
    PERFORM singleton FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
    SELECT array_agg(claim_id) INTO claim_ids FROM
        (SELECT claim_id FROM laslog.platform_host_claims WHERE issuer=p_issuer
            AND (p_subject IS NULL OR subject=p_subject) AND subject IS NOT NULL
            AND state IN ('BOUND','HOST_CONFIRMED','ACTIVATED') ORDER BY claim_id FOR UPDATE) locked;
    IF claim_ids IS NOT NULL THEN
        UPDATE laslog.platform_host_claims SET state='CLOSED' WHERE claim_id=ANY(claim_ids);
        UPDATE laslog.platform_recovery_operations SET state='CANCELLED'
            WHERE claim_id=ANY(claim_ids) AND state IN ('PREPARED','HOST_CONFIRMED');
    END IF;
    IF login_ids IS NOT NULL OR claim_ids IS NOT NULL THEN
        event := uuidv7();
        INSERT INTO laslog.platform_audit_events(event_id,actor_kind,actor_issuer,actor_subject,action,target_id,
            outcome,reason,request_id,occurred_at,retain_until)
            VALUES(event,'SYSTEM',p_issuer,NULL,'SSO_SECURITY_INVALIDATED',p_subject,'SUCCEEDED',p_reason,
                event::text,occurred,occurred+interval '2 years');
    END IF;
END;
$$;

CREATE FUNCTION laslog.apply_subject_sso_security_fence() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE next_revision bigint;
BEGIN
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
CREATE TRIGGER observed_sso_login_security_fence AFTER INSERT OR UPDATE ON laslog.observed_sso_access
    FOR EACH ROW EXECUTE FUNCTION laslog.apply_subject_sso_security_fence();

CREATE FUNCTION laslog.apply_issuer_sso_security_fence() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.current_epoch IS NOT NULL AND (NEW.generation IS DISTINCT FROM OLD.generation
        OR NEW.current_epoch IS DISTINCT FROM OLD.current_epoch OR (NEW.blocked AND NOT OLD.blocked)) THEN
        INSERT INTO laslog.sso_login_security_revisions(issuer,revision) VALUES(NEW.issuer,1)
            ON CONFLICT(issuer) DO UPDATE SET revision=laslog.sso_login_security_revisions.revision+1;
        PERFORM laslog.invalidate_local_sso_security(NEW.issuer,NULL,'SSO_EPOCH_CHANGED');
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER issuer_sso_login_security_fence AFTER UPDATE ON laslog.sso_access_epoch_barrier
    FOR EACH ROW EXECUTE FUNCTION laslog.apply_issuer_sso_security_fence();

-- Carry forward existing trusted restrictions without creating identity/business authority.
INSERT INTO laslog.sso_login_security_revisions(issuer) SELECT issuer FROM laslog.sso_access_epoch_barrier ON CONFLICT DO NOTHING;
DO $$ DECLARE barrier record; observation record; BEGIN
    FOR barrier IN SELECT issuer FROM laslog.sso_access_epoch_barrier WHERE blocked AND current_epoch IS NOT NULL LOOP
        UPDATE laslog.sso_login_security_revisions SET revision=revision+1 WHERE issuer=barrier.issuer;
        PERFORM laslog.invalidate_local_sso_security(barrier.issuer,NULL,'SSO_EPOCH_CHANGED');
    END LOOP;
    FOR observation IN SELECT issuer,subject FROM laslog.observed_sso_access WHERE NOT conflicted LOOP
        UPDATE laslog.observed_sso_access SET query_id=query_id WHERE issuer=observation.issuer AND subject=observation.subject;
    END LOOP;
END; $$;
COMMENT ON TABLE laslog.sso_login_subject_fences IS 'Trusted SSO refusal and initial-callback nonrevival only; no profile, business permission or deletion root.';
