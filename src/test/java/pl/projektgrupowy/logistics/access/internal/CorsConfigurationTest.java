package pl.projektgrupowy.logistics.access.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

class CorsConfigurationTest {

    @Nested
    @WebMvcTest(CurrentParticipantController.class)
    @Import({SecurityConfiguration.class, SecurityContextCurrentParticipant.class})
    class DefaultProfile {

        @Autowired
        private MockMvcTester mvc;

        @MockitoBean
        private JwtDecoder jwtDecoder;

        @Test
        void shouldRejectCorsPreflight_whenRunningUnderDefaultProfile() {
            // when
            var result = mvc.options()
                    .uri("/api/v1/me")
                    .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                    .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET");

            // then
            assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        }
    }

    @Nested
    @ActiveProfiles("local")
    @WebMvcTest(CurrentParticipantController.class)
    @Import({SecurityConfiguration.class, SecurityContextCurrentParticipant.class})
    class LocalProfile {

        @Autowired
        private MockMvcTester mvc;

        @MockitoBean
        private JwtDecoder jwtDecoder;

        @ParameterizedTest(name = "{0}")
        @CsvSource({"Vite dev server, http://localhost:5173", "React dev server, http://localhost:3000"})
        void shouldAllowCorsPreflight_whenOriginIsAllowedInLocalProfile(String description, String origin) {
            // when
            var result = mvc.options()
                    .uri("/api/v1/me")
                    .header(HttpHeaders.ORIGIN, origin)
                    .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                    .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization, Content-Type");

            // then
            assertThat(result).hasStatusOk().headers().hasValue(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, origin);
        }

        @Test
        void shouldRejectCorsPreflight_whenOriginIsNotAllowedInLocalProfile() {
            // when
            var result = mvc.options()
                    .uri("/api/v1/me")
                    .header(HttpHeaders.ORIGIN, "https://evil.example")
                    .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET");

            // then
            assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        }
    }
}
