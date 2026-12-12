-- Scores and ordinals are fixed for a short version; disclosure names are never stored here.
CREATE TABLE laslog.activity_rank_snapshots (
    snapshot_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    process_generation uuid NOT NULL,
    issuer varchar(2048) NOT NULL,
    server_id uuid,
    business_day date NOT NULL,
    range_start date NOT NULL,
    range_end date NOT NULL CHECK (range_end>range_start),
    expires_at timestamptz NOT NULL,
    UNIQUE NULLS NOT DISTINCT (process_generation,issuer,server_id,business_day,range_start,range_end)
);
CREATE INDEX activity_rank_snapshot_expiry ON laslog.activity_rank_snapshots(expires_at,snapshot_id);
CREATE INDEX activity_rank_snapshot_server ON laslog.activity_rank_snapshots(server_id) WHERE server_id IS NOT NULL;

CREATE TABLE laslog.activity_rank_scores (
    snapshot_id uuid NOT NULL REFERENCES laslog.activity_rank_snapshots(snapshot_id) ON DELETE CASCADE,
    ordinal bigint NOT NULL CHECK (ordinal>0),
    principal_id uuid NOT NULL,
    duration_us bigint NOT NULL CHECK (duration_us>0),
    PRIMARY KEY(snapshot_id,ordinal)
);
CREATE UNIQUE INDEX activity_rank_score_principal ON laslog.activity_rank_scores(principal_id,snapshot_id);

CREATE FUNCTION laslog.open_activity_rank_snapshot(generation uuid, rank_issuer text, rank_server uuid,
    business_date date, first_day date, end_day date, at_time timestamptz) RETURNS uuid
LANGUAGE plpgsql SET search_path=pg_catalog,laslog AS $$
DECLARE version_id uuid;
BEGIN
    -- Browser owns the shared platform authority gate. Serialize only competing builds for this key.
    SELECT snapshot_id INTO version_id FROM laslog.activity_rank_snapshots
    WHERE process_generation=generation AND issuer=rank_issuer AND server_id IS NOT DISTINCT FROM rank_server
        AND business_day=business_date AND range_start=first_day AND range_end=end_day AND expires_at>at_time;
    IF FOUND THEN RETURN version_id; END IF;

    PERFORM pg_advisory_xact_lock(hashtextextended(jsonb_build_array('activity rank',generation,rank_issuer,
        rank_server,business_date,first_day,end_day)::text,0));
    SELECT snapshot_id INTO version_id FROM laslog.activity_rank_snapshots
    WHERE process_generation=generation AND issuer=rank_issuer AND server_id IS NOT DISTINCT FROM rank_server
        AND business_day=business_date AND range_start=first_day AND range_end=end_day AND expires_at>at_time;
    IF FOUND THEN RETURN version_id; END IF;

    DELETE FROM laslog.activity_rank_snapshots
    WHERE process_generation=generation AND issuer=rank_issuer AND server_id IS NOT DISTINCT FROM rank_server
        AND business_day=business_date AND range_start=first_day AND range_end=end_day AND expires_at<=at_time;
    INSERT INTO laslog.activity_rank_snapshots(process_generation,issuer,server_id,business_day,range_start,range_end,expires_at)
    VALUES(generation,rank_issuer,rank_server,business_date,first_day,end_day,at_time+interval '5 minutes')
    RETURNING snapshot_id INTO version_id;

    INSERT INTO laslog.activity_rank_scores(snapshot_id,ordinal,principal_id,duration_us)
    SELECT version_id,row_number() OVER (ORDER BY totals.duration_us DESC,totals.principal_id),
        totals.principal_id,totals.duration_us
    FROM (
        SELECT d.principal_id,sum(d.duration_us)::bigint AS duration_us
        FROM laslog.activity_playtime_daily d
        WHERE d.scope=CASE WHEN rank_server IS NULL THEN 0 ELSE 1 END
            AND (d.server_id=rank_server OR (rank_server IS NULL AND d.server_id IS NULL))
            AND d.stat_day>=first_day AND d.stat_day<end_day
        GROUP BY d.principal_id
    ) totals
    JOIN laslog.platform_principals i USING(principal_id)
    JOIN laslog.platform_profiles p USING(principal_id)
    WHERE i.issuer=rank_issuer AND NOT p.suspended AND NOT laslog.profile_is_suppressed(totals.principal_id);
    RETURN version_id;
END $$;

CREATE FUNCTION laslog.expire_activity_rank_snapshots(at_time timestamptz) RETURNS integer
LANGUAGE plpgsql SET search_path=pg_catalog,laslog AS $$
DECLARE expired integer;
BEGIN
    DELETE FROM laslog.activity_rank_snapshots WHERE snapshot_id IN (
        SELECT snapshot_id FROM laslog.activity_rank_snapshots WHERE expires_at<=at_time
        ORDER BY expires_at,snapshot_id LIMIT 1000 FOR UPDATE SKIP LOCKED);
    GET DIAGNOSTICS expired=ROW_COUNT;
    RETURN expired;
END $$;

-- Erase whole affected versions, not individual rows: old cursors must never silently shift ranks.
CREATE FUNCTION laslog.invalidate_activity_ranks_on_score_deletion() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
BEGIN
    DELETE FROM laslog.activity_rank_snapshots WHERE snapshot_id IN (
        SELECT s.snapshot_id FROM removed d
        JOIN laslog.activity_rank_scores r USING(principal_id)
        JOIN laslog.activity_rank_snapshots s USING(snapshot_id)
        WHERE (d.scope=0 AND s.server_id IS NULL OR d.scope=1 AND s.server_id=d.server_id)
            AND d.stat_day>=s.range_start AND d.stat_day<s.range_end);
    RETURN NULL;
END $$;
REVOKE ALL ON FUNCTION laslog.invalidate_activity_ranks_on_score_deletion() FROM PUBLIC;
CREATE TRIGGER activity_invalidate_deleted_ranks AFTER DELETE ON laslog.activity_playtime_daily
    REFERENCING OLD TABLE AS removed FOR EACH STATEMENT EXECUTE FUNCTION laslog.invalidate_activity_ranks_on_score_deletion();

CREATE FUNCTION laslog.erase_activity_on_terminal_principal() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
BEGIN
    PERFORM laslog.purge_activity_principal(NEW.principal_id);
    RETURN NEW;
END $$;
REVOKE ALL ON FUNCTION laslog.erase_activity_on_terminal_principal() FROM PUBLIC;
CREATE TRIGGER activity_erase_on_terminal_principal AFTER UPDATE OF terminal ON laslog.platform_principals
    FOR EACH ROW WHEN (NEW.terminal AND NOT OLD.terminal) EXECUTE FUNCTION laslog.erase_activity_on_terminal_principal();

-- Register server-owned headers with the existing root owner, including versions with no scores.
DO $$
DECLARE definition text; manifest text:='ARRAY[''activity_live_arrivals''';
BEGIN
    SELECT pg_get_functiondef('laslog.purge_suppressed_server(uuid)'::regprocedure) INTO definition;
    IF cardinality(string_to_array(definition,manifest))<>2 THEN
        RAISE EXCEPTION 'Expected SERVER activity purge ownership not found exactly once';
    END IF;
    EXECUTE replace(definition,manifest,'ARRAY[''activity_rank_snapshots'',''activity_live_arrivals''');
END $$;
