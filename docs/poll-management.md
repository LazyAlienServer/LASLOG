# Poll Management

## T13 backend implementation and isolated acceptance

V56/catalog `t13-a1` runtime-p1 is a compiled executable candidate, not complete poll delivery. Its concrete routes are `POST /api/v1/polls`, `GET /api/v1/polls/{id}`, `POST /{id}/commands` (`OPEN`, `CLOSE`, `EXTEND`, `CANCEL`, `ARCHIVE`), `POST /{id}/ballots`, `GET /{id}/ballots/self`, and `GET /{id}/results`. Create carries the full frozen scope/content/privacy/selection/abstention/result/outcome/quorum/ratio/visitor/deadline/options contract; option IDs are server-generated. Command bodies use decimal-string `version`, action, nullable deadline/reason and confirmed with inspected If-Match. Ballots replace the complete own selection using optionIds/abstention/withdraw/confirmed; administrative authority never substitutes a voter.

Current source is V62/catalog `t13-a1`. The initial p1 limitations are superseded by current-authorized list/draft/file management, final NAMED detail with minimal deleted-user attribution, exact ETags, durable receipts, explicit project intervention, notification intents/current eligible prompts, audited investigation read/download, governed retention and parent/FULL recovery. Hidden results on an already readable poll return403 `ACCESS_DENIED` without totals. Protected final associations have a hard two-calendar-year cutoff; old UUID/time/receipt/audit/notice links are destroyed or lawfully unlinked while newer audit events retain their original evidence deadline. On 2026-11-18 the user excluded manual security-incident retention extensions and independent incident-evidence preservation from V1; investigation READ remains available under the existing fixed deadlines and access rules. No UI/real-user/production certification is claimed.

### Executed local scope

Fixed runtime-p1 proved the minimal manual open/vote/complete replace/withdraw/new vote/abstain/close/result flow and readable-project versus voting-membership separation. Fixed runtime-p2 with fixture-delta-p5 then completed17 real HTTP/PG observations in51.03seconds: by-key creation recovery/exact replay/conflicting key; deadline-varying representation tag and late-vote refusal; NAMED/PROTECTED with all three result timings for voter/nonvoter/manager and own current ballot; tie/all-abstain/no-quorum/exact2/3ratio outcomes; vote/replace/withdraw-vs-close races; actual project membership removal denying changes while preserving the accepted ballot's count. Aggregate-result checks do not certify a final named-detail endpoint. Exact replay after intentionally ignoring a reply payload is **not actual lost-reply transport evidence**. Commands, exits, first fixture failures, snapshot/delta identity and remaining P01–P15 coverage are in the local execution record `AI-WORKSPACES/t12-t13-execution/t13-coverage.md`; these synthetic identities do not certify real SSO, UI or production recovery. V57 retention foundations alone do not prove whole-chain privacy erasure.

Later fixed snapshots r1/s1/t1/u1/v1 add separate narrow evidence: draft/list/files/NAMED final, corrected31-byte investigation download, late eligibility prompt and owner notification intents, poll parent old paired DB/blob FULL restore, actual V62 startup, permanent SSO deletion count preservation/DELETED_USER, safe original-actor receipt pollId:null, and explicit project create/edit/upload/delete after inherited read-only draft inspection. Exact replay is distinct from the separately executed response-discard case, which is still not proxy/network loss. Latest v1 snapshot compiled in41seconds with6 executed/5 UP-TO-DATE tasks; intervention tail EXIT0/33.75seconds. Full P01–P15 actual-versus-source-review scope, first failures and cleanup are recorded outside the repository in `AI-WORKSPACES/t12-t13-execution/delivery-status.md`.

The final isolated v1 public case additionally passed MULTIPLE_CHOICE max2 submission, duplicate/over-limit/abstention-mixed rejection with unchanged accepted ballot, public cancellation with no aggregate/named result, exact participant-only extension notices and original-deadline normal-close notice (EXIT0/52.88s). The final delivery record distinguishes runtime proof, source-reviewed branches and the partial-source archive cleanup limitation; retained snapshots identify complete executed classpaths.

## Confirmed Boundary

