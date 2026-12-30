package pl.projektgrupowy.logistics.access.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.projektgrupowy.logistics.access.internal.KeycloakTestJwts.keycloakJwt;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springdoc.core.properties.SwaggerUiOAuthProperties;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springdoc.webmvc.ui.SwaggerConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import pl.projektgrupowy.logistics.OpenApiConfiguration;

class OpenApiExposureTest {

    @Nested
    @WebMvcTest(CurrentParticipantController.class)
    @Import({SecurityConfiguration.class, SecurityContextCurrentParticipant.class})
    @ImportAutoConfiguration({
        SpringDocConfiguration.class,
        SpringDocConfigProperties.class,
        SpringDocWebMvcConfiguration.class,
        SwaggerConfig.class,
        SwaggerUiConfigProperties.class,
        SwaggerUiOAuthProperties.class
    })
    class DefaultProfile {

        @Autowired
        private MockMvcTester mvc;

        @MockitoBean
        private JwtDecoder jwtDecoder;

        @ParameterizedTest(name = "{0}")
        @CsvSource({
            "OpenAPI JSON, /v3/api-docs",
            "Swagger UI entry point, /swagger-ui.html",
            "Swagger UI page, /swagger-ui/index.html"
        })
        void shouldReturnUnauthorized_whenRequestingOpenApiEndpointWithoutToken(String description, String path) {
            // when
            var result = mvc.get().uri(path);

            // then
            assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
            "OpenAPI JSON, /v3/api-docs",
            "Swagger UI entry point, /swagger-ui.html",
            "Swagger UI page, /swagger-ui/index.html"
        })
        void shouldReturnNotFound_whenRequestingOpenApiEndpointWithValidToken(String description, String path) {
            // when
            var result = mvc.get().uri(path).with(keycloakJwt("dispatcher-subject", "dispatcher"));

            // then
            assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        }
    }

    @Nested
    @ActiveProfiles("local")
    @WebMvcTest(CurrentParticipantController.class)
    @Import({SecurityConfiguration.class, SecurityContextCurrentParticipant.class, OpenApiConfiguration.class})
    @ImportAutoConfiguration({
        SpringDocConfiguration.class,
        SpringDocConfigProperties.class,
        SpringDocWebMvcConfiguration.class,
        SwaggerConfig.class,
        SwaggerUiConfigProperties.class,
        SwaggerUiOAuthProperties.class
    })
    class LocalProfile {

        @Autowired
        private MockMvcTester mvc;

        @MockitoBean
        private JwtDecoder jwtDecoder;

        @Test
        void shouldReturnOpenApiDocument_whenRequestingApiDocsAnonymously() {
            // when
            var result = mvc.get().uri("/v3/api-docs");

            // then
            assertThat(result).hasStatusOk().bodyText().contains("\"openapi\"", "/api/v1/me");
        }

        @Test
        void shouldIncludeApiMetadataAndBearerSecurityScheme_whenRequestingApiDocsInLocalProfile() {
            // when
            var result = mvc.get().uri("/v3/api-docs");

            // then
            assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                    {
                      "info": {
                        "title": "Logistics Backend API",
                        "version": "1.6.0",
                        "description": "REST API for route planning, driver assignments, live GPS tracking, and ETA calculation."
                      },
                      "security": [
                        { "bearerAuth": [] }
                      ],
                      "components": {
                        "securitySchemes": {
                          "bearerAuth": {
                            "type": "http",
                            "scheme": "bearer",
                            "bearerFormat": "JWT"
                          }
                        }
                      }
                    }
                    """);
        }

        @Test
        void shouldReturnSwaggerUi_whenRequestingSwaggerUiIndexAnonymously() {
            // when
            var result = mvc.get().uri("/swagger-ui/index.html");

            // then
            assertThat(result).hasStatusOk();
        }

        @Test
        void shouldRedirectToSwaggerUi_whenRequestingSwaggerUiHtmlAnonymously() {
            // when
            var result = mvc.get().uri("/swagger-ui.html");

            // then
            assertThat(result).hasStatus(HttpStatus.FOUND).hasRedirectedUrl("/swagger-ui/index.html");
        }

        @Test
        void shouldStillRequireAuthentication_whenRequestingProtectedEndpointInLocalProfile() {
            // when
            var result = mvc.get().uri("/api/v1/me");

            // then
            assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        }
    }
}
