CREATE TABLE laslog.activity_gateway_sessions (
    gateway_id uuid PRIMARY KEY REFERENCES laslog.gateway_service_principals(gateway_id),
    process_generation uuid NOT NULL,
    generation uuid NOT NULL,
    credential_generation bigint NOT NULL CHECK (credential_generation>0),
    watermark timestamptz NOT NULL,
    freshness_token uuid NOT NULL,
    last_sequence bigint NOT NULL DEFAULT 0 CHECK (last_sequence>=0),
    last_accepted_at timestamptz,
    previous_token uuid,
    payload_hash bytea CHECK (octet_length(payload_hash)=32),
    CHECK ((last_sequence>0)=(last_accepted_at IS NOT NULL)),
    CHECK ((last_sequence>0)=(previous_token IS NOT NULL)),
    CHECK (last_accepted_at IS NULL OR last_accepted_at=watermark)
);
CREATE INDEX activity_session_receipt_expiry ON laslog.activity_gateway_sessions(watermark) WHERE payload_hash IS NOT NULL;

-- Arrival order belongs to the live connection, not to its current target or reporting generation.
-- The immutable admission key uniquely identifies the tuple at a given connection sequence.
CREATE TABLE laslog.activity_arrival_floors (
    gateway_id uuid NOT NULL,
    connection_id uuid NOT NULL,
    arrival_sequence bigint NOT NULL CHECK (arrival_sequence>0),
    PRIMARY KEY (gateway_id,connection_id)
);

-- Closure already owns the game row; it must not take the activity session or the native lock here.
CREATE FUNCTION laslog.clear_activity_arrival_floor() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog,laslog AS $$
BEGIN
    DELETE FROM laslog.activity_arrival_floors WHERE gateway_id=OLD.gateway_id AND connection_id=OLD.connection_id;
    RETURN NULL;
END $$;
CREATE TRIGGER activity_arrival_floor_end AFTER UPDATE OF state ON laslog.gateway_game_connections
    FOR EACH ROW WHEN (OLD.state<>'ENDED' AND NEW.state='ENDED') EXECUTE FUNCTION laslog.clear_activity_arrival_floor();
CREATE TRIGGER activity_arrival_floor_delete AFTER DELETE ON laslog.gateway_game_connections
    FOR EACH ROW EXECUTE FUNCTION laslog.clear_activity_arrival_floor();

CREATE TABLE laslog.activity_live_arrivals (
    gateway_id uuid NOT NULL REFERENCES laslog.activity_gateway_sessions(gateway_id),
    connection_id uuid NOT NULL,
    server_id uuid NOT NULL,
    transfer_id uuid NOT NULL,
    arrival_sequence bigint NOT NULL CHECK (arrival_sequence>0),
    principal_id uuid NOT NULL,
    observed_at timestamptz NOT NULL,
    PRIMARY KEY (gateway_id,connection_id)
);
CREATE INDEX activity_live_by_principal ON laslog.activity_live_arrivals(principal_id);
CREATE INDEX activity_live_by_server ON laslog.activity_live_arrivals(server_id);
CREATE INDEX activity_live_expiry ON laslog.activity_live_arrivals(observed_at);

CREATE VIEW laslog.activity_visible_servers AS
SELECT s.server_id,s.name,s.state,s.created_at FROM laslog.managed_servers s
WHERE s.state IN ('ACTIVE','ARCHIVED')
  AND NOT EXISTS(SELECT 1 FROM laslog.server_suppression_roots r WHERE r.server_id=s.server_id)
  AND NOT EXISTS(SELECT 1 FROM laslog.server_deletion_requests r WHERE r.server_id=s.server_id AND r.state IN ('EXECUTING','DELETED'));

CREATE VIEW laslog.activity_expected_gateways AS
SELECT DISTINCT e.bound_server AS server_id,e.gateway_id
FROM laslog.gateway_endpoints e
JOIN laslog.gateway_service_principals g ON g.gateway_id=e.gateway_id AND g.state='ACTIVE'
JOIN laslog.gateway_server_scopes x ON x.gateway_id=e.gateway_id AND x.server_id=e.bound_server
JOIN laslog.activity_visible_servers s ON s.server_id=e.bound_server AND s.state='ACTIVE'
WHERE e.present;

-- Reduction records this fence when a target leaves ACTIVE. A fence on another target (or
-- a connection-wide head advanced for another reason) says nothing about this observed arrival.
CREATE INDEX activity_server_fence_order ON laslog.gateway_execution_commands(gateway_id,connection_id,target_id,execution_version)
    WHERE action='FENCE_TARGET' AND reason_code='SERVER_INACTIVE' AND source_type='SERVER' AND source_id=target_id;
CREATE VIEW laslog.activity_server_fences AS
SELECT gateway_id,connection_id,target_id AS server_id,execution_version
FROM laslog.gateway_execution_commands
WHERE action='FENCE_TARGET' AND reason_code='SERVER_INACTIVE' AND source_type='SERVER' AND source_id=target_id;

-- This projection requires current binding and confirmed ownership; the session timestamp is
-- observational and is not a physical proof or an entitlement. Consumers apply the freshness window.
CREATE VIEW laslog.activity_live_presence AS
SELECT a.gateway_id,a.principal_id,a.server_id,a.observed_at
FROM laslog.activity_live_arrivals a
JOIN laslog.activity_gateway_sessions h ON h.gateway_id=a.gateway_id AND h.last_accepted_at=a.observed_at
JOIN laslog.gateway_service_principals g ON g.gateway_id=a.gateway_id AND g.state='ACTIVE'
    AND g.credential_generation=h.credential_generation
