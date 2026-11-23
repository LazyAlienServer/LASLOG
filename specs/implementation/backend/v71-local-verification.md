# V71 local verification and release boundary

[简体中文](../../zh-CN/implementation/backend/v71-local-verification.md) · [Implementation records](../README.md)

**Source:** `17f0e19a105d8831a1446711a193f2a8394f0173`, parent `e65c7d94ae73fb77b262bb9be212dc3ab07c2d68` plus three test fixture fixes. Provenance: dated V71 standard build and isolated recovery receipts retained by the delivery workspace (not part of this checkout). No raw logs or private inputs are reproduced here.

- **Standard build.** Reviewed fixed SDK, Java 21, Gradle 9.6.1 and actual PostgreSQL 18.4; 1,212 tests, zero failures/errors/skips; 22 executed tasks. Application SHA-256 `95f2fd545e830677bccc637997398c09b87a83b9615296b66fe1281e82d7878b`. Application, host-tool and core artifacts matched the prior production bytes. The pre-fix runs respectively failed fixture compile and 17 fixture initializations/assertions; neither is counted as accepted. Static API validation covered 364 route declarations and 328/328 typed operations separately.
- **All-owner local synthetic recovery.** The unchanged application JAR restored a paired isolated business DB and whole private volume, with an independent format 3 ledger; SERVER, PROJECT, WORK and PRINCIPAL_WORKS replay suppressed deleted roots and member data, expired content/ballot identity retention reconciled, surviving files matched bytes, repeated replay was unchanged, and equal-length corruption made FULL readiness return 503. This used two isolated PostgreSQL 18.4 databases and no real SSO or production ingress. The result does not prove independently latest production ledger/WAL, tested production capacity or actual RPO/RTO.
- **Not acceptance.** The old experimental native positive and later cold-run failure do not certify any supported provider matrix, stock Velocity, modern original UUID, Paper waiting/AUTO, real SSO or physical enforcement of the scoped development configuration. Production verification, deployment and release are separate owner decisions. See the [runbook](../../../docs/operations/runbook.md) and [recovery guide](../../../docs/operations/recovery.md).

The documentation restructure did not rerun these product checks.
