package pl.projektgrupowy.logistics.access.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.projektgrupowy.logistics.access.internal.KeycloakTestJwts.keycloakJwt;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import pl.projektgrupowy.logistics.testsupport.WebSliceTest;

@WebSliceTest(CurrentParticipantController.class)
class CurrentParticipantControllerTest {

    @Autowired
    private MockMvcTester mvc;

    @Test
    void shouldReturnUnauthorized_whenRequestHasNoToken() {
        // when
        var result = mvc.get().uri("/api/v1/me");

        // then
        assertThat(result)
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .headers()
                .hasValue(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        assertThat(result).bodyJson().isLenientlyEqualTo("""
                {
                  "status": 401,
                  "code": "UNAUTHORIZED"
                }
                """);
    }

    @Test
    void shouldReturnSubjectAndRoles_whenRequestHasValidToken() {
        // when
        var result =
                mvc.get().uri("/api/v1/me").with(keycloakJwt("dispatcher-subject", "dispatcher", "offline_access"));

        // then
        assertThat(result).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {
                  "subject": "dispatcher-subject",
                  "roles": ["DISPATCHER"]
                }
                """);
    }
}