JOIN laslog.activity_expected_gateways x ON x.server_id=a.server_id AND x.gateway_id=a.gateway_id
JOIN laslog.gateway_endpoint_admission_keys k ON k.gateway_id=a.gateway_id AND k.transfer_id=a.transfer_id
JOIN laslog.gateway_admission_decisions d ON d.gateway_id=a.gateway_id AND d.transfer_id=a.transfer_id
    AND d.connection_id=a.connection_id AND d.server_id=a.server_id AND d.transfer_sequence=a.arrival_sequence AND d.decision='ALLOW'
JOIN laslog.gateway_endpoints e ON e.gateway_id=k.gateway_id AND e.endpoint_id=k.endpoint_id
    AND e.server_name=k.server_name AND e.present AND e.bound_server=a.server_id AND e.revision=k.endpoint_revision
JOIN laslog.gateway_game_connections c ON c.connection_id=a.connection_id AND c.gateway_id=a.gateway_id
    AND c.principal_id=a.principal_id AND c.state='IDENTITY_CONFIRMED'
JOIN laslog.gateway_native_connections n ON n.gateway_id=c.gateway_id AND n.native_handle=c.native_handle AND n.ended_at IS NULL
JOIN laslog.minecraft_identity_links l ON l.link_id=c.link_id AND l.principal_id=a.principal_id
    AND l.mode=c.mode AND l.identity_uuid=c.effective_uuid AND l.state='ACTIVE'
JOIN laslog.platform_principals p ON p.principal_id=a.principal_id AND NOT p.terminal
JOIN laslog.platform_profiles f ON f.principal_id=p.principal_id AND NOT f.suspended
    AND f.entered_at IS NOT NULL
WHERE NOT EXISTS(SELECT 1 FROM laslog.project_trusted_deleted_subjects t WHERE t.issuer=p.issuer AND t.subject=p.subject)
  AND NOT EXISTS(SELECT 1 FROM laslog.personal_work_suppression_roots r WHERE r.principal_id=p.principal_id)
  AND NOT EXISTS(SELECT 1 FROM laslog.activity_server_fences f WHERE f.gateway_id=a.gateway_id
      AND f.connection_id=a.connection_id AND f.server_id=a.server_id AND f.execution_version>d.execution_version);

CREATE TABLE laslog.activity_playtime_daily (
    principal_id uuid NOT NULL,
    stat_day date NOT NULL,
    scope smallint NOT NULL CHECK (scope BETWEEN 0 AND 3),
    server_id uuid,
    identity_mode text,
    minecraft_uuid uuid,
    identity_name text,
    name_at timestamptz,
    duration_us bigint NOT NULL CHECK (duration_us BETWEEN 1 AND 86400000000),
    UNIQUE NULLS NOT DISTINCT (principal_id,stat_day,scope,server_id,identity_mode,minecraft_uuid),
    CHECK ((server_id IS NOT NULL)=(scope IN (1,3))),
    CHECK ((scope IN (2,3) AND identity_mode IS NOT NULL AND identity_mode IN ('PREMIUM','OFFLINE')
            AND minecraft_uuid IS NOT NULL AND identity_name IS NOT NULL AND name_at IS NOT NULL)
        OR (scope IN (0,1) AND identity_mode IS NULL AND minecraft_uuid IS NULL AND identity_name IS NULL AND name_at IS NULL))
);
CREATE INDEX activity_daily_by_scope ON laslog.activity_playtime_daily(scope,stat_day,principal_id);
CREATE INDEX activity_daily_by_server ON laslog.activity_playtime_daily(server_id,scope,stat_day,principal_id) WHERE server_id IS NOT NULL;

-- The same key has one disjoint multirange of observed coverage, even with overlapping
-- reporters/accounts. It is mutable only until closed_before and discarded once the day is sealed.
CREATE TABLE laslog.activity_playtime_coverage (
    principal_id uuid NOT NULL,
    stat_day date NOT NULL,
    scope smallint NOT NULL,
    server_id uuid,
    identity_mode text,
    minecraft_uuid uuid,
    covered tstzmultirange NOT NULL,
    UNIQUE NULLS NOT DISTINCT (principal_id,stat_day,scope,server_id,identity_mode,minecraft_uuid)
);
CREATE INDEX activity_coverage_expiry ON laslog.activity_playtime_coverage(stat_day);
CREATE INDEX activity_coverage_by_server ON laslog.activity_playtime_coverage(server_id) WHERE server_id IS NOT NULL;
CREATE TABLE laslog.activity_coverage_cutoff (
    singleton boolean PRIMARY KEY CHECK (singleton),
    closed_before date NOT NULL
);
INSERT INTO laslog.activity_coverage_cutoff VALUES (true,'-infinity');

-- Raw credit is compacted within a Shanghai day and retained independently of long-term totals.
CREATE TABLE laslog.activity_playtime_segments (
    gateway_id uuid NOT NULL,
    connection_id uuid NOT NULL,
    transfer_id uuid NOT NULL,
    arrival_sequence bigint NOT NULL CHECK (arrival_sequence>0),
    principal_id uuid NOT NULL,
    server_id uuid NOT NULL,
    identity_mode text NOT NULL CHECK (identity_mode IN ('PREMIUM','OFFLINE')),
    minecraft_uuid uuid NOT NULL,
    started_at timestamptz NOT NULL,
    ended_at timestamptz NOT NULL CHECK (ended_at>started_at),
    PRIMARY KEY (gateway_id,connection_id,started_at),
    UNIQUE (gateway_id,connection_id,ended_at)
);
CREATE INDEX activity_segments_expiry ON laslog.activity_playtime_segments(ended_at);
CREATE INDEX activity_segments_by_principal ON laslog.activity_playtime_segments(principal_id);
CREATE INDEX activity_segments_by_server ON laslog.activity_playtime_segments(server_id);

