package org.las.log.platform.entry;

import static org.assertj.core.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class EntryRuntimePolicyTest {
    @Test void disabledOnboardingRegistersNoBusinessServiceOrController() {
        new ApplicationContextRunner().withUserConfiguration(EntryRuntimeConfiguration.class)
                .run(context->assertThat(context).hasNotFailed().doesNotHaveBean(PlatformEntryService.class).doesNotHaveBean(EntryController.class));
    }
    @Test void enablingOnboardingWithoutBffOrServiceAccessCannotSelectPermissiveFallback() {
        new ApplicationContextRunner().withUserConfiguration(EntryRuntimeConfiguration.class,org.las.log.config.OnboardingArtifactGuard.class)
                .withPropertyValues("laslog.onboarding.enabled=true")
                .run(context->assertThat(context).hasFailed());
    }
}
