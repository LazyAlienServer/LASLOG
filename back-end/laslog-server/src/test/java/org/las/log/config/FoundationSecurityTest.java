package org.las.log.config;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.las.log.api.ApiErrorWriter;
import org.las.log.api.RequestIdFilter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(FoundationSecurityTest.ProbeController.class)
@Import({FoundationSecurityConfiguration.class, FoundationSecurityTest.ProbeController.class,
        ApiErrorWriter.class, RequestIdFilter.class})
class FoundationSecurityTest {

    @Autowired
    MockMvc mvc;

    @Test
    void readinessAndLivenessAreTheOnlyAnonymousProbePaths() throws Exception {
        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/probe")).andExpect(status().isUnauthorized());
    }

    @Test
    void evenAnAuthenticatedAdministratorHasNoUndesignedBusinessAccess() throws Exception {
        mvc.perform(get("/api/v1/probe").with(user("admin").roles("ADMIN")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/probe").with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    void browserMutationWithoutCsrfIsRejected() throws Exception {
        mvc.perform(post("/api/v1/probe").with(user("test")))
                .andExpect(status().isForbidden());
    }

    @RestController
    static class ProbeController {
        @GetMapping({"/actuator/health/readiness", "/actuator/health/liveness", "/actuator/health", "/api/v1/probe"})
        String getProbe() {
            return "probe";
        }

        @PostMapping("/api/v1/probe")
        String postProbe() {
            return "probe";
        }
    }
}