CREATE TABLE laslog.activity_online_samples (
    server_id uuid,
    sampled_at timestamptz NOT NULL,
    status text NOT NULL CHECK (status IN ('COMPLETE','PARTIAL','UNAVAILABLE','NOT_CONFIGURED')),
    online_count integer CHECK (online_count>=0),
    sample_minutes integer NOT NULL CHECK (sample_minutes IN (1,5,10,15)),
    UNIQUE NULLS NOT DISTINCT (server_id,sampled_at),
    CHECK ((online_count IS NOT NULL)=(status IN ('COMPLETE','PARTIAL')))
);
CREATE INDEX activity_samples_by_time ON laslog.activity_online_samples(sampled_at);
CREATE TABLE laslog.activity_online_daily (
    server_id uuid,
    stat_day date NOT NULL,
    status text NOT NULL CHECK (status IN ('COMPLETE','PARTIAL','UNAVAILABLE','NOT_CONFIGURED')),
    peak_online integer CHECK (peak_online>=0),
    sum_online bigint NOT NULL CHECK (sum_online>=0),
    complete_samples integer NOT NULL CHECK (complete_samples>=0),
    expected_samples integer NOT NULL CHECK (expected_samples>=complete_samples),
    UNIQUE NULLS NOT DISTINCT (server_id,stat_day),
    CHECK ((peak_online IS NULL)=(complete_samples=0)),
    CHECK ((status='NOT_CONFIGURED')=(expected_samples=0)),
    CHECK ((status='COMPLETE')=(complete_samples>0 AND complete_samples=expected_samples))
);
CREATE TABLE laslog.activity_sampling_timeline (
    started_at timestamptz PRIMARY KEY,
    ended_at timestamptz CHECK (ended_at>started_at),
    sample_minutes integer CHECK (sample_minutes IN (1,5,10,15))
);
CREATE UNIQUE INDEX activity_one_open_sampling_period ON laslog.activity_sampling_timeline((ended_at IS NULL)) WHERE ended_at IS NULL;
CREATE TABLE laslog.activity_maintenance (
    singleton boolean PRIMARY KEY CHECK (singleton),
    last_sample_slot timestamptz,
    last_rollup_slot timestamptz,
    next_rollup_day date
);
INSERT INTO laslog.activity_maintenance(singleton) VALUES (true);

-- Verify the immutable operation, its decision and historical endpoint proof before treating
-- a stale scope as an exclusion. Ended/purged operations retain their minimal tombstone path.
CREATE FUNCTION laslog.activity_arrival_evidence(owner uuid, active jsonb)
RETURNS TABLE(connection_id uuid,server_id uuid,transfer_id uuid,arrival_sequence bigint,
    principal_id uuid,identity_mode text,minecraft_uuid uuid,identity_name text,evidence text,track_order boolean)
LANGUAGE sql STABLE SET search_path=pg_catalog,laslog AS $$
SELECT a.connection_id,a.server_id,a.transfer_id,a.arrival_sequence,c.principal_id,c.mode::text,c.effective_uuid,c.exact_name::text,
    CASE WHEN k.transfer_id IS NULL OR d.decision='DENY' THEN 'INVALID'
         WHEN obsolete.known THEN 'EXCLUDED'
         WHEN NOT verified.live_owner THEN 'INVALID'
         WHEN a.arrival_sequence<af.arrival_sequence OR NOT e.present OR e.bound_server IS DISTINCT FROM a.server_id
              OR e.revision<>ek.endpoint_revision OR s.state<>'ACTIVE' OR gs.gateway_id IS NULL
              OR EXISTS(SELECT 1 FROM laslog.activity_server_fences f WHERE f.gateway_id=k.gateway_id
                  AND f.connection_id=k.connection_id AND f.server_id=k.target_id AND f.execution_version>d.execution_version)
             THEN 'EXCLUDED'
         ELSE 'INCLUDED' END,
    verified.live_owner AND NOT obsolete.known
FROM jsonb_to_recordset(active) AS a(connection_id uuid,server_id uuid,transfer_id uuid,arrival_sequence bigint)
LEFT JOIN laslog.gateway_admission_operation_keys k ON k.gateway_id=owner AND k.transfer_id=a.transfer_id
    AND k.connection_id=a.connection_id AND k.target_id=a.server_id AND k.transfer_sequence=a.arrival_sequence
LEFT JOIN laslog.gateway_admission_decisions d ON d.gateway_id=k.gateway_id AND d.transfer_id=k.transfer_id
    AND d.connection_id=k.connection_id AND d.server_id=k.target_id AND d.transfer_sequence=k.transfer_sequence AND d.decision_id=k.decision_id
LEFT JOIN laslog.gateway_endpoint_admission_keys ek ON ek.gateway_id=k.gateway_id AND ek.transfer_id=k.transfer_id
LEFT JOIN laslog.gateway_endpoints e ON e.gateway_id=ek.gateway_id AND e.endpoint_id=ek.endpoint_id
    AND e.server_name=ek.server_name AND e.revision>=ek.endpoint_revision
