package org.las.log.platform.profile;

import static org.las.log.api.BrowserRequest.queries;
import static org.las.log.api.BrowserRequest.uuid;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.las.log.api.BrowserAuthorityErrors;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@BrowserAuthorityErrors
@RestController
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
final class ScopedAvatarController {
    private final BrowserSessionAccess browserSession;
    private final AvatarResponse response;
    private final ScopedAvatarQuery query;

    ScopedAvatarController(
            BrowserSessionAccess browserSession, AvatarResponse response, ScopedAvatarQuery query) {
        this.browserSession = browserSession;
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
                    var caller =
                            lease.database(() -> browserSession.actor(request, authentication));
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
                    var caller =
                            lease.database(() -> browserSession.actor(request, authentication));
                    return query.namedBallot(caller, poll, target, lease);
                });
    }
}
