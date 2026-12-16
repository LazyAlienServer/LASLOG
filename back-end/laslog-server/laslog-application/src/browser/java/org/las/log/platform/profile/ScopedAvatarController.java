package org.las.log.platform.profile;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.platform.profile.infrastructure.ProfileMapper;
import org.las.log.poll.PollService;
import org.las.log.work.WorkAttributionService;
import org.las.log.work.WorkHttp;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
final class ScopedAvatarController extends WorkHttp {
    private final AvatarBudget budget;
    private final AvatarResponse response;
    private final ProfileMapper profiles;
    private final WorkAttributionService works;
    private final PollService polls;

    ScopedAvatarController(
            BrowserSessionAccess browserSession,
            AvatarBudget budget,
            AvatarResponse response,
            ProfileMapper profiles,
            WorkAttributionService works,
            PollService polls) {
        super(browserSession);
        this.budget = budget;
        this.response = response;
        this.profiles = profiles;
        this.works = works;
        this.polls = polls;
    }

    @GetMapping("/api/v1/works/{workId}/people/{principalId}/avatar")
    void workAvatar(
            @PathVariable String workId,
            @PathVariable String principalId,
            HttpServletRequest request,
            HttpServletResponse servletResponse,
            Authentication authentication)
            throws IOException {
        queries(request);
        var work = uuid(workId);
        var target = uuid(principalId);
        response.write(
                request,
                servletResponse,
                AvatarResponse.subject(authentication),
                true,
                lease -> {
                    var caller = lease.database(() -> actor(request, authentication));
                    return works.avatar(
                            caller,
                            work,
                            target,
                            lease,
                            principal -> {
                                budget.requireOpen();
                                return png(
                                        profiles.workAttributionAvatar(
                                                work, principal, caller.issuer()));
                            });
                });
    }

    @GetMapping("/api/v1/polls/{pollId}/ballots/named/people/{principalId}/avatar")
    void namedBallotAvatar(
            @PathVariable String pollId,
            @PathVariable String principalId,
            HttpServletRequest request,
            HttpServletResponse servletResponse,
            Authentication authentication)
            throws IOException {
        queries(request);
        var poll = uuid(pollId);
        var target = uuid(principalId);
        response.write(
                request,
                servletResponse,
                AvatarResponse.subject(authentication),
                true,
                lease -> {
                    var caller = lease.database(() -> actor(request, authentication));
                    return polls.avatar(
                            caller,
                            poll,
                            target,
                            caller.issuer(),
                            lease,
                            principal -> {
                                budget.requireOpen();
                                return png(
                                        profiles.namedPollAvatar(poll, principal, caller.issuer()));
                            });
                });
    }

    private static byte[] png(ProfileMapper.ResourceAvatar avatar) {
        if (avatar == null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return avatar.thumbPng();
    }
}
