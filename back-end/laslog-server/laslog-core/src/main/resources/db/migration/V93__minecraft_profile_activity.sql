-- Presentation and observations only. The immutable binding reference prevents attribution
-- from crossing even a same-owner release and rebind of the same Minecraft UUID.
CREATE INDEX minecraft_active_links_by_owner ON laslog.minecraft_identity_links(principal_id,created_at,link_id)
    WHERE state='ACTIVE';
-- Like the activity projections, these are rooted in trusted owner operations and
-- erased by the suppression dispatcher, independently of longer-lived identity tombstones.
CREATE TABLE laslog.minecraft_display_defaults (
    principal_id uuid PRIMARY KEY,
    link_id uuid NOT NULL
);
CREATE TABLE laslog.minecraft_display_names (
    link_id uuid PRIMARY KEY,
    game_name varchar(16) NOT NULL CHECK (game_name ~ '^[A-Za-z0-9_]{1,16}$'),
    confirmed_at timestamptz NOT NULL
);
CREATE TABLE laslog.minecraft_binding_observations (
    link_id uuid PRIMARY KEY,
    last_observed_at timestamptz NOT NULL
);
CREATE TABLE laslog.minecraft_binding_activity_days (
    link_id uuid NOT NULL,
    stat_day date NOT NULL,
    duration_us bigint NOT NULL CHECK (duration_us BETWEEN 1 AND 86400000000),
    covered tstzmultirange,
    PRIMARY KEY (link_id,stat_day)
);
CREATE INDEX minecraft_binding_coverage_to_seal ON laslog.minecraft_binding_activity_days(stat_day) WHERE covered IS NOT NULL;
CREATE TABLE laslog.profile_foreground_visits (
    principal_id uuid PRIMARY KEY,
    visited_at timestamptz NOT NULL
);

INSERT INTO laslog.minecraft_display_defaults(principal_id,link_id)
    SELECT DISTINCT ON (principal_id) principal_id,link_id FROM laslog.minecraft_identity_links
    WHERE state='ACTIVE' AND NOT laslog.profile_is_suppressed(principal_id)
    ORDER BY principal_id,(mode='PREMIUM') DESC,created_at,link_id;

CREATE FUNCTION laslog.maintain_minecraft_display_default() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog,laslog AS $$
BEGIN
    IF TG_OP='INSERT' THEN
        IF NEW.state='ACTIVE' AND NOT laslog.profile_is_suppressed(NEW.principal_id) THEN
            INSERT INTO laslog.minecraft_display_defaults VALUES(NEW.principal_id,NEW.link_id)
            ON CONFLICT(principal_id) DO NOTHING;
        END IF;
    ELSIF NEW.state='RELEASED' AND OLD.state='ACTIVE' THEN
        DELETE FROM laslog.minecraft_display_names WHERE link_id=OLD.link_id;
        DELETE FROM laslog.minecraft_binding_activity_days WHERE link_id=OLD.link_id;
        DELETE FROM laslog.minecraft_display_defaults WHERE principal_id=OLD.principal_id AND link_id=OLD.link_id;
        IF FOUND AND NOT laslog.profile_is_suppressed(OLD.principal_id) THEN
            INSERT INTO laslog.minecraft_display_defaults
            SELECT principal_id,link_id FROM laslog.minecraft_identity_links
            WHERE principal_id=OLD.principal_id AND state='ACTIVE'
            ORDER BY created_at,link_id LIMIT 1;
        END IF;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER minecraft_display_default_follows_link AFTER INSERT OR UPDATE OF state ON laslog.minecraft_identity_links
    FOR EACH ROW EXECUTE FUNCTION laslog.maintain_minecraft_display_default();

-- Use the trusted confirmed connection, not the SSO name, an offline route guess, or
-- whichever name happened to occur on the highest-duration game day.
INSERT INTO laslog.minecraft_display_names
    SELECT DISTINCT ON (l.link_id) l.link_id,c.exact_name,c.confirmed_at
    FROM laslog.minecraft_identity_links l JOIN laslog.gateway_game_connections c
      ON c.link_id=l.link_id AND c.principal_id=l.principal_id AND c.mode=l.mode AND c.effective_uuid=l.identity_uuid
    WHERE l.state='ACTIVE' AND c.confirmed_at IS NOT NULL AND c.exact_name ~ '^[A-Za-z0-9_]{1,16}$'
      AND NOT laslog.profile_is_suppressed(l.principal_id)
    ORDER BY l.link_id,c.confirmed_at DESC,c.exact_name COLLATE "C" DESC;