- Poll visibility and voting eligibility are independent business decisions.
- Every active platform member may discover and read ordinary published platform and server polls under the platform-member content baseline.
- Reading a poll never proves that the reader may submit a vote.
- Draft polls, administrative material, audit evidence, and project-private polls remain outside the ordinary member read baseline.
- Published project polls follow the shared project content-visibility model for reading; voting eligibility remains an independent rule.

## Default Voting Eligibility

- A platform poll admits active platform members by default.
- A server poll admits principals with an effective Minecraft qualification for that server by default. Merely being a platform member or being able to read the poll is insufficient.
- A project poll admits active members of that project by default. Platform membership alone does not expose or admit a person to a project-private poll.
- Visitor reading requires a frozen audience that admits visitors plus an effective `poll.read` or broader matching content assignment. Visitor voting additionally requires the poll to admit visitors as eligible voters and an effective poll-scoped `poll.vote`; neither visibility nor either grant alone is sufficient.
- Administrative authority does not silently cast or alter another person's vote. Any exceptional moderation of a poll is a separate audited action.

## Content Format and Attachments

- A poll title and every selectable option remain plain text so ballot meaning and result labels stay unambiguous.
- The poll description uses the same restricted Markdown model as announcements and may include headings, paragraphs, emphasis, lists, tables, quotations, code blocks, and ordinary links.
- A poll may carry supporting attachments under the same V1 allowlist and limits as an announcement: JPEG, PNG, WebP, GIF, PDF, plain text, and Markdown; at most ten files, 20 MB each, and 50 MB total.
- Raw HTML, executable script, iframe, active embeds, executables, archives, SVG, HTML files, and macro-enabled office documents are rejected.
- External links are not fetched by LAS LOG and receive no server-generated preview.
- Attachments inherit the poll audience and each download re-evaluates current access. Attachment identifiers never act as public access tokens.
- The description and attachment set are part of the published poll contract and freeze when the poll opens. Correcting either afterward requires closing or cancelling the poll and publishing a replacement.
- File validation and storage behavior follow the same extension, media-type, observed-signature, and untrusted-filename rules as announcement attachments.

## Eligibility Evaluation

- Eligibility is evaluated when a vote is submitted, using the poll's authoritative scope and the principal's current relationships and restrictions.
- V1 does not freeze a voter list when either a survey or decision poll opens.
- A principal who gains the required platform, server, project, or visitor qualification before effective closure may submit a ballot while that qualification remains effective.
- Expired or removed platform membership, server qualification, project membership, or visitor assignment cannot authorize a new vote.
- A vote successfully accepted while the principal was eligible remains counted if that qualifying relationship later expires or is removed.
- Losing eligibility prevents a new vote and any later change or withdrawal that requires voter eligibility; it does not rewrite the historical result.
- A poll may select a narrower eligible group within its scope, but cannot use its audience setting to grant server qualification, project membership, visitor access, or administrative authority.

## Lifecycle and Publication Lock

- A `DRAFT` poll may be edited without affecting participants because it is not published and accepts no votes.
- V1 has no scheduled-publication state. An authorized manager must explicitly open a draft.
- Opening a poll changes it to `OPEN` and freezes its question, choices, authoritative scope, audience, voting-eligibility rule, and voting mode as one published poll contract.
- An `OPEN` poll may be closed early or have its deadline extended only through an explicit action with a recorded reason. Neither action may alter the frozen poll contract or an accepted ballot.
- Reaching the deadline or closing early changes the poll to `CLOSED`. A closed poll accepts no new or changed ballot.
- A `CLOSED` poll cannot be reopened. Repeating or substantively changing it requires a new poll with its own identifier and voting history.
- Ordinary typo correction after opening is not an exception to the publication lock; the publisher must close the affected poll and publish a corrected replacement when the meaning or displayed contract needs to change.

## Publication Timing

- V1 supports manual opening only. Saving a draft never schedules or implicitly publishes it.
- A poll may have no deadline or an explicit automatic deadline.
- The deadline is an authorization boundary, not merely a background-task instruction: once it passes, the system rejects new or changed ballots even if a closure job has not yet updated the displayed lifecycle state.
- If LAS LOG is unavailable when the deadline passes, recovery materializes the poll as `CLOSED`; the outage never extends voting implicitly.
- An authorized manager may explicitly extend a future deadline with a recorded reason. A deadline that has already passed cannot be extended because the poll is already effectively closed.

