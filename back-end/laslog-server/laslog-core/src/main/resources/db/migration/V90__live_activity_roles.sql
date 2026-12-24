-- Append verified character fields without changing the existing presence and suppression predicates.
CREATE OR REPLACE VIEW laslog.activity_live_presence AS
SELECT a.gateway_id,a.principal_id,a.server_id,a.observed_at,
    c.mode::text AS identity_mode,c.effective_uuid AS minecraft_uuid,c.exact_name::text AS identity_name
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

-- Retain expected reporters even when stale or empty; only an exact fresh snapshot can supply roles.
CREATE FUNCTION laslog.activity_observations(process uuid, observed timestamptz, stale integer)
RETURNS TABLE(server_id uuid,gateway_id uuid,observed_at timestamptz,principal_id uuid,
    identity_mode text,minecraft_uuid uuid,identity_name text)
LANGUAGE sql STABLE SET search_path=pg_catalog,laslog AS $$
WITH eligible AS (
    SELECT x.server_id,x.gateway_id,h.last_accepted_at
    FROM laslog.activity_expected_gateways x
    JOIN laslog.gateway_service_principals g ON g.gateway_id=x.gateway_id
    LEFT JOIN laslog.activity_gateway_sessions h ON h.gateway_id=x.gateway_id AND h.process_generation=process
        AND h.credential_generation=g.credential_generation AND h.last_accepted_at<=observed
        AND h.last_accepted_at>observed-make_interval(secs=>stale))
SELECT e.server_id,e.gateway_id,e.last_accepted_at,p.principal_id,p.identity_mode,p.minecraft_uuid,p.identity_name
FROM eligible e LEFT JOIN laslog.activity_live_presence p ON p.gateway_id=e.gateway_id AND p.server_id=e.server_id
    AND p.observed_at=e.last_accepted_at;
$$;

-- The sampler and visitor population retain their people-only projection (no role count needed).
CREATE OR REPLACE FUNCTION laslog.activity_population(process uuid, observed timestamptz, stale integer)
RETURNS TABLE(server_id uuid,expected bigint,fresh bigint,online bigint,observed_at timestamptz)
LANGUAGE sql STABLE SET search_path=pg_catalog,laslog AS $$
SELECT o.server_id,count(DISTINCT o.gateway_id),count(DISTINCT o.gateway_id) FILTER(WHERE o.observed_at IS NOT NULL),
    count(DISTINCT o.principal_id),min(o.observed_at)
FROM laslog.activity_observations(process,observed,stale) o
GROUP BY GROUPING SETS ((o.server_id),());
$$;

CREATE FUNCTION laslog.activity_role_population(process uuid, observed timestamptz, stale integer)
RETURNS TABLE(server_id uuid,expected bigint,fresh bigint,online bigint,observed_at timestamptz,role_count bigint)
LANGUAGE sql STABLE SET search_path=pg_catalog,laslog AS $$
SELECT o.server_id,count(DISTINCT o.gateway_id),count(DISTINCT o.gateway_id) FILTER(WHERE o.observed_at IS NOT NULL),
    count(DISTINCT o.principal_id),min(o.observed_at),
    count(DISTINCT (o.identity_mode,o.minecraft_uuid)) FILTER(WHERE o.identity_mode IS NOT NULL AND o.minecraft_uuid IS NOT NULL)
FROM laslog.activity_observations(process,observed,stale) o
GROUP BY GROUPING SETS ((o.server_id),());
$$;