CREATE FUNCTION laslog.remember_confirmed_minecraft_name() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog,laslog AS $$
BEGIN
    IF TG_OP='UPDATE' AND OLD.confirmed_at IS NOT NULL THEN RETURN NEW; END IF;
    INSERT INTO laslog.minecraft_display_names AS n
        SELECT l.link_id,NEW.exact_name,NEW.confirmed_at FROM laslog.minecraft_identity_links l
        WHERE l.link_id=NEW.link_id AND l.principal_id=NEW.principal_id AND l.mode=NEW.mode
          AND l.identity_uuid=NEW.effective_uuid AND l.state='ACTIVE' AND NOT laslog.profile_is_suppressed(l.principal_id)
    ON CONFLICT(link_id) DO UPDATE SET game_name=excluded.game_name,confirmed_at=excluded.confirmed_at
    WHERE (excluded.confirmed_at,excluded.game_name COLLATE "C")>(n.confirmed_at,n.game_name COLLATE "C");
    RETURN NEW;
END $$;
CREATE TRIGGER minecraft_display_confirmed_name AFTER INSERT OR UPDATE OF confirmed_at ON laslog.gateway_game_connections
    FOR EACH ROW WHEN (NEW.state='IDENTITY_CONFIRMED' AND NEW.confirmed_at IS NOT NULL)
    EXECUTE FUNCTION laslog.remember_confirmed_minecraft_name();

CREATE FUNCTION laslog.minecraft_coverage_us(coverage tstzmultirange) RETURNS bigint
LANGUAGE sql IMMUTABLE STRICT PARALLEL SAFE SET search_path=pg_catalog,laslog AS $$
    SELECT (sum(extract(epoch FROM upper(r)-lower(r)))*1000000)::bigint FROM unnest(coverage) r;
$$;

-- Retained segments with their original connection/link can be imported; the older
-- mode/UUID aggregates are deliberately not used as per-binding history.
INSERT INTO laslog.minecraft_binding_activity_days
    SELECT link_id,stat_day,laslog.minecraft_coverage_us(covered),
        CASE WHEN stat_day>=cutoff.closed_before THEN covered END
    FROM (SELECT l.link_id,(s.started_at AT TIME ZONE 'Asia/Shanghai')::date AS stat_day,
          range_agg(tstzrange(s.started_at,s.ended_at,'[)')) AS covered
        FROM laslog.activity_playtime_segments s JOIN laslog.gateway_game_connections c
          ON c.gateway_id=s.gateway_id AND c.connection_id=s.connection_id
        JOIN laslog.minecraft_identity_links l ON l.link_id=c.link_id AND l.principal_id=s.principal_id
          AND l.mode=s.identity_mode AND l.identity_uuid=s.minecraft_uuid AND l.state='ACTIVE'
        WHERE NOT laslog.profile_is_suppressed(l.principal_id)
        GROUP BY 1,2) exact_history CROSS JOIN laslog.activity_coverage_cutoff cutoff;
INSERT INTO laslog.minecraft_binding_observations
    SELECT c.link_id,max(e.observed_at)
    FROM (SELECT gateway_id,connection_id,principal_id,observed_at FROM laslog.activity_live_arrivals
          UNION ALL SELECT gateway_id,connection_id,principal_id,ended_at FROM laslog.activity_playtime_segments) e
    JOIN laslog.gateway_game_connections c ON c.gateway_id=e.gateway_id AND c.connection_id=e.connection_id
      AND c.principal_id=e.principal_id AND c.confirmed_at IS NOT NULL
    JOIN laslog.minecraft_identity_links l ON l.link_id=c.link_id AND l.principal_id=e.principal_id
      AND l.mode=c.mode AND l.identity_uuid=c.effective_uuid
    WHERE NOT laslog.profile_is_suppressed(e.principal_id) GROUP BY c.link_id;

