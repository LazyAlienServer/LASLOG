package org.las.log.platform.recovery.host;

import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.platform.recovery.HostSecurity;
import org.las.log.platform.recovery.HostPlatformRecoveryService;

/** Interactive claim confirmation shared by the actual host entrypoint and its console regression. */
final class HostClaimConfirmation {
    private static final DateTimeFormatter LOCAL_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss XXX '['VV']'");
    private HostClaimConfirmation() { }

    static String deadline(Instant expiry, Clock clock) {
        return "Expires (UTC): %s%nExpires (local): %s%n".formatted(expiry, LOCAL_TIME.format(expiry.atZone(clock.getZone())));
    }

    static boolean run(HostPlatformRecoveryService service, HostSecurity host, UUID id, Clock clock,
            Consumer<String> output, Function<String, String> input) {
        HostPlatformRecoveryService.HostView view;
        try { view = service.inspectHost(id); }
        catch (ApiException failure) { return failure(failure, output); }
        output.accept("Mode: %s%nState: %s%nIssuer: %s%nSubject: %s%n".formatted(
                view.mode(), view.state(), view.issuer(), view.subject()));
        output.accept(deadline(view.expiresAt(), clock));
        output.accept("Current time (local): %s%n".formatted(LOCAL_TIME.format(clock.instant().atZone(clock.getZone()))));
        if (List.of("CLOSED", "ACTIVATED").contains(view.state())) {
            output.accept("STATE_CONFLICT: Claim is already closed or activated / 领取已关闭或激活，不能再次确认。\n");
            return false;
        }
        if (!clock.instant().isBefore(view.expiresAt())) return expired(view, output);
        if (!List.of("BOUND", "HOST_CONFIRMED").contains(view.state()) || view.subject() == null) {
            output.accept("CLAIM_NOT_BOUND: Bind the claim in the browser first / 请先在浏览器绑定领取凭据，再运行主机确认。\n");
            return false;
        }
        String typed = input.apply("Type the exact verified subject UUID to confirm: ");
        if (!clock.instant().isBefore(view.expiresAt())) return expired(view, output);
        if (!view.subject().toString().equals(typed)) {
            output.accept("IDENTITY_CONFIRMATION_REJECTED: Subject UUID does not match / 输入的主体 UUID 不匹配，未执行主机确认。\n");
            return false;
        }
        try { service.confirmHost(view.claimId(), view.issuer(), view.subject(), host.operator(), host); }
        catch (ApiException failure) {
            if (failure.code() == ApiErrorCode.STATE_CONFLICT && !clock.instant().isBefore(view.expiresAt()))
                return expired(view, output);
            return failure(failure, output);
        }
        output.accept("Host evidence committed; browser must explicitly activate.%n".formatted());
        output.accept("主机确认已提交。请在上述到期时间前返回原浏览器，检查状态并明确激活；确认不会延长领取期限。\n");
        return true;
    }

    private static boolean expired(HostPlatformRecoveryService.HostView view, Consumer<String> output) {
        output.accept("CLAIM_EXPIRED: 领取凭据已过期 / Claim expired; confirmation was not committed.\n");
        output.accept("The 10-minute lifetime starts at issuance and is not extended by binding or confirmation.\n"
                + "十分钟从签发时开始，绑定或确认不延长。先完成密码验证，再签发新凭据、浏览器绑定、主机确认并激活。\n"
                + "Next / 下一步: issue " + view.mode() + "\n");
        return false;
    }

    private static boolean failure(ApiException failure, Consumer<String> output) {
        output.accept(failure.code().name() + ": " + failure.code().message() + "\n");
        output.accept("主机确认未完成，请检查领取引用及当前状态后明确重试；未自动授予管理员权限。\n");
        return false;
    }
}