LEFT JOIN laslog.activity_visible_servers s ON s.server_id=k.target_id
LEFT JOIN laslog.gateway_server_scopes gs ON gs.gateway_id=k.gateway_id AND gs.server_id=k.target_id
LEFT JOIN laslog.gateway_game_connections c ON c.gateway_id=k.gateway_id AND c.connection_id=k.connection_id
LEFT JOIN laslog.gateway_native_connections n ON n.gateway_id=c.gateway_id AND n.native_handle=c.native_handle
LEFT JOIN laslog.minecraft_identity_links l ON l.link_id=c.link_id AND l.principal_id=c.principal_id
    AND l.mode=c.mode AND l.identity_uuid=c.effective_uuid
LEFT JOIN laslog.platform_principals p ON p.principal_id=c.principal_id
LEFT JOIN laslog.platform_profiles f ON f.principal_id=p.principal_id
LEFT JOIN laslog.project_trusted_deleted_subjects t ON t.issuer=p.issuer AND t.subject=p.subject
LEFT JOIN laslog.personal_work_suppression_roots r ON r.principal_id=p.principal_id
LEFT JOIN laslog.activity_arrival_floors af ON af.gateway_id=k.gateway_id AND af.connection_id=k.connection_id
CROSS JOIN LATERAL (SELECT coalesce(c.state='ENDED' OR p.terminal,false) OR n.ended_at IS NOT NULL
    OR t.subject IS NOT NULL OR r.principal_id IS NOT NULL OR (c.connection_id IS NULL AND d.transfer_id IS NULL)
    OR EXISTS(SELECT 1 FROM laslog.server_suppression_roots sr WHERE sr.server_id=k.target_id)
    OR EXISTS(SELECT 1 FROM laslog.server_deletion_requests dr WHERE dr.server_id=k.target_id AND dr.state IN ('EXECUTING','DELETED'))
    AS known) obsolete
CROSS JOIN LATERAL (SELECT (d.decision='ALLOW' AND e.endpoint_id IS NOT NULL AND s.server_id IS NOT NULL
    AND c.state='IDENTITY_CONFIRMED' AND n.native_handle IS NOT NULL AND l.state='ACTIVE'
    AND p.principal_id IS NOT NULL AND NOT f.suspended AND f.entered_at IS NOT NULL) IS TRUE AS live_owner) verified;
$$;