-- Called once inside the existing accepted snapshot transaction. Live rows are only
-- the included arrivals; credited segments have already passed the continuity check.
CREATE FUNCTION laslog.remember_minecraft_activity(owner uuid, prior timestamptz, accepted timestamptz) RETURNS void
LANGUAGE plpgsql SET search_path=pg_catalog,laslog AS $$
BEGIN
    INSERT INTO laslog.minecraft_binding_observations AS seen
        SELECT DISTINCT c.link_id,accepted FROM laslog.activity_live_arrivals a
        JOIN laslog.gateway_game_connections c ON c.gateway_id=a.gateway_id AND c.connection_id=a.connection_id
        WHERE a.gateway_id=owner AND a.observed_at=accepted ORDER BY c.link_id
    ON CONFLICT(link_id) DO UPDATE SET last_observed_at=excluded.last_observed_at
    WHERE seen.last_observed_at<excluded.last_observed_at;
    IF prior IS NULL OR prior>=accepted THEN RETURN; END IF;
    WITH pieces AS (
        SELECT c.link_id,(s.started_at AT TIME ZONE 'Asia/Shanghai')::date AS stat_day,
            range_agg(tstzrange(greatest(s.started_at,prior),s.ended_at,'[)')) AS covered
        FROM laslog.activity_live_arrivals a JOIN laslog.gateway_game_connections c
          ON c.gateway_id=a.gateway_id AND c.connection_id=a.connection_id
        JOIN laslog.activity_playtime_segments s ON s.gateway_id=a.gateway_id AND s.connection_id=a.connection_id
          AND s.transfer_id=a.transfer_id AND s.arrival_sequence=a.arrival_sequence AND s.principal_id=a.principal_id
        WHERE a.gateway_id=owner AND a.observed_at=accepted AND s.ended_at>prior AND s.ended_at<=accepted
        GROUP BY 1,2)
    INSERT INTO laslog.minecraft_binding_activity_days AS day
        SELECT link_id,stat_day,laslog.minecraft_coverage_us(covered),covered FROM pieces ORDER BY link_id,stat_day
    ON CONFLICT(link_id,stat_day) DO UPDATE SET covered=day.covered+excluded.covered,
        duration_us=laslog.minecraft_coverage_us(day.covered+excluded.covered);
END $$;
DO $$
DECLARE definition text; anchor constant text := 'GET DIAGNOSTICS included=ROW_COUNT;';
BEGIN
    SELECT pg_get_functiondef('laslog.accept_activity_snapshot(uuid,jsonb,timestamptz,timestamptz,integer)'::regprocedure) INTO STRICT definition;
    IF cardinality(string_to_array(definition,anchor))<>2 THEN
        RAISE EXCEPTION 'Expected one Minecraft activity acceptance dispatch';
    END IF;
    EXECUTE replace(definition,anchor,anchor||'
    IF included>0 THEN PERFORM laslog.remember_minecraft_activity(owner,prior,accepted); END IF;');
END $$;
CREATE FUNCTION laslog.seal_minecraft_binding_days() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog,laslog AS $$
BEGIN
    UPDATE laslog.minecraft_binding_activity_days SET covered=NULL WHERE stat_day<NEW.closed_before AND covered IS NOT NULL;
    RETURN NEW;
END $$;
CREATE TRIGGER minecraft_binding_activity_seal AFTER UPDATE OF closed_before ON laslog.activity_coverage_cutoff
    FOR EACH ROW WHEN (NEW.closed_before>OLD.closed_before) EXECUTE FUNCTION laslog.seal_minecraft_binding_days();

-- Same verified erasure dispatch used by terminal account handling and suppression replay.
ALTER FUNCTION laslog.erase_suppressed_profile(uuid) RENAME TO erase_suppressed_profile_before_activity;
CREATE FUNCTION laslog.erase_suppressed_profile(id uuid) RETURNS void
LANGUAGE plpgsql SET search_path=pg_catalog,laslog AS $$
BEGIN
    PERFORM laslog.erase_suppressed_profile_before_activity(id);
    DELETE FROM laslog.profile_foreground_visits WHERE principal_id=id;
    DELETE FROM laslog.minecraft_display_defaults WHERE principal_id=id;
    DELETE FROM laslog.minecraft_display_names d USING laslog.minecraft_identity_links l WHERE d.link_id=l.link_id AND l.principal_id=id;
    DELETE FROM laslog.minecraft_binding_observations d USING laslog.minecraft_identity_links l WHERE d.link_id=l.link_id AND l.principal_id=id;
    DELETE FROM laslog.minecraft_binding_activity_days d USING laslog.minecraft_identity_links l WHERE d.link_id=l.link_id AND l.principal_id=id;
END $$;
