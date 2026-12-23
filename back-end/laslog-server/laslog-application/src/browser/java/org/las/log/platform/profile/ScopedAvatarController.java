package org.las.log.platform.profile;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.las.log.identity.bff.BrowserSessionAccess;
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
    private final AvatarResponse response;
    private final ScopedAvatarQuery query;

    ScopedAvatarController(
            BrowserSessionAccess browserSession, AvatarResponse response, ScopedAvatarQuery query) {
        super(browserSession);
        this.response = response;
        this.query = query;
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
                    return query.work(caller, work, target, lease);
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
                    return query.namedBallot(caller, poll, target, lease);
                });
    }
}
