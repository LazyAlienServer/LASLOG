# V6 project governance migration preflight

[简体中文](../zh-CN/operations/project-governance-impact.md) · [Project governance contract](../../specs/zh-CN/collaboration/project-management.md) · [Community delivery gates](../../specs/zh-CN/engineering/community-delivery.md)

Run this report on an **isolated, offline restored copy**, after checking the backup/schema version and reconciling the independent deletion/suppression ledger through the existing recovery procedure. Do not connect it to production, a live replica, or an application database that is accepting traffic. Do not run Flyway, recovery, or any writes as part of this report. It reads the existing project governance model (V50, V51 work capabilities, V54 announcements, V56 polls, and later term/readiness guards through the V89 development baseline). Use an account with only the necessary read/execute privileges on the copy. From the repository root:

```sh
psql -X -v ON_ERROR_STOP=1 --csv -d 'service=laslog_project_restore' \
  -f tools/community-preflight/project-governance-impact.sql
```

`laslog_project_restore` is an operator-configured service pointing to the offline copy. Keep output in restricted storage: UUIDs and authority history are still sensitive. The report emits neither titles/body text, role names, reasons, contact values, SSO identities, tokens, nor credentials. A successful run emits a `SNAPSHOT` row even on an empty database. The UTC `as_of` is the single term-evaluation instant in a `REPEATABLE READ READ ONLY` transaction. A nonzero exit means the run is incomplete; do not treat partial or missing output as a clean result. Snapshot time is the report time, not the time the backup was taken.

This inventory describes the **pre-V92 source model**. Run it on a restored pre-V92 snapshot to review legacy input. V92 itself leaves all prior projects explicitly unclassified, and does not classify projects or convert roles. In the application, the current project owner separately inspects and acknowledges the administrator-term impact before a legacy project becomes typed. The old inventory cannot verify that live decision or serve as its approval. See the [project type and business status contract](../../specs/project-business-state.md).

## Packaged offline upgrade from RC4 V88

This opt-in procedure is for the **V105 candidate bundle**, not the published RC4 V88 ZIP. Verify the full ZIP against its independently obtained checksum and run `python3 -B deploy/laslog.py verify` in a clean extraction. Use the original non-root Linux deployment account, Python 3.11+, Java 21 and stock PostgreSQL/`psql` 18.4. No host Flyway, Compose, Spring application, SSO calls or background workers are used by the upgrade command.

**Rehearse all four hops first on an isolated restore.** Use a paired business backup and complete private file volume, and independently verify and reconcile the latest deletion ledger as described in the [recovery guide](../zh-CN/operations/recovery.md). Before the first hop, resolve known legacy governance and credit blockers with the authorized RC4 workflows. In particular, let normal audited expiry clear duplicate stored `PENDING` slots on the fenced RC4-compatible copy or before taking the final upgrade backup. V94's live-only review can miss expired duplicates, which V103 rejects. Do not edit invitation rows or fabricate expiry events. Rehearsal evidence is not approval of the final database.

Close ingress, stop all old application processes and other writers, fence their reconnections to both databases and run one upgrade operator at a time. Keep matching backups and independent ledger evidence. Use dedicated business and ledger service entries with exact private password files, the original ledger UUID and the matching private volume. The tool requires an official Flyway prefix and a format-3 ledger whose current head equals the business replay checkpoint. It never updates the ledger or replays suppression.

