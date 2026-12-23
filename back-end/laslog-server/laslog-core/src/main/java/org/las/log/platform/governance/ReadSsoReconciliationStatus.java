package org.las.log.platform.governance;

import org.las.log.api.*;
import org.las.log.authorization.PeopleAdmission;
import org.las.log.identity.access.SsoReconciliationService;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;

/** A fresh qualification and current platform administration are both mandatory for this read. */
public final class ReadSsoReconciliationStatus {
    private final BrowserLoginAuthority browser;
    private final EntryMapper entry;
    private final SsoReconciliationService reconciliation;

    public ReadSsoReconciliationStatus(
            BrowserLoginAuthority browser,
            EntryMapper entry,
            SsoReconciliationService reconciliation) {
        this.browser = browser;
        this.entry = entry;
        this.reconciliation = reconciliation;
    }

    public SsoReconciliationService.Status read(EntryActor actor) {
        return browser.qualified(
                actor,
                () -> {
                    if (!entry.shareGate())
                        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                    var principal = entry.findPrincipal(actor.issuer(), actor.subject());
                    if (principal == null
                            || principal.terminal()
                            || !entry.activeAdministrator(principal.id()))
                        throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                    if (!entry.shareProfile(principal.id()))
                        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                    PeopleAdmission.requireCaller(
                            entry.profileWithReadiness(principal.id()).ready());
                    return reconciliation.status();
                });
    }
}
