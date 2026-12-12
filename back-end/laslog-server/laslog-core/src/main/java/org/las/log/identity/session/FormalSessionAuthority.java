package org.las.log.identity.session;

import java.util.UUID;

/** Formal scope locks and admission checks held through the caller's transaction. */
public interface FormalSessionAuthority {
    record Checkpoint(String epoch, long appliedThrough, UUID admissionGeneration) { }

    Checkpoint captureSessionScope(String issuer, String recipient);
    boolean sessionScopeActive(String issuer, String recipient, String epoch);
    void lockSessionScopeForLogout(String issuer, String recipient);
    boolean checkLogin(String issuer, String recipient, String epoch, String subject, String sid,
            long initiatedAppliedThrough, UUID admissionGeneration);
}