CREATE FUNCTION laslog.accept_activity_snapshot(owner uuid, active jsonb, prior timestamptz, accepted timestamptz, stale integer)
RETURNS integer LANGUAGE plpgsql SET search_path=pg_catalog,laslog AS $$
DECLARE arrivals jsonb; included integer;
BEGIN
    SELECT coalesce(jsonb_agg(to_jsonb(e)),'[]'::jsonb) INTO arrivals FROM laslog.activity_arrival_evidence(owner,active) e;
    IF EXISTS(SELECT 1 FROM jsonb_array_elements(arrivals) a WHERE a->>'evidence'='INVALID') THEN RETURN -1; END IF;
    INSERT INTO laslog.activity_arrival_floors AS floor(gateway_id,connection_id,arrival_sequence)
        SELECT owner,a.connection_id,a.arrival_sequence
        FROM jsonb_to_recordset(arrivals) AS a(connection_id uuid,arrival_sequence bigint,track_order boolean)
        WHERE a.track_order AND NOT EXISTS (SELECT 1 FROM laslog.activity_arrival_floors f
            WHERE f.gateway_id=owner AND f.connection_id=a.connection_id AND f.arrival_sequence>=a.arrival_sequence)
        ON CONFLICT (gateway_id,connection_id) DO UPDATE SET arrival_sequence=excluded.arrival_sequence
        WHERE floor.arrival_sequence<excluded.arrival_sequence;
    IF prior<accepted AND accepted<prior+make_interval(secs=>stale) THEN
        WITH pieces AS (
            SELECT a.connection_id,a.transfer_id,a.arrival_sequence,a.principal_id,a.server_id,
                a.identity_mode,a.minecraft_uuid,a.identity_name,day.stat_day,
                tstzrange(greatest(prior,day.stat_day::timestamp AT TIME ZONE 'Asia/Shanghai'),
                    least(accepted,(day.stat_day+1)::timestamp AT TIME ZONE 'Asia/Shanghai'),'[)') AS piece
            FROM jsonb_to_recordset(arrivals) AS a(connection_id uuid,server_id uuid,transfer_id uuid,arrival_sequence bigint,
                principal_id uuid,identity_mode text,minecraft_uuid uuid,identity_name text,evidence text)
            JOIN laslog.activity_live_arrivals old ON old.gateway_id=owner AND old.connection_id=a.connection_id
                AND old.server_id=a.server_id AND old.transfer_id=a.transfer_id AND old.arrival_sequence=a.arrival_sequence
                AND old.principal_id=a.principal_id AND old.observed_at=prior
            CROSS JOIN LATERAL (SELECT (prior AT TIME ZONE 'Asia/Shanghai')::date + i AS stat_day
                FROM generate_series(0,(accepted AT TIME ZONE 'Asia/Shanghai')::date-(prior AT TIME ZONE 'Asia/Shanghai')::date) i) day
            WHERE a.evidence='INCLUDED'
              AND day.stat_day>=(SELECT closed_before FROM laslog.activity_coverage_cutoff WHERE singleton)),
        extended AS (
            UPDATE laslog.activity_playtime_segments s SET ended_at=upper(p.piece)
            FROM pieces p
            WHERE NOT isempty(p.piece) AND s.gateway_id=owner AND s.connection_id=p.connection_id
                AND s.transfer_id=p.transfer_id AND s.arrival_sequence=p.arrival_sequence AND s.ended_at=lower(p.piece)
                AND (s.started_at AT TIME ZONE 'Asia/Shanghai')::date=p.stat_day
            RETURNING s.connection_id,s.ended_at),
        inserted AS (
            INSERT INTO laslog.activity_playtime_segments
                (gateway_id,connection_id,transfer_id,arrival_sequence,principal_id,server_id,identity_mode,minecraft_uuid,started_at,ended_at)
            SELECT owner,p.connection_id,p.transfer_id,p.arrival_sequence,p.principal_id,p.server_id,p.identity_mode,p.minecraft_uuid,
                lower(p.piece),upper(p.piece)
            FROM pieces p WHERE NOT isempty(p.piece) AND NOT EXISTS (
                SELECT 1 FROM extended x WHERE x.connection_id=p.connection_id AND x.ended_at=upper(p.piece))),
        scoped AS (
            SELECT p.principal_id,p.stat_day,v.scope,
                CASE WHEN v.scope IN (1,3) THEN p.server_id END AS server_id,
                CASE WHEN v.scope IN (2,3) THEN p.identity_mode END AS identity_mode,
                CASE WHEN v.scope IN (2,3) THEN p.minecraft_uuid END AS minecraft_uuid,
                max(CASE WHEN v.scope IN (2,3) THEN p.identity_name END) AS identity_name,
                range_agg(p.piece) AS covered
            FROM pieces p CROSS JOIN (VALUES (0::smallint),(1::smallint),(2::smallint),(3::smallint)) v(scope)
            WHERE NOT isempty(p.piece)
            GROUP BY 1,2,3,4,5,6),
        merged AS (
            INSERT INTO laslog.activity_playtime_coverage AS saved
                (principal_id,stat_day,scope,server_id,identity_mode,minecraft_uuid,covered)
            SELECT principal_id,stat_day,scope,server_id,identity_mode,minecraft_uuid,covered FROM scoped ORDER BY 1,2,3,4,5,6
            ON CONFLICT (principal_id,stat_day,scope,server_id,identity_mode,minecraft_uuid)
            DO UPDATE SET covered=saved.covered+excluded.covered
            RETURNING *)
        INSERT INTO laslog.activity_playtime_daily AS daily
            (principal_id,stat_day,scope,server_id,identity_mode,minecraft_uuid,identity_name,name_at,duration_us)
        SELECT m.principal_id,m.stat_day,m.scope,m.server_id,m.identity_mode,m.minecraft_uuid,s.identity_name,
            CASE WHEN m.scope IN (2,3) THEN accepted END,
            (SELECT (sum(extract(epoch FROM upper(r)-lower(r)))*1000000)::bigint FROM unnest(m.covered) r)
        FROM merged m JOIN scoped s ON s.principal_id=m.principal_id AND s.stat_day=m.stat_day AND s.scope=m.scope
            AND s.server_id IS NOT DISTINCT FROM m.server_id AND s.identity_mode IS NOT DISTINCT FROM m.identity_mode
            AND s.minecraft_uuid IS NOT DISTINCT FROM m.minecraft_uuid
        ORDER BY 1,2,3,4,5,6
        ON CONFLICT (principal_id,stat_day,scope,server_id,identity_mode,minecraft_uuid) DO UPDATE SET
            duration_us=excluded.duration_us,
            identity_name=CASE WHEN (excluded.name_at,excluded.identity_name)>(daily.name_at,daily.identity_name)
                THEN excluded.identity_name ELSE daily.identity_name END,
            name_at=greatest(daily.name_at,excluded.name_at);
    END IF;
    WITH observed AS MATERIALIZED (
        SELECT a.connection_id,a.server_id,a.transfer_id,a.arrival_sequence,a.principal_id
        FROM jsonb_to_recordset(arrivals) AS a(connection_id uuid,server_id uuid,transfer_id uuid,arrival_sequence bigint,
            principal_id uuid,evidence text) WHERE a.evidence='INCLUDED'),
    omitted AS (
        DELETE FROM laslog.activity_live_arrivals a WHERE a.gateway_id=owner AND NOT EXISTS (
            SELECT 1 FROM observed o WHERE o.connection_id=a.connection_id))
    INSERT INTO laslog.activity_live_arrivals(gateway_id,connection_id,server_id,transfer_id,arrival_sequence,principal_id,observed_at)
        SELECT owner,connection_id,server_id,transfer_id,arrival_sequence,principal_id,accepted FROM observed
        ON CONFLICT (gateway_id,connection_id) DO UPDATE SET server_id=excluded.server_id,transfer_id=excluded.transfer_id,
            arrival_sequence=excluded.arrival_sequence,principal_id=excluded.principal_id,observed_at=excluded.observed_at;
    GET DIAGNOSTICS included=ROW_COUNT;
    RETURN included;
END $$;

CREATE FUNCTION laslog.activity_population(process uuid, observed timestamptz, stale integer)
RETURNS TABLE(server_id uuid,expected bigint,fresh bigint,online bigint,observed_at timestamptz)
LANGUAGE sql STABLE SET search_path=pg_catalog,laslog AS $$
WITH eligible AS MATERIALIZED (
    SELECT x.server_id,x.gateway_id,h.last_accepted_at
    FROM laslog.activity_expected_gateways x
    JOIN laslog.gateway_service_principals g ON g.gateway_id=x.gateway_id
    LEFT JOIN laslog.activity_gateway_sessions h ON h.gateway_id=x.gateway_id AND h.process_generation=process
        AND h.credential_generation=g.credential_generation AND h.last_accepted_at<=observed
        AND h.last_accepted_at>observed-make_interval(secs=>stale)),
