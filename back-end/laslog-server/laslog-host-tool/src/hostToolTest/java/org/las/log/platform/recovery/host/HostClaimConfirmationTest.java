package org.las.log.platform.recovery.host;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.platform.recovery.HostSecurity;
import org.las.log.platform.recovery.HostPlatformRecoveryService;

class HostClaimConfirmationTest {
    @Test void expiredClaimExplainsLocalDeadlineWithoutRequestingIdentityOrWritingHostEvidence() {
        var service = mock(HostPlatformRecoveryService.class);
        var host = mock(HostSecurity.class);
        UUID id = UUID.randomUUID(), subject = UUID.randomUUID();
        Instant expiry = Instant.parse("2026-11-01T13:59:04.323592Z");
        when(service.inspectHost(id)).thenReturn(new HostPlatformRecoveryService.HostView(id, "BOOTSTRAP", "BOUND",
                "http://127.0.0.1:9000", subject, expiry));
        var output = new StringBuilder();
        var prompted = new AtomicBoolean();
        boolean result = HostClaimConfirmation.run(service, host, id,
                Clock.fixed(Instant.parse("2026-11-01T13:59:51Z"), ZoneId.of("Asia/Shanghai")),
                output::append, prompt -> { prompted.set(true); return subject.toString(); });
        assertThat(result).isFalse();
        assertThat(prompted).isFalse();
        assertThat(output).contains("CLAIM_EXPIRED", "领取凭据已过期", "21:59:04", "Asia/Shanghai", "issue BOOTSTRAP");
        verify(service, never()).confirmHost(any(), any(), any(), any(), any());
        verifyNoInteractions(host);
    }
    @Test void expiryWhileTypingRejectsBeforeAnyHostEvidence() {
        var service = mock(HostPlatformRecoveryService.class); var host = mock(HostSecurity.class);
        UUID id = UUID.randomUUID(), subject = UUID.randomUUID();
        var clock = new MutableClock();
        when(service.inspectHost(id)).thenReturn(new HostPlatformRecoveryService.HostView(id, "BOOTSTRAP", "BOUND",
                "https://auth.example", subject, clock.instant().plusSeconds(1)));
        var output = new StringBuilder();
        assertThat(HostClaimConfirmation.run(service, host, id, clock, output::append, prompt -> {
            clock.time = clock.time.plusSeconds(1); return subject.toString();
        })).isFalse();
        assertThat(output).contains("CLAIM_EXPIRED");
        verify(service, never()).confirmHost(any(), any(), any(), any(), any());
        verifyNoInteractions(host);
    }
    @Test void expiryDuringAuthoritativeConfirmationIsExplainedWithoutRetry() {
        var service = mock(HostPlatformRecoveryService.class); var host = mock(HostSecurity.class);
        UUID id = UUID.randomUUID(), subject = UUID.randomUUID(); var clock = new MutableClock();
        when(host.operator()).thenReturn("fixture-host");
        when(service.inspectHost(id)).thenReturn(new HostPlatformRecoveryService.HostView(id, "BOOTSTRAP", "BOUND",
                "https://auth.example", subject, clock.instant().plusSeconds(1)));
        doAnswer(invocation -> { clock.time = clock.time.plusSeconds(1); throw new ApiException(ApiErrorCode.STATE_CONFLICT); })
                .when(service).confirmHost(id, "https://auth.example", subject, "fixture-host", host);
        var output = new StringBuilder();
        assertThat(HostClaimConfirmation.run(service, host, id, clock, output::append, prompt -> subject.toString())).isFalse();
        assertThat(output).contains("CLAIM_EXPIRED").doesNotContain("Host evidence committed");
        verify(service).confirmHost(id, "https://auth.example", subject, "fixture-host", host);
    }
    @Test void liveClaimStillRequiresExactSubjectAndExplicitAuthoritativeConfirmation() {
        var service = mock(HostPlatformRecoveryService.class); var host = mock(HostSecurity.class);
        UUID id = UUID.randomUUID(), subject = UUID.randomUUID(); var clock = new MutableClock();
        when(host.operator()).thenReturn("fixture-host");
        when(service.inspectHost(id)).thenReturn(new HostPlatformRecoveryService.HostView(id, "BOOTSTRAP", "BOUND",
                "https://auth.example", subject, clock.instant().plusSeconds(30)));
        var output = new StringBuilder();
        assertThat(HostClaimConfirmation.run(service, host, id, clock, output::append, prompt -> "wrong")).isFalse();
        verify(service, never()).confirmHost(any(), any(), any(), any(), any());
        assertThat(output).contains("IDENTITY_CONFIRMATION_REJECTED"); output.setLength(0);
        assertThat(HostClaimConfirmation.run(service, host, id, clock, output::append, prompt -> subject.toString())).isTrue();
        verify(service).confirmHost(id, "https://auth.example", subject, "fixture-host", host);
        assertThat(output).contains("Host evidence committed", "明确激活");
    }
    @Test void unrelatedConflictIsNotMisreportedAsExpiration() {
        var service = mock(HostPlatformRecoveryService.class); var host = mock(HostSecurity.class);
        UUID id = UUID.randomUUID(), subject = UUID.randomUUID(); var clock = new MutableClock();
        when(host.operator()).thenReturn("fixture-host");
        when(service.inspectHost(id)).thenReturn(new HostPlatformRecoveryService.HostView(id, "BOOTSTRAP", "BOUND",
                "https://auth.example", subject, clock.instant().plusSeconds(30)));
        doThrow(new ApiException(ApiErrorCode.STATE_CONFLICT)).when(service).confirmHost(id, "https://auth.example", subject, "fixture-host", host);
        var output = new StringBuilder();
        assertThat(HostClaimConfirmation.run(service, host, id, clock, output::append, prompt -> subject.toString())).isFalse();
        assertThat(output).contains("STATE_CONFLICT").doesNotContain("CLAIM_EXPIRED", "Host evidence committed");
    }
    private static final class MutableClock extends Clock {
        Instant time = Instant.parse("2026-11-01T13:59:03Z");
        @Override public Instant instant() { return time; }
        @Override public ZoneId getZone() { return ZoneId.of("Asia/Shanghai"); }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(time, zone); }
    }
}
