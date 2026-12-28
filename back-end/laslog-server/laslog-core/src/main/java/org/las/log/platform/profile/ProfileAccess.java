package org.las.log.platform.profile;

import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.authorization.PeopleAdmission;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.session.PasswordEvidenceCustody;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.PlatformAuthority;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.profile.infrastructure.ProfileMapper;

/** Holds the existing caller locks while the owning profile or directory operation runs. */
public final class ProfileAccess {
    static final Pattern HANDLE = Pattern.compile("[A-Za-z0-9]+(?:[-_][A-Za-z0-9]+)*");
    static final String MANAGE = "platform.membership.manage",
            COMMUNITY_DIRECTORY = "people.directory.read",
            GOVERNANCE_DIRECTORY = "platform.people.directory.read";
    private final ProfileMapper mapper;
    private final EntryMapper entry;
    private final BrowserLoginAuthority browser;
    private final PasswordEvidenceCustody passwords;

    public ProfileAccess(
            ProfileMapper mapper,
            EntryMapper entry,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            String issuer) {
        this.mapper = mapper;
        this.entry = entry;
        this.browser = new BrowserLoginAuthority(entry, sessions, access, issuer);
        this.passwords = passwords;
    }

    <T> T own(EntryActor actor, String capability, Function<ProfileMapper.Target, T> work) {
        try {
            boolean governance =
                    MANAGE.equals(capability) || GOVERNANCE_DIRECTORY.equals(capability);
            Supplier<T> operation = () -> guarded(actor, capability, governance, work);
            return governance
                    ? browser.qualified(actor, operation)
                    : browser.ordinary(actor, operation);
        } catch (org.springframework.dao.DataAccessException failure) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    <T> T guarded(
            EntryActor actor,
            String capability,
            boolean governance,
            Function<ProfileMapper.Target, T> work) {
        Supplier<T> authorized =
                () -> {
                    if (!entry.shareGate())
                        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                    var principal = entry.findPrincipal(actor.issuer(), actor.subject());
                    boolean requiresReady = governance || COMMUNITY_DIRECTORY.equals(capability);
                    var profile =
                            principal == null
                                    ? null
                                    : requiresReady
                                            ? mapper.shareCallerProfile(principal.id())
                                            : entry.profile(principal.id());
                    if (principal != null && mapper.suppressed(principal.id()))
                        throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
                    PlatformAuthority.require(
                            capability,
                            principal,
                            profile,
                            governance
                                    && principal != null
                                    && entry.activeAdministrator(principal.id()));
                    // Read readiness in a fresh statement after locking the profile against edits.
                    if (requiresReady)
                        PeopleAdmission.requireCaller(mapper.callerReady(principal.id()));
                    return work.apply(
                            new ProfileMapper.Target(
                                    principal.id(),
                                    principal.issuer(),
                                    principal.subject(),
                                    profile.member()));
                };
        return MANAGE.equals(capability)
                ? passwords.withRecent(actor.login(), authorized)
                : authorized.get();
    }

    <T> T reviewable(EntryActor actor, BrowserLoginAuthority.Reviewable<T> work) {
        return browser.reviewable(actor, work);
    }
}