reporters AS (
    SELECT e.server_id,grouping(e.server_id) AS community,count(DISTINCT e.gateway_id) AS expected,
        count(DISTINCT e.gateway_id) FILTER(WHERE e.last_accepted_at IS NOT NULL) AS fresh,
        min(e.last_accepted_at) AS observed_at
    FROM eligible e GROUP BY GROUPING SETS ((e.server_id),())),
people AS (
    SELECT p.server_id,grouping(p.server_id) AS community,count(DISTINCT p.principal_id) AS online
    FROM laslog.activity_live_presence p JOIN eligible e ON e.gateway_id=p.gateway_id AND e.server_id=p.server_id
        AND e.last_accepted_at=p.observed_at
    GROUP BY GROUPING SETS ((p.server_id),()))
SELECT r.server_id,r.expected,r.fresh,coalesce(p.online,0),r.observed_at
FROM reporters r LEFT JOIN people p ON p.community=r.community AND p.server_id IS NOT DISTINCT FROM r.server_id;
$$;

CREATE FUNCTION laslog.sample_activity(slot timestamptz, observed timestamptz, process uuid, minutes integer, stale integer)
RETURNS void LANGUAGE sql SET search_path=pg_catalog,laslog AS $$
WITH scopes AS (
    SELECT NULL::uuid AS server_id
    UNION ALL SELECT s.server_id FROM laslog.activity_visible_servers s WHERE s.created_at<=slot)
INSERT INTO laslog.activity_online_samples(server_id,sampled_at,status,online_count,sample_minutes)
SELECT s.server_id,slot,
    CASE WHEN coalesce(p.expected,0)=0 THEN 'NOT_CONFIGURED' WHEN p.fresh=0 THEN 'UNAVAILABLE'
        WHEN p.fresh=p.expected THEN 'COMPLETE' ELSE 'PARTIAL' END,
    CASE WHEN p.fresh>0 THEN p.online::integer END,minutes
FROM scopes s LEFT JOIN laslog.activity_population(process,observed,stale) p ON p.server_id IS NOT DISTINCT FROM s.server_id
ON CONFLICT (server_id,sampled_at) DO NOTHING;
$$;

-- The timeline counts scheduled slots including missed observations. Observed NOT_CONFIGURED
-- slots are not failures; disabled periods contribute coverage days but no scheduled slots.
-- UTC alignment and Asia/Shanghai day bounds are independent of the session timezone.
CREATE FUNCTION laslog.rollup_activity_day(day date, through timestamptz)
RETURNS void LANGUAGE sql SET search_path=pg_catalog,laslog AS $$
WITH bounds AS (
    SELECT day::timestamp AT TIME ZONE 'Asia/Shanghai' AS starts,
        least((day+1)::timestamp AT TIME ZONE 'Asia/Shanghai',through) AS ends),
periods AS (
    SELECT greatest(t.started_at,b.starts) AS starts,least(t.ended_at,b.ends) AS ends,t.sample_minutes*60 AS step
    FROM bounds b JOIN laslog.activity_sampling_timeline t ON t.started_at<b.ends
        AND (t.ended_at IS NULL OR t.ended_at>b.starts)),
scopes AS (
    SELECT NULL::uuid AS server_id,'-infinity'::timestamptz AS created_at
    UNION ALL SELECT s.server_id,s.created_at FROM laslog.activity_visible_servers s),
scheduled AS (
    SELECT s.server_id,coalesce(sum(ceil(extract(epoch FROM p.ends)/p.step)
        -ceil(extract(epoch FROM greatest(p.starts,s.created_at))/p.step)),0)::integer AS slots
    FROM scopes s JOIN periods p ON greatest(p.starts,s.created_at)<p.ends GROUP BY s.server_id),
actual AS (
    SELECT s.server_id,max(s.online_count) FILTER(WHERE s.status='COMPLETE') AS peak,
        sum(s.online_count) FILTER(WHERE s.status='COMPLETE') AS total,
        count(*) FILTER(WHERE s.status='COMPLETE')::integer AS complete,
        count(*) FILTER(WHERE s.status='NOT_CONFIGURED')::integer AS unconfigured,
        bool_or(s.status='PARTIAL') AS partial
    FROM laslog.activity_online_samples s JOIN bounds b ON s.sampled_at>=b.starts AND s.sampled_at<b.ends
    GROUP BY s.server_id),
daily AS (
    SELECT e.server_id,a.peak,coalesce(a.total,0) AS total,coalesce(a.complete,0) AS complete,
        e.slots-coalesce(a.unconfigured,0) AS expected,a.partial
    FROM scheduled e LEFT JOIN actual a ON a.server_id IS NOT DISTINCT FROM e.server_id)
INSERT INTO laslog.activity_online_daily(server_id,stat_day,status,peak_online,sum_online,complete_samples,expected_samples)
SELECT server_id,day,CASE WHEN expected=0 THEN 'NOT_CONFIGURED' WHEN complete=expected THEN 'COMPLETE'
    WHEN complete>0 OR partial THEN 'PARTIAL' ELSE 'UNAVAILABLE' END,peak,total,complete,expected
