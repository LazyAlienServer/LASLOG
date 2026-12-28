-- Run on the stopped business database. The platform authority gate precedes project/work locks.
SELECT singleton FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
LOCK TABLE laslog.platform_principals, laslog.platform_profiles, laslog.profile_contacts,
    laslog.profile_handle_claims, laslog.project_trusted_deleted_subjects,
    laslog.personal_work_suppression_roots, laslog.projects, laslog.project_memberships, laslog.project_owners,
    laslog.project_administrator_assignments, laslog.project_administrator_capabilities,
    laslog.project_roles, laslog.project_role_capabilities, laslog.project_role_assignments,
    laslog.project_changes, laslog.works, laslog.work_attribution_requests,
    laslog.work_attributions IN SHARE ROW EXCLUSIVE MODE;
SET LOCAL TIME ZONE 'UTC';

CREATE TEMPORARY VIEW fixed_project_policy_snapshot AS
-- BEGIN FIXED PROJECT POLICY REVIEW QUERY
WITH
review_time AS (SELECT statement_timestamp() AS at),
admin_terms AS (
    SELECT a.assignment_id, a.project_id, a.principal_id, a.created_at, a.expires_at, a.ended_at,
           a.revision, m.membership_id, f.member AS platform_member, f.suspended,
           laslog.profile_is_suppressed(a.principal_id) AS suppressed, laslog.people_ready(a.principal_id) AS ready,
           a.ended_at IS NULL AND (a.expires_at IS NULL OR a.expires_at > t.at) AS live,
           EXISTS (SELECT 1 FROM laslog.project_owners o WHERE o.project_id=a.project_id AND o.principal_id=a.principal_id) AS owner,
           ARRAY(SELECT c.capability FROM laslog.project_administrator_capabilities c
                 WHERE c.project_id=a.project_id ORDER BY c.capability) AS old_selection,
           ARRAY(SELECT h.event_id FROM laslog.project_changes h WHERE h.project_id=a.project_id
                 AND h.target_id=a.assignment_id ORDER BY h.event_id) AS history
    FROM laslog.project_administrator_assignments a CROSS JOIN review_time t
    LEFT JOIN laslog.project_memberships m ON m.project_id=a.project_id AND m.principal_id=a.principal_id AND m.ended_at IS NULL
    LEFT JOIN laslog.platform_profiles f ON f.principal_id=a.principal_id
),
ordinary_terms AS (
    SELECT a.assignment_id, a.project_id, a.principal_id, a.role_id, a.created_at, a.expires_at, a.ended_at,
           a.revision, r.revision AS role_revision, r.retired,
           a.ended_at IS NULL AND (a.expires_at IS NULL OR a.expires_at > t.at) AS live,
           ARRAY(SELECT c.capability FROM laslog.project_role_capabilities c WHERE c.role_id=r.role_id ORDER BY c.capability) AS old_selection,
           ARRAY(SELECT h.event_id FROM laslog.project_changes h WHERE h.project_id=a.project_id
                 AND h.target_id=a.assignment_id ORDER BY h.event_id) AS history
    FROM laslog.project_role_assignments a JOIN laslog.project_roles r USING (role_id, project_id)
    CROSS JOIN review_time t
),
old_sources AS (
    SELECT a.project_id, a.principal_id, a.expires_at, unnest(a.old_selection) AS capability
    FROM admin_terms a WHERE a.live AND a.membership_id IS NOT NULL
    UNION ALL
    SELECT a.project_id, a.principal_id, a.expires_at, 'project.business_status.manage'
    FROM admin_terms a JOIN laslog.projects p USING(project_id)
    WHERE a.live AND a.membership_id IS NOT NULL AND p.project_type IS NOT NULL
    UNION ALL
    SELECT a.project_id, a.principal_id, a.expires_at, unnest(a.old_selection) AS capability
    FROM ordinary_terms a WHERE a.live AND NOT a.retired
      AND EXISTS (SELECT 1 FROM laslog.project_memberships m WHERE m.project_id=a.project_id AND m.principal_id=a.principal_id AND m.ended_at IS NULL)
),
old_unions AS (
    SELECT project_id, principal_id, capability, CASE WHEN bool_or(expires_at IS NULL) THEN NULL ELSE max(expires_at) END AS support_until
    FROM old_sources GROUP BY project_id, principal_id, capability
),
fixed_admin AS (
    SELECT a.assignment_id, a.project_id, a.principal_id, a.expires_at,
           COALESCE(a.membership_id IS NOT NULL AND a.platform_member AND NOT a.suspended AND NOT a.suppressed AND a.ready, false) AS locally_eligible,
           ARRAY(SELECT fixed.capability FROM unnest(ARRAY[
                'project.member.manage','project.profile.update',
                'project.announcement.manage','project.poll.manage','project.daily_audit.read',
                'project.work.create','project.work.edit','project.work.publish','project.work.archive',
                'project.work.attribution.manage','project.work.draft.delete']) AS fixed(capability)
                WHERE NOT EXISTS (SELECT 1 FROM old_unions u WHERE u.project_id=a.project_id
                    AND u.principal_id=a.principal_id AND u.capability=fixed.capability)
                ORDER BY fixed.capability) AS new_support
    FROM admin_terms a
    WHERE a.live AND NOT a.owner
),
credit AS (
    SELECT a.attribution_id, a.work_id, a.principal_id, a.type, a.revision, a.accepted_at, a.accepted_request_id,
           COALESCE(r.state='ACCEPTED' AND r.work_id=a.work_id AND r.type=a.type AND r.principal_id=a.principal_id,false) AS confirmed,
           r.revision AS request_revision
    FROM laslog.work_attributions a LEFT JOIN laslog.work_attribution_requests r ON r.request_id=a.accepted_request_id
),
pending AS (
    SELECT r.request_id,r.work_id,r.principal_id,r.type,r.revision,r.created_at,r.expires_at,r.initiator_id
    FROM laslog.work_attribution_requests r CROSS JOIN review_time t WHERE r.state='PENDING' AND r.expires_at>t.at
),
blockers AS (
    SELECT 'UNRESOLVED_ORDINARY_GRANT' AS finding, a.assignment_id AS id FROM ordinary_terms a
    WHERE a.live AND NOT a.retired AND cardinality(a.old_selection)>0
    UNION ALL SELECT 'CREDIT_CONSENT_MISMATCH', a.attribution_id FROM credit a WHERE NOT a.confirmed
    UNION ALL SELECT 'DUAL_CREDIT', a.work_id FROM credit a GROUP BY a.work_id,a.principal_id HAVING count(*)>1
    UNION ALL SELECT 'PARALLEL_CREDIT_REQUESTS', a.work_id FROM pending a GROUP BY a.work_id,a.principal_id HAVING count(*)>1
    UNION ALL SELECT 'PENDING_OVERLAPS_CURRENT_CREDIT', r.request_id FROM pending r
       WHERE EXISTS (SELECT 1 FROM credit a WHERE a.work_id=r.work_id AND a.principal_id=r.principal_id)
),
snapshot AS (
    SELECT jsonb_build_object(
        'policy',94,
        'projects',(SELECT COALESCE(jsonb_agg(jsonb_build_array(p.project_id,p.management_version,p.owner_set_version,
              p.lifecycle,p.visibility,p.visitor_admission,p.suspension_imposed,p.suspension_until,p.deletion_executing,p.project_type,p.business_status)
              ORDER BY p.project_id),'[]') FROM laslog.projects p),
        'projectOwners',(SELECT COALESCE(jsonb_agg(jsonb_build_array(o.project_id,o.principal_id,o.established_at,o.source)
              ORDER BY o.project_id,o.principal_id),'[]') FROM laslog.project_owners o),
        'currentMembers',(SELECT COALESCE(jsonb_agg(jsonb_build_array(m.project_id,m.principal_id,m.membership_id,m.joined_at,
              f.member,f.suspended,laslog.profile_is_suppressed(m.principal_id),laslog.people_ready(m.principal_id))
              ORDER BY m.project_id,m.principal_id),'[]') FROM laslog.project_memberships m JOIN laslog.platform_profiles f USING (principal_id) WHERE m.ended_at IS NULL),
        'administratorTerms',(SELECT COALESCE(jsonb_agg(to_jsonb(a) ORDER BY a.assignment_id),'[]') FROM admin_terms a),
        'ordinaryTerms',(SELECT COALESCE(jsonb_agg(to_jsonb(a) ORDER BY a.assignment_id),'[]') FROM ordinary_terms a),
        'oldPermissionUnion',(SELECT COALESCE(jsonb_agg(to_jsonb(u) ORDER BY u.project_id,u.principal_id,u.capability),'[]') FROM old_unions u),
        'fixedAdministratorImpact',(SELECT COALESCE(jsonb_agg(to_jsonb(a) ORDER BY a.assignment_id),'[]') FROM fixed_admin a),
        'works',(SELECT COALESCE(jsonb_agg(jsonb_build_array(w.work_id,w.owner_type,w.owner_principal_id,w.project_id,
              w.created_by_principal_id,w.state,w.version,w.files_version) ORDER BY w.work_id),'[]') FROM laslog.works w),
        'currentProjectWorkCreators',(SELECT COALESCE(jsonb_agg(jsonb_build_array(w.work_id,w.project_id,
              w.created_by_principal_id,w.version,m.membership_id) ORDER BY w.work_id),'[]')
              FROM laslog.works w JOIN laslog.project_memberships m ON m.project_id=w.project_id
              AND m.principal_id=w.created_by_principal_id AND m.ended_at IS NULL WHERE w.owner_type='PROJECT'),
        'historicalCreditRetainedWithoutCoedit',(SELECT COALESCE(jsonb_agg(to_jsonb(a) ORDER BY a.attribution_id),'[]') FROM credit a),
        'pendingCredit',(SELECT COALESCE(jsonb_agg(to_jsonb(r) ORDER BY r.request_id),'[]') FROM pending r),
        'blockers',(SELECT COALESCE(jsonb_agg(to_jsonb(b) ORDER BY b.finding,b.id),'[]') FROM blockers b)
    ) AS evidence
)
SELECT evidence, encode(sha256(convert_to(evidence::text,'UTF8')),'hex') AS digest,
       jsonb_array_length(evidence->'projects')=0 AND jsonb_array_length(evidence->'works')=0 AS clean,
       jsonb_array_length(evidence->'blockers') AS blocker_count
