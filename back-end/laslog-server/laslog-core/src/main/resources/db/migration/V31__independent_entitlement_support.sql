DROP INDEX laslog.whitelist_one_active_entitlement;
CREATE INDEX whitelist_active_entitlement_sources ON laslog.whitelist_entitlements(principal_id,server_id,entitlement_id) WHERE state='ACTIVE';
CREATE TABLE laslog.whitelist_support_heads (
    principal_id uuid NOT NULL, server_id uuid NOT NULL,
    revision bigint NOT NULL CHECK(revision>0), PRIMARY KEY(principal_id,server_id)
);
CREATE TABLE laslog.whitelist_support_sources (
    entitlement_id uuid PRIMARY KEY, principal_id uuid NOT NULL, server_id uuid NOT NULL,
    entitlement_revision bigint NOT NULL CHECK(entitlement_revision>=0),
    supported_from timestamptz NOT NULL, supported_until timestamptz
);
CREATE INDEX whitelist_support_scope ON laslog.whitelist_support_sources(principal_id,server_id,entitlement_id);
CREATE FUNCTION laslog.rebuild_whitelist_support(principal uuid, server uuid) RETURNS void LANGUAGE plpgsql AS $$
DECLARE expected integer; affected integer;
BEGIN
    IF (SELECT count(*) FROM laslog.whitelist_entitlements WHERE principal_id=principal AND server_id=server AND state='ACTIVE')>100 THEN
        RAISE EXCEPTION 'Entitlement source capacity exceeded';
    END IF;
    INSERT INTO laslog.whitelist_support_heads VALUES(principal,server,1)
        ON CONFLICT(principal_id,server_id) DO UPDATE SET revision=laslog.whitelist_support_heads.revision+1;
    GET DIAGNOSTICS affected=ROW_COUNT;
    IF affected<>1 THEN RAISE EXCEPTION 'Support head write missing'; END IF;
    SELECT count(*) INTO expected FROM laslog.whitelist_entitlements e JOIN laslog.platform_profiles p USING(principal_id)
        WHERE e.principal_id=principal AND e.server_id=server AND e.state='ACTIVE' AND ((e.eligibility='MEMBER' AND p.member)
            OR (e.eligibility='VISITOR' AND EXISTS(SELECT 1 FROM laslog.visitor_access_assignments a WHERE a.principal_id=principal AND a.scope_id=server AND a.capability='server.access.qualify' AND a.state='ACTIVE')));
    DELETE FROM laslog.whitelist_support_sources WHERE principal_id=principal AND server_id=server;
    INSERT INTO laslog.whitelist_support_sources
    SELECT e.entitlement_id,e.principal_id,e.server_id,e.revision,
        CASE WHEN e.eligibility='MEMBER' THEN e.created_at ELSE greatest(e.created_at,q.starts_at) END,
        CASE WHEN e.eligibility='MEMBER' THEN e.expires_at ELSE least(e.expires_at,q.ends_at) END
    FROM laslog.whitelist_entitlements e JOIN laslog.platform_profiles p USING(principal_id)
    CROSS JOIN LATERAL (SELECT count(*) AS supports,min(created_at) AS starts_at,
        CASE WHEN bool_or(expires_at IS NULL) THEN NULL ELSE max(expires_at) END AS ends_at
        FROM laslog.visitor_access_assignments WHERE principal_id=principal AND scope_id=server AND capability='server.access.qualify' AND state='ACTIVE') q
    WHERE e.principal_id=principal AND e.server_id=server AND e.state='ACTIVE'
        AND ((e.eligibility='MEMBER' AND p.member) OR (e.eligibility='VISITOR' AND q.supports>0));
    GET DIAGNOSTICS affected=ROW_COUNT;
    IF affected<>expected THEN RAISE EXCEPTION 'Support source writes incomplete'; END IF;
END $$;
CREATE FUNCTION laslog.refresh_whitelist_support() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE resource uuid;
BEGIN
    IF TG_TABLE_NAME='whitelist_entitlements' THEN
        PERFORM laslog.rebuild_whitelist_support(NEW.principal_id,NEW.server_id);
    ELSIF TG_TABLE_NAME='visitor_access_assignments' THEN
        IF NEW.capability='server.access.qualify' THEN PERFORM laslog.rebuild_whitelist_support(NEW.principal_id,NEW.scope_id); END IF;
    ELSE
        FOR resource IN SELECT server_id FROM laslog.whitelist_support_heads WHERE principal_id=NEW.principal_id
            UNION SELECT server_id FROM laslog.whitelist_entitlements WHERE principal_id=NEW.principal_id AND state='ACTIVE' ORDER BY server_id LOOP
            PERFORM laslog.rebuild_whitelist_support(NEW.principal_id,resource);
        END LOOP;
    END IF;
    RETURN NULL;
END $$;
CREATE TRIGGER entitlement_support_refresh AFTER INSERT OR UPDATE ON laslog.whitelist_entitlements FOR EACH ROW EXECUTE FUNCTION laslog.refresh_whitelist_support();
CREATE TRIGGER visitor_support_refresh AFTER INSERT OR UPDATE ON laslog.visitor_access_assignments FOR EACH ROW EXECUTE FUNCTION laslog.refresh_whitelist_support();
CREATE TRIGGER membership_support_refresh AFTER INSERT OR UPDATE OF member ON laslog.platform_profiles FOR EACH ROW EXECUTE FUNCTION laslog.refresh_whitelist_support();
DO $$ DECLARE scope record; BEGIN
    FOR scope IN SELECT DISTINCT principal_id,server_id FROM laslog.whitelist_entitlements LOOP
        PERFORM laslog.rebuild_whitelist_support(scope.principal_id,scope.server_id);
    END LOOP;
END $$;
COMMENT ON TABLE laslog.whitelist_support_sources IS 'Rebuildable temporal support factors only. Read original source state/version, current membership/qualification and deadlines; never a standalone game ALLOW.';
