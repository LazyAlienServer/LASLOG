# Run polls and cast ballots

[简体中文](../zh-CN/collaboration/run-polls.md) · [Collaboration overview](use-collaboration.md)

Polls are API-only in the current web app. Use an approved client and your current LAS LOG session. Read authority and voting eligibility are independent: default voting eligibility follows active platform membership, effective server Minecraft qualification or active project membership respectively. Visitor voting needs eligible audience and the applicable read and vote grants.

1. As an authorized manager, create via `POST /api/v1/polls`, inspect `GET /api/v1/polls/{id}/authority` and edit through `PUT /api/v1/polls/{id}/draft`. Review options, selection rules, eligibility, results/privacy mode, deadline and any quorum before opening. Open a manual poll via `POST /api/v1/polls/{id}/commands` with `OPEN` and the current version. Publication locks configuration; verify the actual voting window in detail.
2. As a voter, check `GET /api/v1/me/pending-decisions` or `GET /api/v1/polls/{id}`. Submit your complete ballot with `POST /api/v1/polls/{id}/ballots`, using `optionIds`, `abstention`, `withdraw` and `confirmed` as applicable to the intended action. Check `GET /api/v1/polls/{id}/ballots/self`; it is the authoritative read for your own current ballot.
3. Read `GET /api/v1/polls/{id}/results` only when allowed by the poll's visibility rules. Aggregate results do not confer named-ballot access. Inspect terminal state: a cancellation has no valid result, and closed does not by itself mean a decision passed.

If refused, check the current window and eligibility rather than changing identities or guessing IDs. Re-read stale state before submitting; for a lost response use `GET /api/v1/me/poll-operations/by-key` with the original key where the operation supplies a receipt.

## Related specifications

- [Poll management](../../specs/collaboration/poll-management.md)
