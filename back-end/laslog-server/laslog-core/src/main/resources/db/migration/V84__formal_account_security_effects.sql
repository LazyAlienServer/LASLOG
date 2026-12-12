-- Both a fresh terminal observation and an authenticated terminal stream fact use this owner.
-- Neither a logout token nor the absence of a participation can call it as proof of deletion.
CREATE FUNCTION laslog.apply_project_trusted_deletion(p_issuer text,p_subject uuid,p_deleted_at timestamptz)
RETURNS void LANGUAGE plpgsql AS $$
DECLARE occurred timestamptz := clock_timestamp(); event uuid := uuidv7(); principal uuid;
BEGIN
    PERFORM singleton FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'Missing platform authority gate'; END IF;
    INSERT INTO laslog.project_trusted_deleted_subjects(issuer,subject,deleted_at,first_eligible_at,audit_id)
        VALUES(p_issuer,p_subject,coalesce(p_deleted_at,occurred),occurred,event) ON CONFLICT DO NOTHING;
    IF FOUND THEN
        INSERT INTO laslog.platform_audit_events(event_id,actor_kind,actor_issuer,actor_subject,action,target_id,
            outcome,reason,request_id,occurred_at,retain_until)
            VALUES(event,'SYSTEM',p_issuer,NULL,'PROJECT_ACCOUNT_DELETED',p_subject,'SUCCEEDED','ACCOUNT_DELETED',
                   event::text,occurred,occurred+interval '2 years');
        IF NOT FOUND THEN RAISE EXCEPTION 'Missing trusted deletion audit'; END IF;
    END IF;
    IF NOT EXISTS(SELECT FROM laslog.project_trusted_deleted_subjects WHERE issuer=p_issuer AND subject=p_subject) THEN
        RAISE EXCEPTION 'Missing trusted deletion marker';
    END IF;
    SELECT principal_id INTO principal FROM laslog.platform_principals WHERE issuer=p_issuer AND subject=p_subject;
    IF FOUND THEN PERFORM recipient FROM laslog.end_project_account_relationships(principal,'ACCOUNT_DELETED'); END IF;
END;
$$;
CREATE OR REPLACE FUNCTION laslog.observe_project_trusted_deletion() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.security_effects_eligible AND NOT NEW.conflicted AND NEW.decision='DENIED' AND NEW.reason='ACCOUNT_DELETED' THEN
        PERFORM laslog.apply_project_trusted_deletion(NEW.issuer,NEW.subject,NEW.changed_at);
    END IF;
    RETURN NEW;
END;
$$;

-- The caller has already verified origin, recipient, epoch, stream version and event identity;
-- it serializes against observation writers via the issuer epoch row BEFORE taking the stream lock.
-- False means contradictory source evidence: roll back the page and persist the receiving fence, no ACK.
CREATE FUNCTION laslog.apply_formal_account_effect(p_issuer text,p_epoch text,p_subject uuid,p_kind text,p_version bigint)
RETURNS boolean LANGUAGE plpgsql AS $$
DECLARE observed laslog.observed_sso_access%ROWTYPE; observed_kind text; revision_after bigint;
        terminal boolean := p_kind='ACCOUNT_DELETED'; occurred timestamptz := clock_timestamp();
