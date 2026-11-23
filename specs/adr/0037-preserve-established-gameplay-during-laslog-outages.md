---
status: accepted
---

# Preserve established gameplay during LASLOG outages

Verification follow-up2026-10-30:[W09-I](../minecraft-gateway/natural-expiry-contract.md) includes natural expiry during a brief controlled proxy→LASLOG outage. Existing gameplay remains while backend expiry is pending;restored communication executes the restriction. The measured recovery time does not establish any finite outage deadline or change this decision.

On2026-10-29 the user selected “only block new entry and transfers” when LASLOG is unreachable.

- A previously admitted,established gameplay connection is not disconnected merely because LASLOG communication/current verification becomes unavailable.
- New login/entry and every new target transfer still require current LASLOG authorization. Unavailability grants no cached or synthetic ALLOW and permits no automatic gameplay fallback.
- A network failure is not a ban,account denial or independent physical close. Pending commands and unknown execution remain explicitly pending.
- When communication resumes,the gateway collects and executes retained restrictions under the exact-owner command contract. A delivered valid restriction still fences/physically closes affected gameplay as required.
- There is no finite physical-revocation guarantee during a LASLOG outage under this policy. This is an explicit availability choice,not permission to report a pending reduction as enforced.
- This does not excuse local journal corruption/capacity failure from refusing new native work,nor redefine provider physical-close semantics,SSO password evidence or other domain authorization.

Related:[ADR-0006](0006-apply-authorization-reductions-before-success.md),[ADR-0036](0036-deliver-game-reductions-through-durable-gateway-commands.md),[W09-H](../minecraft-gateway/native-closure-recovery-contract.md).
