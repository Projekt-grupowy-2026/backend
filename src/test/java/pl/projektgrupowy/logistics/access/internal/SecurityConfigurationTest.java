package pl.projektgrupowy.logistics.access.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.projektgrupowy.logistics.access.internal.KeycloakTestJwts.keycloakJwt;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.projektgrupowy.logistics.access.AuthenticatedParticipant;
import pl.projektgrupowy.logistics.access.CurrentParticipant;

@WebMvcTest(controllers = SecurityConfigurationTest.ProbeController.class)
@Import({
    SecurityConfiguration.class,
    SecurityContextCurrentParticipant.class,
    SecurityConfigurationTest.ProbeController.class
})
class SecurityConfigurationTest {

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void shouldReturnUnauthorized_whenRequestHasNoToken() {
        // when
        var result = mvc.get().uri("/probe/authenticated");

        // then
        assertThat(result)
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .headers()
                .hasValue(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        assertThat(result).bodyJson().isLenientlyEqualTo("""
                {
                  "status": 401,
                  "title": "Unauthorized",
                  "code": "UNAUTHORIZED"
                }
                """);
    }

    @Test
    void shouldAllowAnonymousAccess_whenCallingPublicHealthEndpoint() {
        // when
        var result = mvc.get().uri("/actuator/health");

        // then
        assertThat(result).hasStatusOk();
    }

    @Test
    void shouldReturnUnauthorized_whenCallingUnlistedEndpointWithoutToken() {
        // when
        var result = mvc.get().uri("/actuator/health-not-listed");

        // then
        assertThat(result)
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .headers()
                .hasValue(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        assertThat(result).bodyJson().isLenientlyEqualTo("""
                {
                  "status": 401,
                  "title": "Unauthorized",
                  "code": "UNAUTHORIZED"
                }
                """);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "driver on dispatcher endpoint, driver, 403",
        "client on dispatcher endpoint, client, 403",
        "token without application role, offline_access, 403",
        "dispatcher on dispatcher endpoint, dispatcher, 200"
    })
    void shouldEnforceDispatcherRole_whenCallingDispatcherEndpoint(String description, String realmRole, int status) {
        // when
        var result = mvc.get().uri("/probe/dispatcher").with(keycloakJwt("subject-1", realmRole));

        // then
        assertThat(result).hasStatus(status);
        if (status == HttpStatus.FORBIDDEN.value()) {
            assertThat(result)
                    .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                    .bodyJson()
                    .isLenientlyEqualTo("""
                            {
                              "status": 403,
                              "title": "Forbidden",
                              "code": "FORBIDDEN"
                            }
                            """);
        }
    }

    @Test
    void shouldExposeSubjectAndRoles_whenRequestHasValidToken() {
        // when
        var result = mvc.get().uri("/probe/authenticated").with(keycloakJwt("driver-subject", "driver"));

        // then
        assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "subject": "driver-subject",
                  "roles": ["DRIVER"]
                }
                """);
    }

    @RestController
    static class ProbeController {

        private final CurrentParticipant currentParticipant;

        ProbeController(CurrentParticipant currentParticipant) {
            this.currentParticipant = currentParticipant;
        }

        @GetMapping("/probe/authenticated")
        AuthenticatedParticipant authenticated() {
            return currentParticipant.get();
        }

        @GetMapping({"/actuator/health", "/actuator/health-not-listed"})
        String health() {
            return "UP";
        }

        @GetMapping("/probe/dispatcher")
        @PreAuthorize("hasRole('DISPATCHER')")
        String dispatcherOnly() {
            return "ok";
        }
    }
}
