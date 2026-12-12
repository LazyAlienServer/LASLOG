package org.las.log.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.*;

/** The permissive probe controller/chain live only in test sources, never in the shipped application. */
@WebMvcTest(ApiContractTest.ContractController.class)
@Import({ApiContractTest.TestSecurity.class, ApiContractTest.ContractController.class,
        ApiExceptionHandler.class, ApiErrorWriter.class, RequestIdFilter.class})
class ApiContractTest {

    @Autowired
    MockMvc mvc;

    @Test
    void generatedRequestIdCorrelatesSuccessErrorAndHeadersWithoutEchoingInput() throws Exception {
        var success = mvc.perform(get("/api/v1/test/page").with(user("test"))
                        .header("X-Request-Id", "caller-controlled-id"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0]").value("item"))
                .andExpect(jsonPath("$.data.nextCursor").isEmpty())
                .andReturn();
        String id = success.getResponse().getHeader("X-Request-Id");
        assertThat(id).isNotEqualTo("caller-controlled-id").matches("[a-f0-9-]{36}");
        assertThat(success.getResponse().getContentAsString()).contains(id);
        var failure = mvc.perform(get("/api/v1/test/page?limit=0").with(user("test")))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andReturn();
        assertThat(failure.getResponse().getContentAsString()).contains(failure.getResponse().getHeader("X-Request-Id"));
    }

    @Test
    void authenticationAndCsrfFailuresUseSafeJsonRatherThanHtml() throws Exception {
        mvc.perform(get("/api/v1/test/page"))
                .andExpect(status().isUnauthorized()).andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.error.code").value("AUTHENTICATION_REQUIRED"))
                .andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(post("/api/v1/test/input").with(user("test"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"test\",\"count\":1}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ACCESS_DENIED"));
    }

    @Test
    void unknownFieldsMalformedJsonAndPrimitiveCoercionAreRejected() throws Exception {
        for (String body : List.of(
                "{\"name\":\"test\",\"count\":1,\"administrator\":true}",
                "{\"name\":\"test\",\"count\":\"1\"}",
                "{\"name\":\"test\",\"count\":1.5}",
                "{\"name\":\"test\",\"count\":null}",
                "{\"name\":\"test\",\"count\":1} {}", "{invalid")) {
            mvc.perform(post("/api/v1/test/input").with(user("test")).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
        }
    }

    @Test
    void fieldValidationDoesNotEchoRejectedValuesOrValidatorMessages() throws Exception {
        mvc.perform(post("/api/v1/test/input").with(user("test")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\",\"count\":1}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.fields[0].field").value("name"))
                .andExpect(jsonPath("$.error.fields[0].message").value("The field is invalid."))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("validator-secret"))));
    }

    @Test
    void etagPreconditionsPreserveHttpStatusAndDecimalPrecision() throws Exception {
        mvc.perform(get("/api/v1/test/version").with(user("test")))
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"v9007199254740993\""))
                .andExpect(header().exists("X-Request-Id")).andExpect(jsonPath("$.requestId").doesNotExist())
                .andExpect(jsonPath("$.data.version").value("9007199254740993"));
        mvc.perform(put("/api/v1/test/version").with(user("test")).with(csrf()))
                .andExpect(status().isPreconditionRequired());
        mvc.perform(put("/api/v1/test/version").with(user("test")).with(csrf()).header("If-Match", "\"v1\""))
                .andExpect(status().isPreconditionFailed()).andExpect(jsonPath("$.error.code").value("VERSION_CONFLICT"));
        mvc.perform(put("/api/v1/test/version").with(user("test")).with(csrf())
                        .header("If-Match", "\"v1\", \"v9007199254740993\""))
                .andExpect(status().isNoContent()).andExpect(content().string(""))
                .andExpect(header().exists("X-Request-Id"));
    }

    @Test
    void unexpectedFailuresAreNotLeakedAndMethodResponseRetainsAllowHeader() throws Exception {
        mvc.perform(get("/api/v1/test/failure").with(user("test")))
                .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("secret-token"))));
        mvc.perform(post("/api/v1/test/page").with(user("test")).with(csrf()))
                .andExpect(status().isMethodNotAllowed()).andExpect(header().exists("Allow"));
    }

    @Test
    void pageBoundaryRejectsOverflowAndAcceptsDeclaredMaximum() throws Exception {
        mvc.perform(get("/api/v1/test/page?limit=101").with(user("test"))).andExpect(status().isUnprocessableEntity());
        mvc.perform(get("/api/v1/test/page?limit=9999999999999999").with(user("test"))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/test/page?limit=100").with(user("test"))).andExpect(status().isOk());
    }

    @Test
    void ssoDependencyFailureUsesUnavailableEnvelopeNotAUserDenial() throws Exception {
        mvc.perform(get("/api/v1/test/sso-unavailable").with(user("test")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("SSO_STATE_UNAVAILABLE"))
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Configuration
    @EnableWebSecurity
    static class TestSecurity {
        @Bean
        SecurityFilterChain testChain(HttpSecurity http, ApiErrorWriter errors) throws Exception {
            return http.authorizeHttpRequests(a -> a.anyRequest().authenticated())
                    .exceptionHandling(e -> e.authenticationEntryPoint((request, response, exception) ->
                                    errors.write(request, response, ApiErrorCode.AUTHENTICATION_REQUIRED))
                            .accessDeniedHandler((request, response, exception) ->
                                    errors.write(request, response, ApiErrorCode.ACCESS_DENIED)))
                    .build();
        }
    }

    @RestController
    @RequestMapping("/api/v1/test")
    static class ContractController {
        @GetMapping("/page")
        ApiResponse<PageResponse<String>> page(@RequestParam(required = false) Integer limit, HttpServletRequest request) {
            PageParameters.of(limit, null);
            return ApiResponse.of(request, new PageResponse<>(List.of("item"), null));
        }

        @PostMapping("/input")
        ApiResponse<Input> input(@Valid @RequestBody Input body, HttpServletRequest request) {
            return ApiResponse.of(request, body);
        }

        @GetMapping("/version")
        ResponseEntity<ApiResponse<Version>> version(HttpServletRequest request) {
            var version = new ResourceVersion(9007199254740993L);
            return ResponseEntity.ok().eTag(version.etag()).body(ApiResponse.versioned(new Version(version.wireValue())));
        }

        @PutMapping("/version")
        ResponseEntity<Void> edit(@RequestHeader(name = "If-Match", required = false) String expected) {
            new ResourceVersion(9007199254740993L).requireIfMatch(expected);
            return ResponseEntity.noContent().build();
        }

        @GetMapping("/failure")
        String failure() {
            throw new IllegalStateException("secret-token");
        }

        @GetMapping("/sso-unavailable")
        String ssoUnavailable() {
            throw new org.las.log.identity.access.SsoStateUnavailableException();
        }
    }

    record Input(@NotBlank(message = "validator-secret") String name, int count) {
    }

    record Version(String version) {
    }
}
