# V9 work credit migration preflight

[中文](../zh-CN/operations/work-credit-impact.md) · [V9 delivery and migration gates](../../specs/community-delivery.md) · [Current work contract (Chinese)](../../specs/zh-CN/collaboration/work-management.md)

## Run on an offline copy

Use the isolated, restored LASLOG **business** database at the current **pre-V9** schema. Finish the recovery runbook's suppression and retention checks before reviewing the copy, then keep application writers and workers stopped. Do not point the report at production, the ledger, or SSO. The script needs the V51 work and attribution tables, the V50 membership history, and the current local subject predicates (`profile_is_suppressed` from V71 and `people_ready` from V79). Do not substitute a V51-only schema or upgrade a live database for this report.

From the repository root, use a PostgreSQL service entry that you have verified points to the isolated copy, with a read-only account that can read the referenced data and evaluate those predicates:

```bash
psql -X -v ON_ERROR_STOP=1 -d 'service=laslog-restored-review' -f tools/community-preflight/work-credit-impact.sql
```

The first result gives the UTC time used to evaluate deadlines and confirms `repeatable read` and `on` (read-only). The second is sorted by work, subject, and finding; `owner_id` is a principal UUID for `PERSONAL` and a project UUID for `PROJECT`. A work–subject pair can have several findings. The transaction ends with `ROLLBACK`. A successful empty result means no findings for the retained data at that time; an error is not an empty result. Rerunning later can change which invitations are still live, even on the same copy. Restrict access to the output: it contains identifiers, relation states and timestamps, not titles, content, profile values, credentials, or invitation secrets.

## Review the findings

| Finding | Evidence and what to review |
| --- | --- |
| `CREATOR_AUTHOR_MISSING` | The immutable recorded creator has no current `AUTHOR` row. Evidence includes local subject status, any current `CONTRIBUTOR` ID, and the latest retained `ACCEPTED` or `REJECTED` author response, if any. An old acceptance with no current row does not tell you why it is absent or authorize recreating it. No retained response does not prove no prior decision. |
| `CREATOR_IDENTITY_REVIEW` | The creator is suppressed, has no local principal or profile, is suspended or not initialized, or differs from the owner of a personal work. Review the original creator; do not substitute the personal owner, a project owner, or another credited person. `LOCALLY_READY` is not a live authorization or consent decision. |
| `DUAL_CURRENT_CREDIT` | The same subject has both current `AUTHOR` and `CONTRIBUTOR` rows on the same work. Both attribution IDs and their linked request IDs are retained separately. This is legal in V51; do not pick one or silently merge them. |
| `CURRENT_CREDIT_CONSENT_MISMATCH` | The request linked from an existing credit does not show acceptance for the same work, subject and type. Review the linked record; do not infer consent from the current credit alone or attach another person's request. |
| `PENDING_WITH_CURRENT_CREDIT` | An effective pending request shares a work and target with one or both current credits. Compare `pending_type` with the attribution type(s) identified in the evidence to distinguish a same-type duplicate from an overlap across types. A pending invitation is not a credit. |
| `PENDING_BOTH_CREDIT_TYPES` | Both invitation types are still pending for the same work and target. Review each request and its original deadline independently; neither resolves the other. |
| `PENDING_WITH_CREATOR_AUTHOR_GAP` | The creator has no current author credit and has an effective pending invitation. An `AUTHOR` invitation would compete directly with a backfill; a `CONTRIBUTOR` invitation could later produce a dual credit. Neither is prior consent for automatic author credit. |
| `PROJECT_COEDIT_NO_CURRENT_MEMBERSHIP` | The recorded creator or a currently credited subject has no open membership in that work's project. The latest ended membership, if retained, distinguishes a documented end from no retained membership; neither proves why they left or that they never joined. `is_creator` and the separate credit IDs distinguish creators, authors and contributor-only subjects. Invite-only subjects are not included. |

Only rows in `work_attributions` count as current credits. An effective pending invitation has stored state `PENDING` and `expires_at` strictly after the report time. A request at its deadline is not pending, even if the expiry worker has not run. Ended or expired requests are not reactivated. Under the current contract only the exact target may accept or reject for that credit type; a manager's power to cancel a request or remove a credit is not permission to respond as that target. The preflight does not accept, reject, cancel, extend, replace or invent any request.

## What this report does not decide

The report covers all works still in the restored tables, including archived or frozen works, and does not decide which works or people a future migration may change. Before V94, ordinary project work editing used project-scoped `project.work.edit` grants and resource checks. After the [fixed-policy cutover](../../specs/fixed-project-policy.md), the scoped management and author-consent rules are checked on the exact work. Leaving closes the membership and ends project role and administrator assignments without deleting the work credit. The report does not replay live SSO, role and resource authorization, or prove that anyone can edit. An open membership is not proof of edit authority; historical credit remains attribution only, and contributors do not automatically become editors. Regression testing must still cover losing membership after cutover, rejoining, and non-members who can respond to their own requests under the current contract without gaining content access.

Resolve each finding by work and subject against the original credit and consent records and an expressly approved migration rule before changing data. The report neither runs a migration nor establishes production recovery, migration safety or release readiness.

## V103 cutover

Use the same **verified full candidate bundle** as for the [offline staged upgrade](project-governance-impact.md#packaged-offline-upgrade-from-rc4-v88). After reviewing and applying V94, keep writers fenced and hold at V102 to run this report before authorizing the last hop. The report also accepts V94–V101 for review, but not for applying V103. Run from the extracted bundle with `PGSERVICEFILE` pointing to the private review service file and a service with only necessary read access, including `public.flyway_schema_history`:

```sh
python3 -B deploy/laslog.py verify
psql -X -w -v ON_ERROR_STOP=1 --csv -d 'service=laslog-restored-review' \
  -f tools/community-preflight/work-credit-v103.sql
```

Stop if either command exits nonzero; missing or partial output is not a clean report. Unlike the earlier V9 report, the V103 report distinguishes the V94 reconsent exception. A valid reconsent for the exact current author and revision is preserved. No creator credits are backfilled, including creators absent from the report.

Unresolved current credits, mismatched consent and overlapping active invitations block cutover. These are attribution blockers, not V94 policy conflicts; no approval digest, case reference or automatic mapping clears them. Review each exact record using existing authorized commands; do not select a role, discard old evidence or act for a recipient. An `EXPIRED_SLOT_COLLISION` means an expired invitation still occupies a stored `PENDING` slot. Use the normal audited RC4 expiration path **before the V88→V93 hop**, on a fenced compatible copy or before taking the final backup. If detected at V102, leave the target fenced and follow the paired V88 restore procedure; there is no V102 maintenance application. The last hop reruns this report and rechecks conflicts under locks; it does not change deadlines or fabricate expiry events.

A failed final hop leaves V102 and its constraints and facts intact. After successful activation, do not run the older writer against the new constraints or reverse SQL over new creator credits. Prefer a reviewed forward fix, or follow the [paired V88 restore procedure](project-governance-impact.md#packaged-offline-upgrade-from-rc4-v88) after accounting for later writes and evidence, preserving the latest independent ledger. Neither preflight grants production approval.