FROM daily
ON CONFLICT (server_id,stat_day) DO UPDATE SET status=excluded.status,peak_online=excluded.peak_online,sum_online=excluded.sum_online,
    complete_samples=excluded.complete_samples,expected_samples=excluded.expected_samples;
$$;

CREATE FUNCTION laslog.maintain_activity(at_time timestamptz, process uuid, minutes integer, stale integer)
RETURNS boolean LANGUAGE plpgsql SET search_path=pg_catalog,laslog AS $$
DECLARE period laslog.activity_sampling_timeline%ROWTYPE; state laslog.activity_maintenance%ROWTYPE;
    slot timestamptz; rollup_slot timestamptz; today date; close_before date; retain_after timestamptz;
    period_changed boolean;
    cursor_day date; expired_coverage integer; expired_segments integer; expired_samples integer; expired_live integer; expired_receipts integer;
BEGIN
    SELECT * INTO state FROM laslog.activity_maintenance WHERE singleton FOR UPDATE;
    SELECT * INTO period FROM laslog.activity_sampling_timeline WHERE ended_at IS NULL;
    period_changed:=period.started_at IS NULL OR minutes IS DISTINCT FROM period.sample_minutes;
    IF period_changed THEN
        IF period.started_at>=at_time THEN RAISE EXCEPTION 'Activity sampling clock did not advance'; END IF;
        UPDATE laslog.activity_sampling_timeline SET ended_at=at_time WHERE ended_at IS NULL;
        INSERT INTO laslog.activity_sampling_timeline(started_at,sample_minutes) VALUES (at_time,minutes);
        period.started_at:=at_time;
    END IF;
    today:=(at_time AT TIME ZONE 'Asia/Shanghai')::date;
    IF minutes IS NOT NULL THEN
        slot:=date_bin(make_interval(mins=>minutes),at_time,'1970-01-01 00:00:00+00'::timestamptz);
        IF slot>=period.started_at AND at_time<slot+interval '15 seconds'
                AND (state.last_sample_slot IS NULL OR slot>state.last_sample_slot) THEN
            PERFORM laslog.sample_activity(slot,at_time,process,minutes,stale);
            UPDATE laslog.activity_maintenance SET last_sample_slot=slot WHERE singleton;
        END IF;
    END IF;
    -- Persist partial current-day coverage and finish a bounded number of missing daily rollups.
    -- Raw samples are never backfilled, and cannot expire before their final daily rollup.
    cursor_day:=state.next_rollup_day;
    IF cursor_day IS NULL THEN
        SELECT (min(started_at) AT TIME ZONE 'Asia/Shanghai')::date INTO cursor_day FROM laslog.activity_sampling_timeline;
    END IF;
    IF cursor_day IS NOT NULL THEN
        FOR i IN 1..7 LOOP
            EXIT WHEN cursor_day>=today;
            PERFORM laslog.rollup_activity_day(cursor_day,at_time);
            cursor_day:=cursor_day+1;
        END LOOP;
        IF cursor_day IS DISTINCT FROM state.next_rollup_day THEN
            UPDATE laslog.activity_maintenance SET next_rollup_day=cursor_day WHERE singleton;
        END IF;
        rollup_slot:=date_trunc('minute',at_time,'UTC');
        IF period_changed OR state.last_rollup_slot IS NULL
                OR (rollup_slot>state.last_rollup_slot AND (minutes IS NOT NULL
                    OR (state.last_rollup_slot AT TIME ZONE 'Asia/Shanghai')::date<today)) THEN
            PERFORM laslog.rollup_activity_day(today,at_time+interval '1 microsecond');
            UPDATE laslog.activity_maintenance SET last_rollup_slot=rollup_slot WHERE singleton;
        END IF;
    END IF;
    -- The maximum continuity window is 180s; no accepted future interval may include a closed day.
    close_before:=((at_time-interval '180 seconds') AT TIME ZONE 'Asia/Shanghai')::date;
    UPDATE laslog.activity_coverage_cutoff SET closed_before=close_before WHERE singleton AND closed_before<close_before;
    retain_after:=at_time-interval '7776000 seconds';
    DELETE FROM laslog.activity_playtime_coverage WHERE ctid IN (
        SELECT ctid FROM laslog.activity_playtime_coverage
        WHERE stat_day<(SELECT closed_before FROM laslog.activity_coverage_cutoff WHERE singleton)
        ORDER BY stat_day LIMIT 1000 FOR UPDATE SKIP LOCKED);
    GET DIAGNOSTICS expired_coverage=ROW_COUNT;
    DELETE FROM laslog.activity_playtime_segments WHERE ctid IN (
        SELECT ctid FROM laslog.activity_playtime_segments WHERE ended_at<=retain_after
        ORDER BY ended_at LIMIT 1000 FOR UPDATE SKIP LOCKED);
    GET DIAGNOSTICS expired_segments=ROW_COUNT;
    DELETE FROM laslog.activity_online_samples WHERE ctid IN (
        SELECT ctid FROM laslog.activity_online_samples WHERE sampled_at<retain_after
          AND sampled_at<cursor_day::timestamp AT TIME ZONE 'Asia/Shanghai' ORDER BY sampled_at LIMIT 1000 FOR UPDATE SKIP LOCKED);
    GET DIAGNOSTICS expired_samples=ROW_COUNT;
    UPDATE laslog.activity_gateway_sessions SET payload_hash=NULL WHERE gateway_id IN (
        SELECT gateway_id FROM laslog.activity_gateway_sessions WHERE watermark<at_time-interval '180 seconds'
          AND payload_hash IS NOT NULL ORDER BY watermark LIMIT 1000 FOR UPDATE SKIP LOCKED);
    GET DIAGNOSTICS expired_receipts=ROW_COUNT;
    DELETE FROM laslog.activity_live_arrivals WHERE ctid IN (
        SELECT ctid FROM laslog.activity_live_arrivals WHERE observed_at<at_time-interval '180 seconds'
        ORDER BY observed_at LIMIT 1000 FOR UPDATE SKIP LOCKED);
    GET DIAGNOSTICS expired_live=ROW_COUNT;
    RETURN coalesce(cursor_day<today,false) OR greatest(expired_coverage,expired_segments,expired_samples,expired_live,expired_receipts)=1000;