FROM snapshot
-- END FIXED PROJECT POLICY REVIEW QUERY
;

CREATE TABLE laslog.fixed_project_policy_activation (
    singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    activated_at timestamptz NOT NULL,
    database_actor name NOT NULL,
    review_reference text,
    review_digest varchar(64) NOT NULL,
    reviewed_project_count integer NOT NULL,
    reviewed_appointment_count integer NOT NULL
);
CREATE TRIGGER fixed_project_policy_activation_append_only BEFORE UPDATE OR DELETE ON laslog.fixed_project_policy_activation
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();

DO $$
DECLARE
    snapshot record;
    approved text := current_setting('laslog.fixed_policy_review_digest', true);
    reference text := nullif(btrim(current_setting('laslog.fixed_policy_review_reference', true)), '');
BEGIN
    SELECT * INTO STRICT snapshot FROM fixed_project_policy_snapshot;
    IF snapshot.blocker_count <> 0 THEN
        RAISE EXCEPTION 'V94 fixed project policy blocked by unresolved legacy grants or credit; run the isolated pre-cutover review';
    END IF;
    IF NOT snapshot.clean AND (approved IS DISTINCT FROM snapshot.digest OR reference IS NULL OR length(reference)>128) THEN
        RAISE EXCEPTION 'V94 fixed project policy requires the approved current evidence digest and review reference';
    END IF;
    INSERT INTO laslog.fixed_project_policy_activation(activated_at,database_actor,review_reference,review_digest,
        reviewed_project_count,reviewed_appointment_count)
    VALUES (statement_timestamp(),session_user,CASE WHEN snapshot.clean THEN NULL ELSE reference END,snapshot.digest,
        jsonb_array_length(snapshot.evidence->'projects'),jsonb_array_length(snapshot.evidence->'administratorTerms'));