Choose **one** command setup. For a managed site, first prepare a new upgrade root with the [bundled `migrate` workflow](independent-browser-sessions.md#staging-an-upgrade-of-an-existing-website). From that root:

```sh
managed="$PWD"
cd release
upgrade() { "$managed/upgrade-stage" "$@"; }
```

For a manual site, from the extracted bundle set `PSQL` to the canonical absolute path to `psql`, `SERVICE_FILE` to the private service file, `LEDGER_ID` to the independently witnessed UUID, and `STORAGE` to the canonical absolute path to the private volume:

```sh
upgrade() {
  python3 -B deploy/laslog.py upgrade-stage --psql "$PSQL" --service-file "$SERVICE_FILE" \
    --ledger-id "$LEDGER_ID" --storage "$STORAGE" "$@"
}
```

From the extracted release root, use the following four **separate** operations. Do not proceed unless the command succeeded and printed the expected `UPGRADE_STAGE_OK` hop.

1. `upgrade --target 93` applies V89–V93, only from V88.
2. At V93, follow the [V94 review below](#v94-cutover-review) for this target. If there are no projects or works and no blockers, run `upgrade --target 94`. Otherwise, after exact approval, run `upgrade --target 94 --approval-stdin < "$APPROVAL_FILE"` with the restricted JSON described below. Check the V94 activation record before proceeding.
3. `upgrade --target 102` applies V95–V102, only from V94. **Hold at V102.** Run and review the [separate V103 attribution report](work-credit-impact.md#v103-cutover). Missing, partial or nonempty findings are not a pass.
4. `upgrade --target 105` is allowed only from V102. It reruns the verified V103 report fail-closed and then applies V103–V105. V103 rechecks its rules under database locks. There is no V103-only command or approval override.

Each hop is one PostgreSQL transaction over the shipped Flyway migrations. On failure or interruption, keep the target fenced and check the actual history and preserved evidence before retrying. If blockers are discovered after V88, there is no intermediate maintenance application to start. For supported rollback, restore the **paired pre-upgrade V88 business database and volume** to a separate isolated target with the matching RC4 application; keep and verify the latest independent ledger, never overwrite it with the older backup, and reconcile suppression before any use. Resolve blockers there with authorized workflows, then rehearse and approve again. Do not run reverse SQL, change history, run `repair` or `baseline`, or point the old writer at the partly upgraded schema.

After a verified V105, follow the [runbook's switch and acceptance checks](../zh-CN/operations/runbook.md#升级已有站点) while ingress remains closed. Managed `start` rejects an existing database before V105; fresh installs and restarts of a V105 site do not need the offline command. This procedure does not authorize production deployment.

## V94 cutover review

V93 adds Minecraft profile activity independently of the V94 fixed-policy gate. Use matched database and private-file-store backups for the later changes, including private project media. V105 itself neither purges nor backfills data: if a purge is blocked by an unregistered owner, keep it blocked until a reviewed forward fix.

Use the same isolated restore rules. Bring the V88 copy to V93 with the [packaged offline command](#packaged-offline-upgrade-from-rc4-v88). A restored V92 copy is also a supported *review* baseline, not a source for applying V94. Verify the **full candidate ZIP** and stop application writers. With stock `psql` 18.4 on `PATH`, `PGSERVICEFILE` set to the private offline review service file, and a read-only service that can read the necessary tables (including `public.flyway_schema_history`) and execute the review functions, run:

```sh
python3 -B tools/community-preflight/fixed-project-policy-review.py --service laslog_project_restore
```

The helper verifies the extracted bundle before connecting and reads the exact review query from its core JAR's V94 migration. It does not apply migrations or decide approvals. A successful run yields one CSV row with `evidence`, `digest`, `clean` and `blocker_count`; treat a nonzero exit or partial output as no review. `clean` means there are no projects or works, not that a nonempty snapshot is approved. The restricted evidence binds project/owner-set and work revisions, current membership IDs, exact appointment IDs/revisions/expiry, retained audit references, the legacy capability union and fixed-policy impact, and exact historical/pending credit state. UUIDs are review-only; no identity handles, SSO attributes, content or audit reasons are exported.

1. Reconcile every affected project and appointment with the responsible owner(s) and release authority. Review dormant as well as live benefits, invitations, existing work creator authority and which scopes change. Record explicit authorization of **this digest** and the reviewed decisions in the restricted change record; retain the evidence under the applicable audit policy. No missing authority, assumed consent, wildcard approval, guessed credit, or renewal of a historical term.
2. A nonzero `blocker_count` cannot be approved. Resolve live ordinary grants by the existing authorized, audited pre-V94 revocation/retirement path, not direct SQL or deletion of receipts. Reconcile incompatible credit overlaps/provenance through the current authorized credit workflow; reject migration if provenance is unknown. Preserve valid historic AUTHOR credit without giving it edit rights. Take a new snapshot after any change. If the release cannot prove the approved facts, leave it on the prior version.
3. For nonempty evidence, provide the exact approved digest and restricted case reference through `--approval-stdin` only. The protected approval JSON has two fields: `{"digest":"<64 lowercase hex characters>","case":"<exact restricted case ID>"}`. Use a case ID of 1–128 ASCII characters, starting with a letter or digit and containing only letters, digits, `.`, `_`, `:`, `/` and `-`. Do not put either value in command arguments, configuration overrides, environment or shared logs. Snapshot recalculation, rejection and activation are in one transaction. Missing approval, a different revision, crossed expiry, membership change or new blocker aborts V94 unchanged. Resnapshot and reapprove rather than retrying a stale digest. An empty project/work dataset needs no case.
4. Confirm the successful Flyway V94 entry and `laslog.fixed_project_policy_activation` digest, case, role, timestamp and counts match the reviewed record. No connection options persist after the command. Keep historical receipts and the separately retained restricted record; the activation entry holds no per-person review payload. Verify ordinary, administrator, owner and platform boundaries before opening traffic. This does not authorize deployment.

V94 policy conflicts and [V103 unresolved work credit](work-credit-impact.md#v103-cutover) are separate blockers at different stages. V94 evidence or a V94 approval case does not clear V103. Neither review maps a role or credit automatically.

## Reconcile by project, principal and capability

- `PROJECT_TYPE_UNDECIDED` covers every stored project, including archives. `ACTIVE`/`ARCHIVED`, visibility, suspension and deletion are old facts, not business status, project type, or evidence for either long-running or engineering. Decide type and new business status independently; do not use game/server scope. Resolve `SUPPRESSED_PROJECT_ROW_PRESENT` first through the recovery procedure; do not classify or revive that project. Review missing owners, owner relationships and pending owner-set proposals without creating membership, substituting consent or appointing a replacement.
- `ADMIN_CAPABILITY_SELECTION` enumerates the exact 11 legacy choices, including deselected keys and projects with an empty configuration. The old selection was **one shared configuration per project**, not a personal selection made by each administrator. `SELECT_ADMIN_CAPABILITY` / `DESELECT_ADMIN_CAPABILITY` show the effect of toggling one choice for each live appointment, including downstream read facets. Review selections explicitly for every affected principal. A blank selection, appointment or platform role is not permission to select all keys or to delegate owner-reserved powers.
- `ORDINARY_ROLE_DEFINITION` lists the six assignable work keys present by role, retirement and the administrator-assignable flag. `REMOVE_ASSIGNMENT` compares removing one supporting appointment or role assignment against the other sources for the same principal and project. Scope loss differs from a shorter expiry or from no net change. The assignment remains a distinct source even if another role or ownership masks its loss. Review roles with no keys or inactive assignments using their definition and term rows; no removal-impact row means no modeled contribution, not permission to delete history or activate the assignment.
- `ASSIGNMENT_TERM` shows the original start, expiry, ending time, revision and membership evidence. An ended row is never live; expiry is exclusive (`expires_at > as_of`), and a null expiry on a live row is unbounded. The current mapper does not delay a term until `created_at`; clock-order anomalies need review, not correction by the report. Same-project/principal overlaps for the same ordinary role or the administrator appointment class are flagged separately as `SAME_ASSIGNMENT_KEY_TERM_OVERLAP` using the database's half-open interval. Different roles supporting one capability are not a term error. Do not renew, reset or resurrect an old term; ownership is not a fixed-term appointment.
- `DELEGATED_ROLE_ACTOR` is evidence about the **pre-V94** delegation prerequisites: a live administrator with active project membership and `project.role_assignment.manage` may act only on active roles flagged administrator-assignable, never on self, an owner or a live administrator target. A live administrator term protects the target from peer action even when the appointment lacks membership or configured capabilities. An issuer receipt (`ASSIGNMENT_GRANT_RECEIPT`) links the exact assignment to a retained successful operation and its actor, not to the exact authority that actor used. `GRANT_PROVENANCE_NOT_RECONSTRUCTIBLE` does not mean an unauthorized grant; do not assume an historical grant automatically depends on the actor's current role, or cascade revocation when that actor loses delegation. Platform review/intervention remains a separate path with its own live checks, reasons and audit; it does not replace ordinary write permission.

`CAPABILITY_BASELINE` / `OVERLAPPING_CAPABILITY_SUPPORT` show sources and their deadlines as stored, with an `at_project_scope` flag for the modeled local checks (including membership/ownership, account suppression, readiness, and project state). `PROJECT_MANAGEABLE_LIST`, `WORK_MANAGER_READ`, `ANNOUNCEMENT_MANAGER_READ` and `POLL_DRAFT_READ` are report-only read facets, not grantable keys. A valid administrator is eligible for the manageable project list even with no capabilities selected. The work manager-read union excludes `project.work.create`; that key can still affect a creator's access to their own draft, which requires a separate work-level check. Platform read is shown only where it is a distinct modeled read source, not as an alternate delegation or mutation. Read facets do not imply child-resource access or voting. For modeled support, the latest surviving deadline wins and any unbounded source makes the union unbounded; a null deadline with **no sources** means unsupported. This is a source horizon, not a permission or login deadline.

`REVIEW` includes proposed choices, calculated what-ifs and anomalies; it does not assert that a change is approved or currently executable. `SCOPE_GAIN`/`SCOPE_LOSS` are differences after the modeled local scope checks. `DORMANT_SUPPORT_*` identifies a changed relationship source while the modeled scope is blocked; `SHORTER_SUPPORT`/`LONGER_SUPPORT` can also matter while blocked. `NO_NET_SCOPE_OR_TERM_CHANGE` does not mean the source was unchanged. Inspect the before/remaining sources (and the hypothetical added support) as well as the effect label. Account and project state can change after restoration: held inputs that are ineffective now must not be converted into an effective grant. No live issuer, login, SSO, child-resource, audit, consent, concurrency or intervention proof is established here.

### Assess one proposed ordinary grant

Supply all four variables for a single proposed project/principal/role and term; use an ISO 8601 timestamp with an explicit offset and at most six fractional-second digits, or the literal `UNBOUNDED`. The example UUIDs are placeholders, not approved targets:

```sh
psql -X -v ON_ERROR_STOP=1 --csv -d 'service=laslog_project_restore' \
  -v grant_project_id=00000000-0000-0000-0000-000000000001 \
  -v grant_principal_id=00000000-0000-0000-0000-000000000002 \
  -v grant_role_id=00000000-0000-0000-0000-000000000003 \
  -v grant_expires_at=2027-06-01T00:00:00Z \
  -f tools/community-preflight/project-governance-impact.sql
```

`PROPOSED_ORDINARY_GRANT` reports the first local blocker or `LIVE_AUTHORIZATION_REQUIRED`; only the latter produces `GRANT_ORDINARY_ROLE` impact rows for the role's keys/read effects. It is not an authorization decision: an actual grant or extension still needs current target eligibility, a qualified actor and the original checks. Revocation does not require target readiness or a fresh target SSO observation, but still needs valid actor/scope/target restrictions, an active term and a non-retired exact role. `revoke_project_and_term_checks_pass` covers just the stored project, role and term dependencies. Decide and approve the whole proposed migration separately, compare the full union before and after (do not add up isolated effects when removing overlapping sources together), and re-run against the approved design on an isolated copy before any cutover. No target model or classification is installed by this preflight.
