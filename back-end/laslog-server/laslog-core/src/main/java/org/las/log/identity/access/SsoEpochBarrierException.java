package org.las.log.identity.access;

/** The issuer requires an explicit recovery reconciliation before observations can be used. */
public final class SsoEpochBarrierException extends RuntimeException {
    public SsoEpochBarrierException() {
        super("SSO service-access epoch reconciliation is required.");
    }
}