END $$;
DROP VIEW fixed_project_policy_snapshot;

-- An accepted historical credit is not consent to edit. The invitation and response must both
-- have used the new disclosure contract before an AUTHOR relation can support edit authority.
ALTER TABLE laslog.work_attribution_requests
    ADD COLUMN author_edit_basis text,
    ADD COLUMN author_edit_for uuid,
    ADD COLUMN author_edit_for_revision bigint,
    ADD CONSTRAINT work_author_edit_disclosure CHECK (
        (author_edit_basis IS NULL OR type='AUTHOR') AND
        ((author_edit_for IS NULL AND author_edit_for_revision IS NULL) OR
         (author_edit_basis IS NOT NULL AND author_edit_for IS NOT NULL AND author_edit_for_revision IS NOT NULL)));
-- Retain a minimal affirmative consent reference for as long as this credit exists.
-- It does not replace or alter the original accepted_request_id or its retention rule.
ALTER TABLE laslog.work_attributions
    ADD COLUMN author_edit_request_id uuid,
    ADD COLUMN author_edit_membership_id uuid,
    ADD CONSTRAINT work_author_edit_confirmation CHECK (
        (author_edit_request_id IS NULL AND author_edit_membership_id IS NULL) OR
        (type='AUTHOR' AND author_edit_request_id IS NOT NULL AND author_edit_membership_id IS NOT NULL));
