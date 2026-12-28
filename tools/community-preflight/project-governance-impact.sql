\set ON_ERROR_STOP on
\if :{?grant_project_id}
\else
\set grant_project_id ''
\endif
\if :{?grant_principal_id}
\else
\set grant_principal_id ''
\endif
\if :{?grant_role_id}
\else
\set grant_role_id ''
\endif
\if :{?grant_expires_at}
\else
\set grant_expires_at ''
\endif

BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL search_path = pg_catalog;
SET LOCAL TIME ZONE 'UTC';

WITH
snapshot AS (
    SELECT transaction_timestamp() AS at,
           NULLIF(:'grant_project_id', '')::uuid AS grant_project,
           NULLIF(:'grant_principal_id', '')::uuid AS grant_principal,
           NULLIF(:'grant_role_id', '')::uuid AS grant_role,
           NULLIF(NULLIF(:'grant_expires_at', ''), 'UNBOUNDED')::timestamptz AS grant_until,
           :'grant_expires_at' <> '' AS grant_term_supplied
),
-- ProjectRoleWriteRules: exact V50/V51/V54/V56 keys, not a prefix match.
capabilities(capability, ordinary, work_manager_read) AS (VALUES
    ('project.member.manage', false, false),
    ('project.role_assignment.manage', false, false),
    ('project.profile.update', false, false),
    ('project.work.create', true, false),
    ('project.work.edit', true, true),
    ('project.work.publish', true, true),
    ('project.work.archive', true, true),
    ('project.work.attribution.manage', true, true),
    ('project.work.draft.delete', true, true),
    ('project.announcement.manage', false, false),
    ('project.poll.manage', false, false)
),
-- Uppercase facets are read effects of legacy keys, not assignable keys.
facets AS (
    SELECT capability, capability AS facet FROM capabilities
    UNION ALL SELECT capability, 'WORK_MANAGER_READ' FROM capabilities WHERE work_manager_read
    UNION ALL VALUES ('project.announcement.manage', 'ANNOUNCEMENT_MANAGER_READ'),
                     ('project.poll.manage', 'POLL_DRAFT_READ')
),
projects AS (
    SELECT p.project_id, p.lifecycle, p.visibility, p.archive_reason,
           p.management_version, p.owner_set_version, p.deletion_executing,
           p.suspension_imposed AND (p.suspension_until IS NULL OR p.suspension_until > s.at) AS suspended,
           p.suspension_until,
           EXISTS (SELECT 1 FROM laslog.project_suppression_roots r WHERE r.project_id = p.project_id)
               OR EXISTS (SELECT 1 FROM laslog.project_deletion_tombstones t WHERE t.project_id = p.project_id) AS suppressed
    FROM laslog.projects p CROSS JOIN snapshot s
),
scopes AS (
    SELECT p.*, lifecycle = 'ACTIVE' AND NOT suspended AND NOT deletion_executing AND NOT suppressed AS mutable
    FROM projects p
),
roles AS (
    SELECT r.project_id, r.role_id, r.retired, r.administrator_assignable, r.revision,
           ARRAY(SELECT k.capability FROM laslog.project_role_capabilities k
                 JOIN capabilities c ON c.capability = k.capability AND c.ordinary
                 WHERE k.role_id = r.role_id ORDER BY k.capability) AS capability_keys,
           (SELECT count(*) FROM laslog.project_role_capabilities k WHERE k.role_id = r.role_id
                 AND NOT EXISTS (SELECT 1 FROM capabilities c WHERE c.ordinary AND c.capability = k.capability)) AS unknown_keys
    FROM laslog.project_roles r
),
terms AS (
    SELECT a.project_id, a.principal_id, a.assignment_id, NULL::uuid AS role_id,
           'ADMINISTRATOR'::text AS source, a.created_at, a.expires_at, a.ended_at, a.revision
    FROM laslog.project_administrator_assignments a
    UNION ALL
    SELECT a.project_id, a.principal_id, a.assignment_id, a.role_id,
           'ORDINARY_ROLE', a.created_at, a.expires_at, a.ended_at, a.revision
    FROM laslog.project_role_assignments a
),
assignments AS (
    SELECT t.*, CASE WHEN ended_at IS NOT NULL THEN 'ENDED'
                     WHEN expires_at <= s.at THEN 'EXPIRED' ELSE 'LIVE' END AS term_state,
           t.created_at > s.at AS created_after_snapshot,
           tstzrange(LEAST(t.created_at,t.expires_at,t.ended_at), LEAST(t.expires_at,t.ended_at), '[)') AS term_interval
    FROM terms t CROSS JOIN snapshot s
),
subject_projects AS (
    SELECT project_id, principal_id FROM assignments
    UNION SELECT project_id, principal_id FROM laslog.project_owners
    UNION SELECT grant_project, grant_principal FROM snapshot WHERE grant_project IS NOT NULL AND grant_principal IS NOT NULL
),
subjects AS (
    SELECT ids.principal_id, COALESCE(p.member, false) AS platform_member, COALESCE(p.suspended, false) AS platform_suspended,
           laslog.profile_is_suppressed(ids.principal_id) AS account_suppressed,
           laslog.people_ready(ids.principal_id) AS ready, COALESCE(a.active, false) AS platform_administrator
    FROM (SELECT DISTINCT principal_id FROM subject_projects) ids
    LEFT JOIN laslog.platform_profiles p USING (principal_id)
    LEFT JOIN laslog.platform_administrators a USING (principal_id)
),
relations AS (
    SELECT ids.project_id, u.*, m.membership_id, o.principal_id IS NOT NULL AS owner,
           u.platform_member AND NOT u.platform_suspended AND NOT u.account_suppressed AS locally_eligible,
           p.mutable, NOT p.suppressed AND (NOT p.suspended OR o.principal_id IS NOT NULL OR u.platform_administrator) AS manager_readable,
           p.mutable OR (u.platform_administrator AND NOT p.suppressed AND NOT p.deletion_executing) AS poll_draft_readable,
           EXISTS (SELECT 1 FROM assignments a WHERE a.project_id = ids.project_id AND a.principal_id = ids.principal_id
                   AND a.source = 'ADMINISTRATOR' AND a.term_state = 'LIVE') AS has_live_administrator_term
    FROM subject_projects ids JOIN subjects u USING (principal_id)
    LEFT JOIN scopes p USING (project_id)
    LEFT JOIN laslog.project_memberships m ON m.project_id = ids.project_id AND m.principal_id = ids.principal_id AND m.ended_at IS NULL
    LEFT JOIN laslog.project_owners o ON o.project_id = ids.project_id AND o.principal_id = ids.principal_id
),
assignment_facts AS (
    SELECT a.*, u.membership_id, u.locally_eligible, r.retired,
           a.role_id IS NOT NULL AND r.role_id IS NULL AS role_scope_mismatch,
           a.created_after_snapshot OR (a.ended_at < a.created_at) IS TRUE AS clock_order_review
    FROM assignments a JOIN relations u USING (project_id, principal_id)
    LEFT JOIN roles r USING (project_id, role_id)
),
admin_choices AS (
    SELECT p.project_id, c.capability, k.capability IS NOT NULL AS selected
    FROM scopes p CROSS JOIN capabilities c
    LEFT JOIN laslog.project_administrator_capabilities k ON k.project_id = p.project_id AND k.capability = c.capability
),
-- Relationship support is kept even on frozen projects to detect authority that would return
-- on restoration. Owner is a separate path in ProjectMapper; scoped assignments need membership.
source_keys AS (
    SELECT a.project_id, a.principal_id, a.assignment_id, a.role_id, a.source, a.expires_at, c.capability
    FROM assignment_facts a
    JOIN admin_choices c ON c.project_id = a.project_id AND c.selected
    WHERE a.source = 'ADMINISTRATOR' AND a.term_state = 'LIVE' AND a.locally_eligible AND a.membership_id IS NOT NULL
    UNION ALL
    SELECT a.project_id, a.principal_id, a.assignment_id, a.role_id, a.source, a.expires_at, k.capability
    FROM assignment_facts a JOIN roles r USING (project_id, role_id)
    CROSS JOIN LATERAL unnest(r.capability_keys) AS k(capability)
    WHERE NOT r.retired AND a.term_state = 'LIVE' AND a.locally_eligible AND a.membership_id IS NOT NULL
    UNION ALL
    SELECT r.project_id, r.principal_id, NULL, NULL, 'OWNER', NULL, c.capability
    FROM relations r CROSS JOIN capabilities c WHERE r.owner AND r.locally_eligible
),
source_facets AS (
    -- Distinct per assignment/facet: a single role can contribute multiple manager-read keys.
    SELECT k.project_id, k.principal_id, k.assignment_id, k.role_id, k.source, k.expires_at, f.facet,
           array_agg(k.capability ORDER BY k.capability) AS keys
    FROM source_keys k JOIN facets f USING (capability)
    GROUP BY k.project_id, k.principal_id, k.assignment_id, k.role_id, k.source, k.expires_at, f.facet
    UNION ALL
    SELECT a.project_id, a.principal_id, a.assignment_id, NULL, a.source, a.expires_at, 'PROJECT_MANAGEABLE_LIST', ARRAY[]::text[]
    FROM assignment_facts a
    WHERE a.source = 'ADMINISTRATOR' AND a.term_state = 'LIVE' AND a.locally_eligible AND a.membership_id IS NOT NULL
    UNION ALL
    SELECT r.project_id, r.principal_id, NULL, NULL, 'OWNER', NULL, 'PROJECT_MANAGEABLE_LIST', ARRAY[]::text[]
    FROM relations r WHERE r.owner AND r.locally_eligible
    UNION ALL
    SELECT r.project_id, r.principal_id, NULL, NULL, 'PLATFORM_READ', NULL, f.facet, ARRAY[]::text[]
    FROM relations r CROSS JOIN (VALUES ('PROJECT_MANAGEABLE_LIST'), ('WORK_MANAGER_READ'), ('POLL_DRAFT_READ')) f(facet)
    WHERE r.locally_eligible AND r.platform_administrator
),
source_evidence AS (
    SELECT f.*, jsonb_build_object('source', f.source, 'assignment_id', f.assignment_id,
           'role_id', f.role_id, 'expires_at', f.expires_at, 'keys', f.keys) AS proof,
           r.ready AND CASE
               WHEN f.facet IN ('WORK_MANAGER_READ', 'ANNOUNCEMENT_MANAGER_READ', 'PROJECT_MANAGEABLE_LIST') THEN r.manager_readable
               WHEN f.facet = 'POLL_DRAFT_READ' THEN r.poll_draft_readable
               ELSE r.mutable
           END AS at_scope
    FROM source_facets f JOIN relations r USING (project_id, principal_id)
),
baselines AS (
    SELECT project_id, principal_id, facet, bool_or(at_scope) AS at_scope,
           CASE WHEN NOT bool_or(expires_at IS NULL) THEN max(expires_at) END AS support_until,
           jsonb_agg(proof ORDER BY source, assignment_id) AS sources, count(*) AS source_count
    FROM source_evidence GROUP BY project_id, principal_id, facet
),
grant_candidate AS (
    SELECT s.grant_project AS project_id, s.grant_principal AS principal_id, s.grant_role AS role_id,
           s.grant_until, r.capability_keys, u.membership_id, u.owner, u.has_live_administrator_term,
           CASE
               WHEN num_nonnulls(s.grant_project, s.grant_principal, s.grant_role) < 3 OR NOT s.grant_term_supplied THEN 'INCOMPLETE_INPUT'
               WHEN p.project_id IS NULL OR r.role_id IS NULL THEN 'PROJECT_OR_ROLE_NOT_FOUND_IN_SCOPE'
               WHEN r.retired THEN 'ROLE_RETIRED'
               WHEN s.grant_until IS NOT NULL AND (NOT isfinite(s.grant_until) OR s.grant_until <= s.at) THEN 'INVALID_TERM'
               WHEN NOT p.mutable THEN 'PROJECT_NOT_MUTABLE'
               WHEN NOT u.locally_eligible OR u.membership_id IS NULL OR NOT u.ready THEN 'TARGET_NOT_LOCALLY_ELIGIBLE'
               WHEN EXISTS (SELECT 1 FROM assignments a WHERE a.project_id = p.project_id AND a.principal_id = u.principal_id
                   AND a.role_id = r.role_id AND a.term_state = 'LIVE') THEN 'ROLE_ALREADY_LIVE'
               WHEN EXISTS (SELECT 1 FROM assignments a WHERE a.project_id = p.project_id AND a.principal_id = u.principal_id
                   AND a.role_id = r.role_id AND a.term_interval &&
                       tstzrange(s.at, CASE WHEN s.grant_until IS NOT NULL THEN GREATEST(s.at, s.grant_until) END, '[)'))
                   THEN 'RECORDED_TERM_OVERLAP'
               ELSE 'LIVE_AUTHORIZATION_REQUIRED'
           END AS review,
           r.administrator_assignable AND NOT u.owner AND NOT u.has_live_administrator_term AS delegable_target_if_not_self
    FROM snapshot s LEFT JOIN scopes p ON p.project_id = s.grant_project
    LEFT JOIN roles r ON r.project_id = s.grant_project AND r.role_id = s.grant_role
    LEFT JOIN relations u ON u.project_id = s.grant_project AND u.principal_id = s.grant_principal
    WHERE num_nonnulls(s.grant_project, s.grant_principal, s.grant_role) > 0 OR s.grant_term_supplied
),
scenarios AS (
    SELECT a.project_id, a.principal_id, a.role_id, a.assignment_id, 'REMOVE_ASSIGNMENT'::text AS scenario,
           e.facet, NULL::text AS selection_key, false AS add_support, NULL::timestamptz AS add_until
    FROM assignment_facts a JOIN source_evidence e USING (project_id, principal_id, assignment_id, source)
    UNION ALL
    SELECT a.project_id, a.principal_id, NULL, a.assignment_id,
           CASE WHEN c.selected THEN 'DESELECT_ADMIN_CAPABILITY' ELSE 'SELECT_ADMIN_CAPABILITY' END,
           f.facet, c.capability, NOT c.selected AND a.locally_eligible AND a.membership_id IS NOT NULL, a.expires_at
    FROM assignment_facts a JOIN admin_choices c USING (project_id) JOIN facets f USING (capability)
    WHERE a.source = 'ADMINISTRATOR' AND a.term_state = 'LIVE'
    UNION ALL
    SELECT g.project_id, g.principal_id, g.role_id, NULL, 'GRANT_ORDINARY_ROLE', f.facet, NULL, true, g.grant_until
    FROM grant_candidate g JOIN facets f ON f.capability = ANY(g.capability_keys)
    WHERE g.review = 'LIVE_AUTHORIZATION_REQUIRED' GROUP BY g.project_id, g.principal_id, g.role_id, f.facet, g.grant_until
),
surviving_sources AS (
    SELECT s.project_id, s.principal_id, s.role_id, s.assignment_id, s.scenario, s.facet, s.selection_key,
           s.add_support, s.add_until, count(e.source) AS survivors,
           bool_or(e.expires_at IS NULL) FILTER (WHERE e.source IS NOT NULL) AS survivor_unbounded,
           max(e.expires_at) AS survivor_until,
           COALESCE(jsonb_agg(CASE WHEN s.scenario = 'DESELECT_ADMIN_CAPABILITY' AND e.assignment_id = s.assignment_id
                                  THEN e.proof || jsonb_build_object('keys', array_remove(e.keys, s.selection_key)) ELSE e.proof END
                              ORDER BY e.source, e.assignment_id) FILTER (WHERE e.source IS NOT NULL), '[]'::jsonb) AS remaining_sources
    FROM scenarios s LEFT JOIN source_evidence e ON e.project_id = s.project_id AND e.principal_id = s.principal_id AND e.facet = s.facet
        AND NOT (e.assignment_id IS NOT DISTINCT FROM s.assignment_id AND (
            s.scenario = 'REMOVE_ASSIGNMENT' OR (s.scenario = 'DESELECT_ADMIN_CAPABILITY' AND e.keys = ARRAY[s.selection_key])))
    GROUP BY s.project_id, s.principal_id, s.role_id, s.assignment_id, s.scenario, s.facet, s.selection_key, s.add_support, s.add_until
),
comparisons AS (
    SELECT s.*, b.sources AS before_sources, b.support_until AS before_until, b.source_count IS NOT NULL AS before_supported,
           COALESCE(b.at_scope, false) AS before_at_scope, s.survivors > 0 OR s.add_support AS after_supported,
           CASE WHEN NOT COALESCE(s.survivor_unbounded, false) AND NOT (s.add_support AND s.add_until IS NULL)
                THEN GREATEST(s.survivor_until, CASE WHEN s.add_support THEN s.add_until END) END AS after_until,
           (s.survivors > 0 AND b.at_scope) OR (s.add_support AND u.ready AND CASE
               WHEN s.facet IN ('WORK_MANAGER_READ', 'ANNOUNCEMENT_MANAGER_READ') THEN u.manager_readable
               ELSE u.mutable END) AS after_at_scope
    FROM surviving_sources s JOIN relations u USING (project_id, principal_id)
    LEFT JOIN baselines b USING (project_id, principal_id, facet)
),
-- The assignment ID in a retained successful receipt is exact; it does not identify the historical authorization path.
receipts AS (
    SELECT a.project_id, a.principal_id, a.role_id, a.assignment_id, o.operation_id, o.actor_id, o.accepted_at
    FROM assignments a JOIN laslog.project_operations o ON o.project_id = a.project_id AND o.target_id = a.assignment_id
      AND o.action = CASE a.source WHEN 'ADMINISTRATOR' THEN 'PROJECT_ADMINISTRATOR_APPOINTED' ELSE 'PROJECT_ROLE_ASSIGNED' END
      AND o.outcome = 'SUCCEEDED'
    CROSS JOIN snapshot s WHERE o.retain_until > s.at
),
report(record_kind, category, project_id, principal_id, role_id, assignment_id, facet, evidence) AS (
    SELECT 'EVIDENCE', 'SNAPSHOT', NULL::uuid, NULL::uuid, NULL::uuid, NULL::uuid, NULL::text,
           jsonb_build_object('as_of', at, 'isolation', current_setting('transaction_isolation'), 'read_only', current_setting('transaction_read_only'))
    FROM snapshot
    UNION ALL
    SELECT 'REVIEW', 'PROJECT_TYPE_UNDECIDED', p.project_id, NULL, NULL, NULL, NULL,
           jsonb_build_object('legacy_lifecycle', lifecycle, 'legacy_visibility', visibility, 'archive_reason', archive_reason,
               'active_suspension', suspended, 'suspension_until', suspension_until, 'deletion_executing', deletion_executing,
               'local_suppression_evidence', suppressed, 'management_version', management_version, 'owner_set_version', owner_set_version)
    FROM scopes p
    UNION ALL
    SELECT 'REVIEW', 'SUPPRESSED_PROJECT_ROW_PRESENT', project_id, NULL, NULL, NULL, NULL, '{}'::jsonb
    FROM scopes WHERE suppressed
    UNION ALL
    SELECT 'REVIEW', 'NO_STORED_OWNER', p.project_id, NULL, NULL, NULL, NULL,
           jsonb_build_object('legacy_lifecycle', p.lifecycle, 'archive_reason', p.archive_reason)
    FROM scopes p WHERE NOT EXISTS (SELECT 1 FROM laslog.project_owners o WHERE o.project_id = p.project_id)
    UNION ALL
    SELECT CASE WHEN u.membership_id IS NULL OR NOT u.locally_eligible THEN 'REVIEW' ELSE 'EVIDENCE' END,
           'OWNER_RELATIONSHIP', o.project_id, o.principal_id, NULL, NULL, NULL,
           jsonb_build_object('source', o.source, 'established_at', o.established_at, 'membership_id', u.membership_id,
               'locally_eligible', u.locally_eligible, 'platform_intervention_is_separate', u.platform_administrator)
    FROM laslog.project_owners o JOIN relations u USING (project_id, principal_id)
    UNION ALL
    SELECT 'REVIEW', 'PENDING_OWNER_CONSENSUS', o.project_id, o.candidate_id, NULL, NULL, NULL,
           jsonb_build_object('proposal_id', o.proposal_id, 'proposer_id', o.proposer_id, 'created_at', o.created_at,
               'proposal_owner_set_version', o.owner_set_version, 'current_owner_set_version', p.owner_set_version)
    FROM laslog.project_owner_proposals o JOIN scopes p USING (project_id) WHERE o.state = 'PENDING'
    UNION ALL
    SELECT 'REVIEW', 'ADMIN_CAPABILITY_SELECTION', c.project_id, NULL, NULL, NULL, c.capability,
           jsonb_build_object('legacy_selected', c.selected, 'legacy_scope', 'PROJECT_SHARED')
    FROM admin_choices c
    UNION ALL
    SELECT CASE WHEN r.unknown_keys > 0 THEN 'REVIEW' ELSE 'EVIDENCE' END, 'ORDINARY_ROLE_DEFINITION',
           r.project_id, NULL, r.role_id, NULL, NULL, jsonb_build_object('retired', r.retired,
               'administrator_assignable', r.administrator_assignable, 'keys', r.capability_keys, 'unknown_key_count', r.unknown_keys, 'revision', r.revision)
    FROM roles r
    UNION ALL
    SELECT CASE WHEN a.clock_order_review OR (a.term_state = 'LIVE' AND (a.role_scope_mismatch OR a.retired IS TRUE
                      OR a.membership_id IS NULL OR NOT a.locally_eligible)) THEN 'REVIEW' ELSE 'EVIDENCE' END,
           'ASSIGNMENT_TERM', a.project_id, a.principal_id, a.role_id, a.assignment_id, NULL,
           jsonb_build_object('source', a.source, 'term_state', a.term_state, 'created_at', a.created_at, 'expires_at', a.expires_at,
               'ended_at', a.ended_at, 'revision', a.revision, 'membership_id', a.membership_id, 'locally_eligible', a.locally_eligible,
               'role_retired', a.retired, 'role_scope_mismatch', a.role_scope_mismatch, 'clock_order_review', a.clock_order_review,
               'target_ready', u.ready, 'account_suppressed', u.account_suppressed, 'platform_suspended', u.platform_suspended,
               'platform_member', u.platform_member, 'target_protected_from_delegated_actor', u.owner OR u.has_live_administrator_term,
               'revoke_project_and_term_checks_pass', p.mutable AND a.term_state = 'LIVE' AND NOT a.role_scope_mismatch AND NOT COALESCE(a.retired, false))
    FROM assignment_facts a JOIN relations u USING (project_id, principal_id) JOIN scopes p USING (project_id)
    UNION ALL
    SELECT 'REVIEW', 'SAME_ASSIGNMENT_KEY_TERM_OVERLAP', a.project_id, a.principal_id, a.role_id, a.assignment_id, NULL,
           jsonb_build_object('source', a.source, 'other_assignment_id', b.assignment_id, 'interval', a.term_interval, 'other_interval', b.term_interval)
    FROM assignments a JOIN assignments b USING (project_id, principal_id, source)
    WHERE a.assignment_id < b.assignment_id AND a.role_id IS NOT DISTINCT FROM b.role_id AND a.term_interval && b.term_interval
    UNION ALL
    SELECT 'EVIDENCE', 'DELEGATED_ROLE_ACTOR', a.project_id, a.principal_id, NULL, a.assignment_id, 'project.role_assignment.manage',
           jsonb_build_object('scope_checks_pass', p.mutable AND a.locally_eligible AND a.membership_id IS NOT NULL AND u.ready,
               'is_owner', u.owner, 'membership_id', a.membership_id, 'expires_at', a.expires_at,
               'requires_active_administrator_assignable_role', true, 'excludes_self_owner_and_live_administrator_targets', true)
    FROM assignment_facts a JOIN admin_choices c USING (project_id) JOIN scopes p USING (project_id)
    JOIN relations u USING (project_id, principal_id)
    WHERE a.source = 'ADMINISTRATOR' AND a.term_state = 'LIVE' AND c.capability = 'project.role_assignment.manage' AND c.selected
    UNION ALL
    SELECT 'EVIDENCE', 'PLATFORM_REVIEW_AND_INTERVENTION_PATH', NULL, u.principal_id, NULL, NULL, NULL,
           jsonb_build_object('locally_eligible', u.locally_eligible, 'role_governance_ready', laslog.people_ready(u.principal_id),
               'ordinary_write_granted_by_platform_role', false)
    FROM laslog.platform_administrators a JOIN LATERAL (
        SELECT a.principal_id, p.member AND NOT p.suspended AND NOT laslog.profile_is_suppressed(a.principal_id) AS locally_eligible
        FROM laslog.platform_profiles p WHERE p.principal_id = a.principal_id
    ) u ON true WHERE a.active
    UNION ALL
    SELECT 'EVIDENCE', 'ASSIGNMENT_GRANT_RECEIPT', project_id, principal_id, role_id, assignment_id, NULL,
           jsonb_build_object('operation_id', operation_id, 'actor_id', actor_id, 'accepted_at', accepted_at)
    FROM receipts
    UNION ALL
    SELECT 'REVIEW', 'GRANT_PROVENANCE_NOT_RECONSTRUCTIBLE', a.project_id, a.principal_id, a.role_id, a.assignment_id, NULL,
           jsonb_build_object('retained_exact_grant_receipt', EXISTS (SELECT 1 FROM receipts r WHERE r.project_id = a.project_id
               AND r.assignment_id = a.assignment_id AND r.role_id IS NOT DISTINCT FROM a.role_id), 'historical_delegation_source_proven', false)
    FROM assignments a WHERE a.term_state = 'LIVE'
    UNION ALL
    SELECT 'EVIDENCE', CASE WHEN source_count > 1 THEN 'OVERLAPPING_CAPABILITY_SUPPORT' ELSE 'CAPABILITY_BASELINE' END,
           project_id, principal_id, NULL, NULL, facet, jsonb_build_object('at_project_scope', at_scope, 'support_until', support_until, 'sources', sources)
    FROM baselines
    UNION ALL
    SELECT 'REVIEW', 'PROPOSED_ORDINARY_GRANT', project_id, principal_id, role_id, NULL, NULL,
           jsonb_build_object('legacy_grant_checks', review, 'proposed_expires_at', grant_until, 'membership_id', membership_id,
               'delegable_target_if_not_self', delegable_target_if_not_self, 'keys', capability_keys)
    FROM grant_candidate
    UNION ALL
    SELECT 'REVIEW', scenario, project_id, principal_id, role_id, assignment_id, facet,
           jsonb_build_object('selection_key', selection_key, 'effect', CASE
                   WHEN before_at_scope AND NOT after_at_scope THEN 'SCOPE_LOSS'
                   WHEN NOT before_at_scope AND after_at_scope THEN 'SCOPE_GAIN'
                   WHEN before_supported AND NOT after_supported THEN 'DORMANT_SUPPORT_LOSS'
                   WHEN NOT before_supported AND after_supported THEN 'DORMANT_SUPPORT_GAIN'
                   WHEN before_until IS DISTINCT FROM after_until THEN CASE
                       WHEN after_until IS NOT NULL AND (before_until IS NULL OR after_until < before_until) THEN 'SHORTER_SUPPORT'
                       ELSE 'LONGER_SUPPORT' END
                   ELSE 'NO_NET_SCOPE_OR_TERM_CHANGE' END,
               'before_at_project_scope', before_at_scope, 'after_at_project_scope', after_at_scope,
               'before_support_until', before_until, 'after_support_until', after_until,
               'before_sources', COALESCE(before_sources, '[]'::jsonb), 'remaining_sources', remaining_sources,
               'adds_support', add_support, 'added_support_until', CASE WHEN add_support THEN add_until END)
    FROM comparisons
)
SELECT record_kind, category, project_id, principal_id, role_id, assignment_id, facet, evidence
FROM report
ORDER BY (category <> 'SNAPSHOT'), project_id NULLS FIRST, principal_id NULLS FIRST, category,
         role_id, assignment_id, facet, evidence;

COMMIT;
