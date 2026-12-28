-- V103 review against an isolated restored LASLOG database already on V94 or later, pre-V103.
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL search_path = pg_catalog;
SET LOCAL TIME ZONE 'UTC';

DO $review$
BEGIN
    IF (SELECT success AND version IN ('94', '95', '96', '97', '98', '99', '100', '101', '102')
        FROM public.flyway_schema_history ORDER BY installed_rank DESC LIMIT 1) IS DISTINCT FROM true THEN
        RAISE EXCEPTION 'V103 review requires an isolated V94 through V102 business database';
    END IF;
END
$review$;

\if :{?laslog_upgrade_gate}
\else
SELECT transaction_timestamp() AS snapshot_at_utc;
\endif

WITH pending AS (
    SELECT work_id, principal_id, request_id, expires_at,
           author_edit_for, author_edit_for_revision,
           expires_at > transaction_timestamp() AS live
    FROM laslog.work_attribution_requests WHERE state = 'PENDING'
), findings AS (
    SELECT 'DUAL_CURRENT_CREDIT' AS finding, a.work_id, a.principal_id,
           array_agg(a.attribution_id ORDER BY a.attribution_id) AS records
    FROM laslog.work_attributions a GROUP BY a.work_id, a.principal_id HAVING count(*) > 1
    UNION ALL
    SELECT 'CURRENT_CREDIT_CONSENT_MISMATCH', a.work_id, a.principal_id, ARRAY[a.attribution_id]
    FROM laslog.work_attributions a
    JOIN laslog.work_attribution_requests r ON r.request_id = a.accepted_request_id
    WHERE r.state <> 'ACCEPTED'
       OR (r.work_id, r.principal_id, r.type) <> (a.work_id, a.principal_id, a.type)
    UNION ALL
    SELECT 'LIVE_CREDIT_OVERLAP', p.work_id, p.principal_id, ARRAY[p.request_id, a.attribution_id]
    FROM pending p JOIN laslog.work_attributions a USING (work_id, principal_id)
    WHERE p.live
      AND NOT (p.author_edit_for IS NOT DISTINCT FROM a.attribution_id
               AND p.author_edit_for_revision = a.revision AND a.type = 'AUTHOR')
    UNION ALL
    SELECT CASE WHEN count(*) FILTER (WHERE live) > 1 THEN 'PARALLEL_LIVE_INVITATIONS'
                ELSE 'EXPIRED_SLOT_COLLISION' END,
           work_id, principal_id, array_agg(request_id ORDER BY expires_at, request_id)
    FROM pending GROUP BY work_id, principal_id HAVING count(*) > 1
)
\if :{?laslog_upgrade_gate}
SELECT to_json(NOT EXISTS (SELECT FROM findings));
\else
SELECT finding, work_id, principal_id, records
FROM findings ORDER BY finding, work_id, principal_id, records;
\endif

ROLLBACK;