END $$;

-- Replay retains the existing independent suppression root types and dispatch order.
CREATE FUNCTION laslog.purge_activity_server(root uuid) RETURNS integer
LANGUAGE plpgsql SET search_path=pg_catalog,laslog AS $$
BEGIN
    IF NOT EXISTS(SELECT 1 FROM laslog.server_purge_context WHERE transaction_id=txid_current() AND server_id=root) THEN
        RAISE EXCEPTION 'Verified activity SERVER purge context required';
    END IF;
    UPDATE laslog.activity_gateway_sessions SET payload_hash=NULL WHERE gateway_id IN
        (SELECT gateway_id FROM laslog.activity_live_arrivals WHERE server_id=root);
    RETURN 0;
END $$;
DO $$
DECLARE definition text;
    manifest text:='ARRAY[''gateway_admission_decisions'',''gateway_server_scopes''';
    dispatch text:='total:=total+laslog.purge_server_scoped_ends(root);';
BEGIN
    SELECT pg_get_functiondef('laslog.purge_suppressed_server(uuid)'::regprocedure) INTO definition;
    IF cardinality(string_to_array(definition,manifest))<>2 OR cardinality(string_to_array(definition,dispatch))<>2 THEN
        RAISE EXCEPTION 'Expected SERVER activity purge ownership and dispatch not found exactly once';
    END IF;
    definition:=replace(definition,manifest,'ARRAY[''activity_live_arrivals'',''activity_playtime_coverage'',''activity_playtime_segments'',
        ''activity_playtime_daily'',''activity_online_samples'',''activity_online_daily'',''gateway_admission_decisions'',''gateway_server_scopes''');
    EXECUTE replace(definition,dispatch,dispatch||' total:=total+laslog.purge_activity_server(root);');
END $$;

CREATE FUNCTION laslog.purge_activity_principal(root uuid) RETURNS integer
LANGUAGE plpgsql SET search_path=pg_catalog,laslog AS $$
DECLARE total integer; affected integer;
BEGIN
    PERFORM singleton FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
    IF NOT FOUND OR NOT laslog.profile_is_suppressed(root) THEN RAISE EXCEPTION 'Trusted activity principal suppression required'; END IF;
    UPDATE laslog.activity_gateway_sessions SET payload_hash=NULL WHERE gateway_id IN
        (SELECT gateway_id FROM laslog.activity_live_arrivals WHERE principal_id=root);
    DELETE FROM laslog.activity_live_arrivals WHERE principal_id=root;
    GET DIAGNOSTICS total=ROW_COUNT;
    DELETE FROM laslog.activity_arrival_floors floor USING laslog.gateway_game_connections c
        WHERE c.principal_id=root AND c.confirmed_at IS NOT NULL
          AND floor.gateway_id=c.gateway_id AND floor.connection_id=c.connection_id;
    GET DIAGNOSTICS affected=ROW_COUNT; total:=total+affected;
    DELETE FROM laslog.activity_playtime_segments WHERE principal_id=root;
    GET DIAGNOSTICS affected=ROW_COUNT; total:=total+affected;
    DELETE FROM laslog.activity_playtime_coverage WHERE principal_id=root;
    GET DIAGNOSTICS affected=ROW_COUNT; total:=total+affected;
    DELETE FROM laslog.activity_playtime_daily WHERE principal_id=root;
    GET DIAGNOSTICS affected=ROW_COUNT; RETURN total+affected;
END $$;
REVOKE ALL ON FUNCTION laslog.purge_activity_principal(uuid),laslog.purge_activity_server(uuid) FROM PUBLIC;

CREATE FUNCTION laslog.observe_activity_principal_deletion() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
BEGIN
    -- Trusted SSO deletion owns the exclusive platform gate before inserting the marker.
    PERFORM laslog.purge_activity_principal(p.principal_id) FROM laslog.platform_principals p
        WHERE p.issuer=NEW.issuer AND p.subject=NEW.subject;
    RETURN NEW;
END $$;
CREATE TRIGGER activity_trusted_principal_deletion AFTER INSERT ON laslog.project_trusted_deleted_subjects
    FOR EACH ROW EXECUTE FUNCTION laslog.observe_activity_principal_deletion();
DO $$
DECLARE definition text; dispatch text:='FOR work IN SELECT work_id FROM laslog.works WHERE owner_type=''PERSONAL''';
BEGIN
    SELECT pg_get_functiondef('laslog.purge_personal_works(uuid)'::regprocedure) INTO definition;
    IF cardinality(string_to_array(definition,dispatch))<>2 THEN
        RAISE EXCEPTION 'Expected PRINCIPAL_WORKS activity purge dispatch not found exactly once';
    END IF;
    EXECUTE replace(definition,dispatch,'total:=total+laslog.purge_activity_principal(root); '||dispatch);
END $$;
