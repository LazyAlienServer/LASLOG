package org.las.log.identity.bff;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.net.URI;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.las.log.identity.session.sdk.CustodyRevocationWorker;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class BffPolicyTest {
    @Test
    void disabledRuntimeDoesNotImportSdkOrOpenControllers() {
        new ApplicationContextRunner()
                .withUserConfiguration(BffRuntimeConfiguration.class)
                .run(
                        context -> {
                            assertThat(context)
                                    .hasNotFailed()
                                    .doesNotHaveBean(CsrfController.class)
                                    .doesNotHaveBean(SecurityWorkScheduler.class)
                                    .doesNotHaveBean(
                                            org.las.sso.client.LasSsoSessionController.class);
                        });
    }

    @Test
    void enablingWithoutCompleteReviewedInputsFailsStartupWithoutDefaultClient() {
        new ApplicationContextRunner()
                .withUserConfiguration(BffRuntimeConfiguration.class)
                .withPropertyValues("laslog.sso.enabled=true")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void foundationArtifactCannotEnableUnpackagedBff() {
        var loader =
                new org.springframework.boot.test.context.FilteredClassLoader(
                        BffRuntimeConfiguration.class);
        new ApplicationContextRunner()
                .withClassLoader(loader)
                .withUserConfiguration(org.las.log.config.BffArtifactGuard.class)
                .withPropertyValues("laslog.sso.enabled=true")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void publicOriginMustBeHttpsWithoutCredentialsOrHostDerivedCallback() {
        for (String origin :
                new String[] {
                    "http://127.0.0.1:3000",
                    "https://log.example/",
                    "https://log.example/base",
                    "https://user:secret@log.example"
                }) {
            assertThatThrownBy(() -> policy(origin)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(policy("https://log.example").callback())
                .isEqualTo("https://log.example/login/oauth2/code/las-sso");
        assertThat(policy("https://log.example").toString()).doesNotContain("fixture-secret");
    }

    @Test
    void securityWorkHasFiniteBatchAndNoConcurrentTick() throws Exception {
        var worker = mock(CustodyRevocationWorker.class);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(worker.runOne())
                .thenAnswer(
                        call -> {
                            entered.countDown();
                            release.await(5, TimeUnit.SECONDS);
                            return true;
                        });
        var scheduler = new SecurityWorkScheduler(worker, policy("https://log.example"));
        try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var first = executor.submit(scheduler::runBatch);
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(scheduler.runBatch()).isZero();
            release.countDown();
            assertThat(first.get(5, TimeUnit.SECONDS)).isEqualTo(2);
        } finally {
            scheduler.destroy();
        }
        verify(worker, times(2)).runOne();
    }

    @Test
    void initialResultSubmissionFailureRetainsEncryptedRetryWithoutRepeatingAcceptedSink()
            throws Exception {
        var sink = mock(org.las.sso.client.LasSsoRevocationTaskSink.class);
        doThrow(new org.las.log.identity.session.SecurityStateException())
                .doNothing()
                .when(sink)
                .submit(any(), eq("known-refresh"), eq("refresh_token"));
        var code =
                new AuthorizationResultCustody(
                        new org.las.log.identity.session.SecurityStateProperties(
                                true,
                                "fixture",
                                java.util.Map.of(
                                        "fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")),
                        sink);
        var registration =
                org.springframework.security.oauth2.client.registration.ClientRegistration
                        .withRegistrationId("las-sso")
                        .clientId("fixture")
                        .clientSecret("fixture-secret")
                        .authorizationGrantType(
                                org.springframework.security.oauth2.core.AuthorizationGrantType
                                        .AUTHORIZATION_CODE)
                        .redirectUri("https://log.example/callback")
                        .authorizationUri("https://auth.example/authorize")
                        .tokenUri("https://auth.example/token")
                        .build();
        var request =
                new org.springframework.mock.web.MockHttpServletRequest(
                        "GET", "/login/oauth2/code/las-sso");
        code.doFilter(
                request,
                new org.springframework.mock.web.MockHttpServletResponse(),
                (req, res) ->
                        code.received(
                                registration,
                                new org.las.log.identity.session.TokenSnapshot(
                                        new org.las.log.identity.session.TokenSnapshot.Token(
                                                "known-access", java.time.Instant.now(), null),
                                        new org.las.log.identity.session.TokenSnapshot.Token(
                                                "known-refresh", java.time.Instant.now(), null),
                                        Set.of())));
        code.recover(1);
        code.recover(1);
        verify(sink, times(2)).submit(registration, "known-refresh", "refresh_token");
    }

    @Test
    void blockedBrowserCleanupNeverStopsKnownTokenWorkerAndTicksDoNotOverlap() throws Exception {
        var worker = mock(CustodyRevocationWorker.class);
        when(worker.runOne()).thenReturn(true, false);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var browser =
                new BrowserSecurityCleanupScheduler(
                        () -> {
                            entered.countDown();
                            try {
                                release.await(5, TimeUnit.SECONDS);
                            } catch (InterruptedException interrupted) {
                                Thread.currentThread().interrupt();
                            }
                            throw new org.las.log.identity.session.SecurityStateException();
                        },
                        Duration.ofSeconds(10));
        var scheduler = new SecurityWorkScheduler(worker, policy("https://log.example"));
        try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var blocked = executor.submit(browser::runBatch);
            try {
                assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
                assertThat(browser.runBatch()).isZero();
                assertThat(scheduler.runBatch()).isOne();
                verify(worker, times(2)).runOne();
            } finally {
                release.countDown();
            }
            assertThatThrownBy(() -> blocked.get(5, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(org.las.log.identity.session.SecurityStateException.class);
        } finally {
            browser.destroy();
            scheduler.destroy();
        }
    }

    private static BffProperties policy(String origin) {
        return new BffProperties(
                true,
                URI.create(origin),
                URI.create("https://auth.example"),
                "fixture",
                "fixture-secret",
                URI.create("https://auth.example/authorize"),
                URI.create("https://auth.example/token"),
                URI.create("https://auth.example/jwks"),
                URI.create("https://auth.example/logout"),
                URI.create("https://auth.example/revoke"),
                Set.of("openid"),
                Duration.ofSeconds(2),
                Duration.ofMinutes(1),
                Duration.ofSeconds(10),
                2,
                null,
                null,
                null);
    }
}
