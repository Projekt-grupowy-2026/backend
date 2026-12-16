package pl.projektgrupowy.logistics.access.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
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
        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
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

    private static RequestPostProcessor keycloakJwt(String subject, String realmRole) {
        return jwt().jwt(token -> token.subject(subject).claim("realm_access", Map.of("roles", List.of(realmRole))))
                .authorities(new KeycloakRealmRoleConverter());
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

        @GetMapping("/probe/dispatcher")
        @PreAuthorize("hasRole('DISPATCHER')")
        String dispatcherOnly() {
            return "ok";
        }
    }
}