## Cancellation and Invalid Results

- An `OPEN` or `CLOSED` poll may change to `CANCELLED` only when a configuration error, violation, compromised process, or other recorded cause makes the poll or its result untrustworthy.
- `CANCELLED` is distinct from ordinary early closure: a closed poll has a valid result, while a cancelled poll has no valid result.
- The poll page remains available to its original audience and prominently displays that it was cancelled, the reason, actor, and time.
- Previously accepted ballots no longer contribute to a valid result and are retained only as audit evidence under the poll's privacy and retention rules.
- A cancelled poll cannot be restored, reopened, or changed back to `CLOSED`. A replacement is a new poll with its own identifier and voting history and may reference the cancelled poll.
- Cancellation never silently deletes the poll, ballots, or governance evidence.

## Management Authority

- Platform polls are created and managed by platform administrators.
- A server administrator may create, edit, publish, close, extend, and cancel polls only for a server within their current administrative assignment. Platform administrators inherit that authority across servers.
- A project owner may create and manage polls for their project and may include poll management in an owner-defined project-administrator role. A project administrator without that delegated permission has no poll-management authority.
- Platform administration may manage a project poll only under the existing platform-project-intervention rule, including a recorded reason, owner notification, and audit.
- Ordinary members and voters have no poll-management authority merely because they may read or vote in the poll.
- The poll creator has no permanent creator override. If the person's governing role, scope, membership, or delegated assignment ends, their ability to manage the poll ends immediately; another currently authorized manager continues governance.
- Draft editing, publication, early closure, deadline extension, and cancellation all re-evaluate current authority in the poll's authoritative scope.

## Ballot Privacy Modes

- V1 supports exactly two ballot privacy modes: `NAMED` and `PROTECTED`.
- A `NAMED` ballot intentionally retains the voter-to-selection association as ordinary poll information. Disclosure to the poll audience follows the separately configured result-visibility rule.
- A `PROTECTED` ballot also retains the association inside LAS LOG for duplicate prevention and exceptional investigation, but ordinary participants and poll managers receive aggregate results only.
- A voter may inspect their own accepted protected ballot. Server administrators, project owners, project administrators, and the poll creator cannot browse another person's protected selection through ordinary poll management.
- Another person's protected ballot detail may be accessed only through a platform-level security-investigation operation with step-up authentication, a specific recorded reason, and immutable audit evidence identifying the actor, subject, poll, time, and outcome.
- `PROTECTED` is not described as anonymous or cryptographically secret: authorized exceptional investigation and privileged storage operation may still reconstruct the association.
- The privacy mode is part of the published poll contract and cannot change after the poll opens.

## Ballot Selection Modes

- V1 supports `SINGLE_CHOICE` and `MULTIPLE_CHOICE` polls.
- A single-choice ballot must select exactly one ordinary option, or the explicit abstention choice when abstention is enabled.
- A multiple-choice poll defines a maximum selection count before opening. A ballot must select at least one and no more than that maximum, unless it selects the explicit abstention choice.
- Abstention is optional per poll and is mutually exclusive with every ordinary option.
- An accepted abstention counts as participation and toward quorum when quorum applies, but adds no vote to any ordinary option and cannot satisfy an option's approval threshold.
- V1 has no voter-created, write-in, or free-text option. Every selectable option is part of the frozen published poll contract.
- Selection mode, maximum selection count, abstention availability, and options cannot change after the poll opens.

## Aggregate Result Visibility

- V1 supports `AFTER_CLOSE`, `AFTER_VOTE`, and `LIVE` aggregate-result visibility.
- `AFTER_CLOSE` reveals aggregate results to the poll audience only after the poll reaches `CLOSED`. It is the default visibility mode.
- `AFTER_VOTE` reveals the current aggregate result to a principal after that principal has an accepted ballot; audience members who have not voted wait until closure.
- `LIVE` reveals the current aggregate result to the poll audience while the poll is open.
- Poll managers and poll creators obey the same visibility timing and cannot preview a hidden current result through ordinary management authority.
- A `PROTECTED` poll never exposes voter-to-selection associations through result viewing, regardless of visibility mode.
- A `CANCELLED` poll displays its invalidation information but exposes no valid aggregate result.
- Result visibility is part of the published poll contract and cannot change after opening.