BEGIN
    IF p_issuer IS NULL OR p_epoch IS NULL OR p_subject IS NULL OR p_version IS NULL OR p_version<1 OR
       p_kind IS NULL OR p_kind NOT IN ('ACCOUNT_DENIED','ACCOUNT_DELETED','ACCOUNT_ALLOWED') THEN
        RAISE EXCEPTION 'Invalid formal account restriction';
    END IF;
    IF NOT terminal AND (EXISTS(SELECT FROM laslog.sso_deleted_principals WHERE issuer=p_issuer AND subject=p_subject)
        OR EXISTS(SELECT FROM laslog.project_trusted_deleted_subjects WHERE issuer=p_issuer AND subject=p_subject)) THEN
        RETURN false;
    END IF;
    SELECT * INTO observed FROM laslog.observed_sso_access WHERE issuer=p_issuer AND subject=p_subject AND state_epoch=p_epoch;
    IF FOUND THEN
        observed_kind := CASE WHEN observed.reason='ACCOUNT_DELETED' THEN 'ACCOUNT_DELETED'
            WHEN observed.decision='DENIED' THEN 'ACCOUNT_DENIED' ELSE 'ACCOUNT_ALLOWED' END;
        IF observed.state_version=p_version AND observed_kind<>p_kind THEN RETURN false; END IF;
        IF observed.state_version>p_version THEN
            IF terminal AND observed_kind<>p_kind THEN RETURN false; END IF;
            -- Only a newer proof eligible for effects can supersede a tightening. An expired watermark cannot.
            IF observed.security_effects_eligible AND NOT observed.conflicted THEN RETURN true; END IF;
            IF p_kind='ACCOUNT_ALLOWED' THEN RETURN true; END IF;
        END IF;
        IF observed.state_version<p_version AND observed_kind<>p_kind AND NOT observed.conflicted THEN
            UPDATE laslog.observed_sso_access SET conflicted=true WHERE issuer=p_issuer AND subject=p_subject;
        END IF;
    END IF;
    IF p_kind='ACCOUNT_ALLOWED' THEN
        -- A stream ALLOW is NOT fresh qualification for Minecraft, administrator usability or step-up.
        -- Only a new eligible service-access observation can clear its own independent login fence.
        RETURN true;
    END IF;
    INSERT INTO laslog.sso_login_security_revisions(issuer,revision) VALUES(p_issuer,1)
        ON CONFLICT(issuer) DO UPDATE SET revision=laslog.sso_login_security_revisions.revision+1
        RETURNING revision INTO STRICT revision_after;
    INSERT INTO laslog.sso_login_subject_fences(issuer,subject,invalidated_revision,blocked)
        VALUES(p_issuer,p_subject,revision_after,true) ON CONFLICT(issuer,subject) DO UPDATE
        SET invalidated_revision=excluded.invalidated_revision,blocked=true;
    PERFORM laslog.invalidate_local_sso_security(p_issuer::varchar,p_subject,p_kind::varchar);
    PERFORM laslog.invalidate_minecraft_principal(p_issuer,p_subject,occurred,terminal);
    IF terminal THEN
        INSERT INTO laslog.sso_deleted_principals(issuer,subject) VALUES(p_issuer,p_subject) ON CONFLICT DO NOTHING;
        -- The formal envelope has no OP deletion timestamp. Record the trusted receipt time, never invent an OP time.
        PERFORM laslog.apply_project_trusted_deletion(p_issuer,p_subject,occurred);
    END IF;
    RETURN true;
END;
$$;

-- A delayed query is not allowed to publish usable evidence behind a committed formal
-- account version. Observation writers already serialize on the issuer epoch barrier.
-- No stream row lock here: formal publication takes the issuer barrier before its own row.
CREATE FUNCTION laslog.check_observation_against_formal_fact() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE incoming_kind text;
BEGIN
    IF NEW.conflicted OR NOT NEW.security_effects_eligible THEN RETURN NEW; END IF;
    incoming_kind := CASE WHEN NEW.reason='ACCOUNT_DELETED' THEN 'ACCOUNT_DELETED'
        WHEN NEW.decision='DENIED' THEN 'ACCOUNT_DENIED' ELSE 'ACCOUNT_ALLOWED' END;
    IF EXISTS(SELECT FROM laslog.formal_streams s JOIN laslog.formal_stream_facts f USING(stream_id)
              WHERE s.issuer=NEW.issuer AND s.epoch=NEW.state_epoch AND f.family='ACCOUNT'
                AND f.scope_ref=NEW.subject AND (f.authoritative_version>NEW.state_version
                    OR (f.authoritative_version=NEW.state_version AND f.kind<>incoming_kind)
                    OR (f.kind='ACCOUNT_DELETED' AND incoming_kind<>'ACCOUNT_DELETED'))) THEN
        RAISE EXCEPTION 'Observation contradicts previously accepted account evidence' USING ERRCODE='23000';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER check_observation_formal_account BEFORE INSERT OR UPDATE ON laslog.observed_sso_access
    FOR EACH ROW EXECUTE FUNCTION laslog.check_observation_against_formal_fact();
