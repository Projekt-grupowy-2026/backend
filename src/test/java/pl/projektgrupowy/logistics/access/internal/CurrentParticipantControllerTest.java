package pl.projektgrupowy.logistics.access.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.projektgrupowy.logistics.access.internal.KeycloakTestJwts.keycloakJwt;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@WebMvcTest(CurrentParticipantController.class)
@Import({SecurityConfiguration.class, SecurityContextCurrentParticipant.class})
class CurrentParticipantControllerTest {

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void shouldReturnUnauthorized_whenRequestHasNoToken() {
        // when
        var result = mvc.get().uri("/api/v1/me");

        // then
        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void shouldReturnSubjectAndRoles_whenRequestHasValidToken() {
        // when
        var result =
                mvc.get().uri("/api/v1/me").with(keycloakJwt("dispatcher-subject", "dispatcher", "offline_access"));

        // then
        assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "subject": "dispatcher-subject",
                  "roles": ["DISPATCHER"]
                }
                """);
    }
}