## Named Ballot Detail Visibility

- Aggregate-result visibility never exposes voter-to-selection associations while a poll is `OPEN`, including for a `NAMED` poll.
- When a named poll reaches valid `CLOSED` state, its final voter-to-selection associations become visible to the poll's audience together with the final result.
- `AFTER_VOTE` and `LIVE` therefore affect only aggregate information during voting; they never reveal how another person voted before closure.
- A cancelled named poll exposes no voter-to-selection associations through ordinary result viewing because it has no valid result.
- Protected polls never gain named-detail visibility after closure.

## Ballot Change and Withdrawal

- One authorization principal has at most one current effective ballot in one poll.
- While the poll is `OPEN` and the principal remains eligible, the voter may replace the complete ballot or explicitly withdraw it.
- Replacement is atomic: the new valid ballot becomes current as the preceding ballot stops contributing, so concurrent requests cannot create two counted ballots.
- Only the current ballot contributes to option totals, participation, quorum, and the final result. A withdrawn voter contributes to none of them unless they later submit a new ballot while still eligible and the poll remains open.
- Superseded and withdrawn ballot versions remain audit history under the same privacy and retention protections as the poll. Ordinary named-result viewing exposes only the final current ballot, never revision history.
- Protected-ballot history is not available to ordinary poll managers and follows the same platform-level security-investigation boundary as other protected ballot detail.
- Once the poll is effectively closed, or once the principal loses voting eligibility, replacement and withdrawal are denied. Later loss of eligibility does not remove the already current ballot.

## Outcome Types

- V1 supports `SURVEY` and `DECISION` outcome types.
- A survey reports participation and selection totals but has no quorum, passage threshold, or passed/failed conclusion.
- A decision poll defines its passage rule and may define a quorum before opening. Valid closure produces `PASSED`, `FAILED`, or `NO_QUORUM`.
- A cancelled poll produces neither a survey result nor a decision conclusion.
- A survey result is advisory evidence. A decision conclusion is a formal governance record, but neither type grants business authority or directly mutates another domain.
- Passing a decision therefore never automatically grants a role or whitelist, imposes a ban, archives or deletes a resource, ends a session, or performs another protected operation. A currently authorized actor must execute the separate business action under that domain's own validation and audit rules.
- Outcome type, quorum, and passage rule are part of the published poll contract and cannot change after opening.

## Optional Fixed Quorum

- Survey polls cannot define a quorum.
- Quorum is optional for a decision poll and is disabled by default.
- When enabled, V1 expresses quorum as a fixed minimum count of current ballots rather than a percentage of a changing eligible population.
- Ordinary decisions may omit quorum. A formal decision may set the minimum participant count appropriate to its scope before opening.
- Current abstention ballots count toward quorum because they record participation. Withdrawn and superseded ballots do not.
- If the current-ballot count at valid closure is below the configured minimum, the conclusion is `NO_QUORUM`; the proposal is not recorded as rejected.
- When quorum is disabled or satisfied, the frozen passage rule determines `PASSED` or `FAILED`.

## Decision Approval Rule

- A V1 decision poll is a single-choice approval decision with fixed `APPROVE` and `REJECT` choices and optional abstention. It cannot use custom candidates or multiple-choice selection.
- Strict simple majority is the default: `APPROVE` must be greater than `REJECT`. A tie is `FAILED`.
- An authorized manager may instead configure a higher approval ratio before opening. The ratio is greater than 50 percent and at most 100 percent.
- The approval ratio is calculated from current `APPROVE` and `REJECT` ballots only. Abstentions contribute to optional quorum but are excluded from the approval denominator.
- If no current ballot selects either approve or reject, the decision is `FAILED` after any configured quorum has been satisfied.
- Quorum is evaluated first. A result below quorum is `NO_QUORUM` and is never evaluated as approval or rejection.
- Multi-option preference gathering, multiple selection, candidate comparison, and ranking remain survey behavior in V1 and produce no automatic winner or passed/failed conclusion.
- The approval rule and any higher ratio are part of the published poll contract and cannot change after opening.

