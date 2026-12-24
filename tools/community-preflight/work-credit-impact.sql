-- V9 migration review only. Run against an isolated restored LASLOG business database.
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL search_path = pg_catalog;
SET LOCAL TIME ZONE 'UTC';

SELECT transaction_timestamp() AS snapshot_at_utc,
       current_setting('transaction_isolation') AS isolation_level,
       current_setting('transaction_read_only') AS read_only;

WITH pending AS (
    SELECT work_id, principal_id, request_id, type, expires_at
    FROM laslog.work_attribution_requests
    WHERE state = 'PENDING' AND expires_at > transaction_timestamp()
), subjects AS (
    SELECT work_id, created_by_principal_id AS principal_id FROM laslog.works
    UNION
    SELECT work_id, principal_id FROM laslog.work_attributions
), subject_facts AS (
    SELECT s.work_id, s.principal_id, w.owner_type, w.owner_principal_id, w.project_id,
           s.principal_id = w.created_by_principal_id AS is_creator,
           a.attribution_id AS author_id, a.accepted_request_id AS author_consent_id,
           c.attribution_id AS contributor_id, c.accepted_request_id AS contributor_consent_id
    FROM subjects s
    JOIN laslog.works w USING (work_id)
    LEFT JOIN laslog.work_attributions a
        ON a.work_id = s.work_id AND a.principal_id = s.principal_id AND a.type = 'AUTHOR'
    LEFT JOIN laslog.work_attributions c
        ON c.work_id = s.work_id AND c.principal_id = s.principal_id AND c.type = 'CONTRIBUTOR'
), creator_subject_status AS MATERIALIZED (
    SELECT s.principal_id,
           CASE
               WHEN laslog.profile_is_suppressed(s.principal_id) THEN 'SUPPRESSED'
               WHEN p.principal_id IS NULL THEN 'NO_PRINCIPAL'
               WHEN pf.principal_id IS NULL THEN 'NO_PROFILE'
               WHEN pf.suspended THEN 'SUSPENDED'
               WHEN NOT laslog.people_ready(s.principal_id) THEN 'NOT_INITIALIZED'
               ELSE 'LOCALLY_READY'
           END AS subject_status
    FROM (SELECT DISTINCT principal_id FROM subject_facts WHERE is_creator) s
    LEFT JOIN laslog.platform_principals p USING (principal_id)
    LEFT JOIN laslog.platform_profiles pf USING (principal_id)
), creators AS (
    SELECT f.*, c.subject_status,
           f.owner_type = 'PERSONAL' AND f.owner_principal_id <> f.principal_id AS personal_owner_mismatch
    FROM subject_facts f
    JOIN creator_subject_status c USING (principal_id)
    WHERE f.is_creator
), creator_author_gaps AS (
    SELECT work_id, principal_id, contributor_id, subject_status
    FROM creators
    WHERE author_id IS NULL
), latest_author_responses AS (
    -- A retained response can inform review, but never stands in for an existing credit.
    SELECT DISTINCT ON (r.work_id, r.principal_id)
           r.work_id, r.principal_id, r.request_id, r.state, r.ended_at
    FROM laslog.work_attribution_requests r
    JOIN creator_author_gaps g USING (work_id, principal_id)
    WHERE r.type = 'AUTHOR' AND r.state IN ('ACCEPTED', 'REJECTED')
    ORDER BY r.work_id, r.principal_id, r.ended_at DESC, r.request_id DESC
), project_membership_gaps AS (
    SELECT f.*
    FROM subject_facts f
    WHERE f.owner_type = 'PROJECT' AND NOT EXISTS (
        SELECT 1 FROM laslog.project_memberships m
        WHERE m.project_id = f.project_id AND m.principal_id = f.principal_id AND m.ended_at IS NULL
    )
), latest_ended_memberships AS (
    SELECT DISTINCT ON (m.project_id, m.principal_id)
           m.project_id, m.principal_id, m.membership_id, m.ended_at
    FROM laslog.project_memberships m
    JOIN (SELECT DISTINCT project_id, principal_id FROM project_membership_gaps) g USING (project_id, principal_id)
    WHERE m.ended_at IS NOT NULL
    ORDER BY m.project_id, m.principal_id, m.ended_at DESC, m.membership_id DESC
), findings AS (
    SELECT g.work_id, g.principal_id, 'CREATOR_AUTHOR_MISSING' AS finding,
           jsonb_strip_nulls(jsonb_build_object(
               'creator_subject_status', g.subject_status,
               'contributor_attribution_id', g.contributor_id,
               'latest_retained_author_response_request_id', r.request_id,
               'latest_retained_author_response', r.state,
               'latest_retained_author_response_at', r.ended_at
           )) AS evidence
    FROM creator_author_gaps g
    LEFT JOIN latest_author_responses r USING (work_id, principal_id)

    UNION ALL
    SELECT work_id, principal_id, 'CREATOR_IDENTITY_REVIEW',
           jsonb_build_object('creator_subject_status', subject_status,
                              'personal_owner_mismatch', personal_owner_mismatch)
    FROM creators
    WHERE subject_status <> 'LOCALLY_READY' OR personal_owner_mismatch

    UNION ALL
    SELECT work_id, principal_id, 'DUAL_CURRENT_CREDIT',
           jsonb_build_object('author_attribution_id', author_id,
                              'author_accepted_request_id', author_consent_id,
                              'contributor_attribution_id', contributor_id,
                              'contributor_accepted_request_id', contributor_consent_id)
    FROM subject_facts
    WHERE author_id IS NOT NULL AND contributor_id IS NOT NULL

    UNION ALL
    SELECT a.work_id, a.principal_id, 'CURRENT_CREDIT_CONSENT_MISMATCH',
           jsonb_build_object('attribution_id', a.attribution_id, 'credit_type', a.type,
                              'linked_request_id', r.request_id, 'linked_work_id', r.work_id,
                              'linked_principal_id', r.principal_id, 'linked_type', r.type,
                              'linked_state', r.state)
    FROM laslog.work_attributions a
    JOIN laslog.work_attribution_requests r ON r.request_id = a.accepted_request_id
    WHERE r.state <> 'ACCEPTED'
       OR (r.work_id, r.principal_id, r.type) <> (a.work_id, a.principal_id, a.type)

    UNION ALL
    SELECT p.work_id, p.principal_id, 'PENDING_WITH_CURRENT_CREDIT',
           jsonb_strip_nulls(jsonb_build_object('pending_request_id', p.request_id,
                              'pending_type', p.type, 'expires_at', p.expires_at,
                              'author_attribution_id', f.author_id,
                              'contributor_attribution_id', f.contributor_id))
    FROM pending p
    JOIN subject_facts f USING (work_id, principal_id)
    WHERE f.author_id IS NOT NULL OR f.contributor_id IS NOT NULL

    UNION ALL
    SELECT a.work_id, a.principal_id, 'PENDING_BOTH_CREDIT_TYPES',
           jsonb_build_object('pending_author_request_id', a.request_id, 'author_expires_at', a.expires_at,
                              'pending_contributor_request_id', c.request_id, 'contributor_expires_at', c.expires_at)
    FROM pending a
    JOIN pending c USING (work_id, principal_id)
    WHERE a.type = 'AUTHOR' AND c.type = 'CONTRIBUTOR'

    UNION ALL
    SELECT p.work_id, p.principal_id, 'PENDING_WITH_CREATOR_AUTHOR_GAP',
           jsonb_build_object('pending_request_id', p.request_id,
                              'pending_type', p.type, 'expires_at', p.expires_at)
    FROM pending p
    JOIN creator_author_gaps g USING (work_id, principal_id)

    UNION ALL
    SELECT g.work_id, g.principal_id, 'PROJECT_COEDIT_NO_CURRENT_MEMBERSHIP',
           jsonb_strip_nulls(jsonb_build_object(
               'is_creator', g.is_creator, 'author_attribution_id', g.author_id,
               'contributor_attribution_id', g.contributor_id,
               'membership_evidence', CASE WHEN ended.membership_id IS NULL THEN 'NO_RETAINED_MEMBERSHIP'
                                           ELSE 'ENDED_MEMBERSHIP' END,
               'ended_membership_id', ended.membership_id, 'membership_ended_at', ended.ended_at
           ))
    FROM project_membership_gaps g
    LEFT JOIN latest_ended_memberships ended USING (project_id, principal_id)
)
SELECT f.work_id, w.owner_type, COALESCE(w.owner_principal_id, w.project_id) AS owner_id,
       f.principal_id, f.finding, f.evidence
FROM findings f
JOIN laslog.works w USING (work_id)
ORDER BY f.work_id, f.principal_id, f.finding, f.evidence;

ROLLBACK;