## Notifications

- Every published poll appears in the content available to its audience; notification delivery does not control visibility or eligibility.
- Opening a survey sends no direct notification by default. An authorized poll manager may choose before opening to notify the principals who are eligible at publication time.
- Opening a decision poll creates an in-app notification for every principal eligible at publication time.
- A principal who becomes eligible for an already-open decision later receives a pending-decision prompt on their next LAS LOG access before effective closure.
- Extending a deadline or closing a poll early creates an in-app notification for every principal with a current ballot.
- Normal closure creates an in-app result notification for participants, subject to the poll's result-visibility and privacy rules.
- Cancellation creates an in-app notification for the poll's audience and prominently retains the cancellation reason on the poll page.
- V1 guarantees only LAS LOG in-app notification. It neither depends on email nor queues unavailable email for later surprise delivery.
- A notification failure does not roll back a successful poll transition. Transient in-app failures are retried, and persistent failures are surfaced to platform administration.

## Archive and Deletion

- A draft that has never opened and has no ballot may be permanently deleted directly. It is not entered in the deletion-suppression ledger.
- An open poll must first reach `CLOSED` or `CANCELLED`; archiving is not an alternate way to stop voting.
- A published poll cannot be permanently deleted as an independent V1 operation. A closed or cancelled poll may be archived by a currently authorized poll manager.
- Archive removes the poll from default listings but preserves its identifier, original audience rule, read-only contract, valid result or cancellation explanation, ballots, and governed evidence.
- A platform poll has no owning deletion root in V1 and therefore supports archive but no permanent deletion.
- When a managed server or project is permanently deleted, its polls and ballots are deleted as descendants of that server or project deletion root. They are not entered separately in the deletion-suppression ledger, and historical recovery must not revive them.
- Permanent deletion of an SSO principal does not remove an accepted ballot or change a result. A named poll replaces that person's displayed attribution with the deleted-user representation and retains no username, display name, or other removed profile attribute.
- A protected ballot remains subject to its protected-detail boundary after principal deletion; the minimal deleted-principal reference is audit attribution and grants no access or authority.

## Audit and Retention

- A published poll contract, valid final result, and final current ballots remain with the poll for as long as that poll exists, subject to permanent deletion of its owning server or project.
- Final named voter-to-selection associations are part of a valid named result and remain with the poll. Permanent principal deletion replaces personal attribution with the deleted-user representation as defined above.
- Superseded and withdrawn ballot versions expire 90 days after valid closure or cancellation, under the applicable lifecycle anchor.
- For a protected poll, the final voter-to-selection association expires two years after valid closure. Expiry irreversibly removes the association while preserving the de-identified ballot selection and aggregate result; the voter can no longer inspect that historical personal association afterward.
- Every ballot in a cancelled poll is audit-only evidence and expires two years after cancellation. The poll contract and cancellation explanation remain. A protected final association from an earlier valid closure still expires at its original hard deadline; any remaining cancelled selection evidence is de-identified, not a valid result.
- Publication, deadline change, early closure, cancellation, archive, and other poll-management audit events are retained for two years from the event.
- Access or attempted access to another person's protected ballot detail is retained for two years from the access event. Investigation does not renew ballot, association or audit deadlines.
- No administrator may edit audit evidence or delete it early. Retention expiry is performed automatically by the governed retention process.
- After historical recovery, retention reconciliation and deletion-root suppression complete before the recovered service may expose poll data. An expired protected association, ballot revision, or deleted parent scope must not become visible again merely because it existed in the restored backup.
- V1 does not classify ballots as incident evidence during deletion, accept manual incident-retention extensions, or preserve an independent ballot-evidence copy after parent deletion. Existing parent-deletion holds do not pause fixed ballot expiry or protected de-identification. Retained minimal audit evidence follows its own policy and must not reconstruct an expired association. See [ADR-0031](adr/0031-use-fixed-shared-retention-and-bounded-audit-export.md).
