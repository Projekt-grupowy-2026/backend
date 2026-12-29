package pl.projektgrupowy.logistics;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Tag("integration")
class RestartDurabilityIntegrationTest {

    private static final DockerImageName POSTGIS_IMAGE =
            DockerImageName.parse("postgis/postgis:18-3.7").asCompatibleSubstituteFor("postgres");

    private static final String DISPATCHER_TOKEN = "durability-dispatcher-token";
    private static final String DRIVER_TOKEN = "durability-driver-token";

    @Test
    void shouldPreservePersistedRouteTripLocationAndEta_whenApplicationRestarts() throws Exception {
        try (var postgis = new PostgreSQLContainer(POSTGIS_IMAGE);
                var http = HttpClient.newHttpClient()) {
            postgis.start();

            UUID routeId;
            UUID tripId;
            JsonNode routeBeforeRestart;
            JsonNode tripBeforeRestart;
            JsonNode locationBeforeRestart;
            JsonNode etaBeforeRestart;

            // given: first application context creates route, assigns driver, starts trip, logs GPS, completes step 1
            try (ConfigurableApplicationContext context1 = startContext(postgis)) {
                int port1 = serverPort(context1);
                JsonMapper jsonMapper = context1.getBean(JsonMapper.class);
                Clock clock = context1.getBean(Clock.class);
                JdbcClient jdbcClient = context1.getBean(JdbcClient.class);

                HttpResponse<String> meResponse = sendGet(http, port1, "/api/v1/me", DRIVER_TOKEN);
                assertThat(meResponse.statusCode()).isEqualTo(200);

                HttpResponse<String> driversResponse = sendGet(http, port1, "/api/v1/drivers", DISPATCHER_TOKEN);
                assertThat(driversResponse.statusCode()).isEqualTo(200);
                String driverParticipantId = jsonMapper
                        .readTree(driversResponse.body())
                        .get(0)
                        .get("id")
                        .asString();

                Instant plannedStartAt =
                        clock.instant().minus(Duration.ofMinutes(15)).truncatedTo(ChronoUnit.SECONDS);
                HttpResponse<String> createRouteResponse =
                        sendPost(http, port1, "/api/v1/routes", DISPATCHER_TOKEN, """
                        {
                          "name": "Durability Loop",
                          "plannedStartAt": "%s",
                          "points": [
                            {
                              "pointType": "START",
                              "name": "Port A",
                              "location": { "latitude": 54.4070, "longitude": 18.6680 }
                            },
                            {
                              "pointType": "STOP",
                              "name": "Warehouse B",
                              "location": { "latitude": 51.7592, "longitude": 19.4550 },
                              "stopType": "UNLOADING",
                              "plannedDurationSeconds": 1800
                            },
                            {
                              "pointType": "END",
                              "name": "Port A",
                              "location": { "latitude": 54.4070, "longitude": 18.6680 }
                            }
                          ]
                        }
                        """.formatted(plannedStartAt));
                assertThat(createRouteResponse.statusCode()).isEqualTo(201);
                routeId = UUID.fromString(jsonMapper
                        .readTree(createRouteResponse.body())
                        .get("id")
                        .asString());

                HttpResponse<String> assignResponse = sendPost(
                        http, port1, "/api/v1/routes/" + routeId + "/assignments", DISPATCHER_TOKEN, """
                        { "driverParticipantId": "%s" }
                        """.formatted(
                                        driverParticipantId));
                assertThat(assignResponse.statusCode()).isEqualTo(201);
                tripId = UUID.fromString(
                        jsonMapper.readTree(assignResponse.body()).get("tripId").asString());

                HttpResponse<String> startTripResponse =
                        sendPost(http, port1, "/api/v1/trips/" + tripId + "/start", DRIVER_TOKEN, null);
                assertThat(startTripResponse.statusCode()).isEqualTo(200);

                Instant gpsRecordedAt = clock.instant().truncatedTo(ChronoUnit.SECONDS);
                HttpResponse<String> postLocationResponse =
                        sendPost(http, port1, "/api/v1/trips/" + tripId + "/locations", DRIVER_TOKEN, """
                        {
                          "recordedAt": "%s",
                          "position": { "latitude": 51.7592, "longitude": 19.4550 },
                          "speedKmh": 75.5,
                          "sharingState": "ENABLED"
                        }
                        """.formatted(
                                        gpsRecordedAt));
                assertThat(postLocationResponse.statusCode()).isEqualTo(201);

                HttpResponse<String> detailsResponse = sendGet(http, port1, "/api/v1/trips/" + tripId, DRIVER_TOKEN);
                assertThat(detailsResponse.statusCode()).isEqualTo(200);
                String step1Id = jsonMapper
                        .readTree(detailsResponse.body())
                        .get("steps")
                        .get(0)
                        .get("execution")
                        .get("stepId")
                        .asString();

                assertThat(sendPost(
                                        http,
                                        port1,
                                        "/api/v1/trips/" + tripId + "/steps/" + step1Id + "/start",
                                        DRIVER_TOKEN,
                                        null)
                                .statusCode())
                        .isEqualTo(200);
                assertThat(sendPost(
                                        http,
                                        port1,
                                        "/api/v1/trips/" + tripId + "/steps/" + step1Id + "/finish",
                                        DRIVER_TOKEN,
                                        null)
                                .statusCode())
                        .isEqualTo(200);

                awaitAllEventsCompleted(jdbcClient);

                routeBeforeRestart = readJson(http, jsonMapper, port1, "/api/v1/routes/" + routeId, DISPATCHER_TOKEN);
                tripBeforeRestart = readJson(http, jsonMapper, port1, "/api/v1/trips/" + tripId, DISPATCHER_TOKEN);
                locationBeforeRestart = readJson(
                        http, jsonMapper, port1, "/api/v1/trips/" + tripId + "/locations/latest", DISPATCHER_TOKEN);
                etaBeforeRestart =
                        readJson(http, jsonMapper, port1, "/api/v1/trips/" + tripId + "/eta", DISPATCHER_TOKEN);
            }

            // when: a brand-new application context boots against the same PostGIS database
            try (ConfigurableApplicationContext context2 = startContext(postgis)) {
                int port2 = serverPort(context2);
                JsonMapper jsonMapper = context2.getBean(JsonMapper.class);

                // then: route, assignment, trip, step execution statuses/timestamps, GPS, and ETA survive intact
                JsonNode routeAfterRestart =
                        readJson(http, jsonMapper, port2, "/api/v1/routes/" + routeId, DISPATCHER_TOKEN);
                JsonNode tripAfterRestart =
                        readJson(http, jsonMapper, port2, "/api/v1/trips/" + tripId, DISPATCHER_TOKEN);
                JsonNode locationAfterRestart = readJson(
                        http, jsonMapper, port2, "/api/v1/trips/" + tripId + "/locations/latest", DISPATCHER_TOKEN);
                JsonNode etaAfterRestart =
                        readJson(http, jsonMapper, port2, "/api/v1/trips/" + tripId + "/eta", DISPATCHER_TOKEN);

                assertThat(routeAfterRestart).isEqualTo(routeBeforeRestart);
                assertThat(tripAfterRestart).isEqualTo(tripBeforeRestart);
                assertThat(locationAfterRestart).isEqualTo(locationBeforeRestart);
                assertThat(etaAfterRestart).isEqualTo(etaBeforeRestart);

                assertThat(tripAfterRestart.get("trip").get("status").asString())
                        .isEqualTo("IN_PROGRESS");
                assertThat(tripAfterRestart.get("steps")).hasSize(3);
                assertThat(tripAfterRestart
                                .get("steps")
                                .get(0)
                                .get("execution")
                                .get("status")
                                .asString())
                        .isEqualTo("COMPLETED");
                assertThat(tripAfterRestart
                                .get("steps")
                                .get(0)
                                .get("execution")
                                .get("completedAt")
                                .isNull())
                        .isFalse();
                assertThat(locationAfterRestart.get("sharingState").asString()).isEqualTo("ENABLED");
                assertThat(etaAfterRestart).hasSize(3);
                assertThat(etaAfterRestart.get(0).get("delayStatus").asString()).isEqualTo("NOT_APPLICABLE");
                assertThat(etaAfterRestart.get(1).get("estimatedArrivalAt").isNull())
                        .isFalse();
            }
        }
    }

    private static ConfigurableApplicationContext startContext(PostgreSQLContainer postgis) {
        return new SpringApplicationBuilder(LogisticsApplication.class, DurabilityTestSecurityConfig.class)
                .web(WebApplicationType.SERVLET)
                .properties(
                        "spring.datasource.url=" + postgis.getJdbcUrl(),
                        "spring.datasource.username=" + postgis.getUsername(),
                        "spring.datasource.password=" + postgis.getPassword(),
                        "server.port=0",
                        "eta.scheduling-enabled=false")
                .run();
    }

    private static int serverPort(ConfigurableApplicationContext context) {
        Integer port = context.getEnvironment().getProperty("local.server.port", Integer.class);
        assertThat(port).isNotNull().isPositive();
        return port;
    }

    private static JsonNode readJson(HttpClient http, JsonMapper jsonMapper, int port, String path, String bearerToken)
            throws Exception {
        HttpResponse<String> response = sendGet(http, port, path, bearerToken);
        assertThat(response.statusCode()).isEqualTo(200);
        return jsonMapper.readTree(response.body());
    }

    private static HttpResponse<String> sendGet(HttpClient http, int port, String path, String bearerToken)
            throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + bearerToken)
                .GET()
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> sendPost(
            HttpClient http, int port, String path, String bearerToken, String jsonBody) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + bearerToken);
        if (jsonBody != null) {
            builder.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(jsonBody));
        } else {
            builder.POST(HttpRequest.BodyPublishers.noBody());
        }
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static void awaitAllEventsCompleted(JdbcClient jdbcClient) {
        Awaitility.await()
                .atMost(Duration.ofSeconds(10))
                .pollInterval(Duration.ofMillis(50))
                .untilAsserted(() -> {
                    long totalCount = jdbcClient
                            .sql("SELECT COUNT(*) FROM event_publication")
                            .query(Long.class)
                            .single();
                    long incompleteCount = jdbcClient
                            .sql("SELECT COUNT(*) FROM event_publication WHERE completion_date IS NULL")
                            .query(Long.class)
                            .single();
                    assertThat(totalCount).isGreaterThanOrEqualTo(4);
                    assertThat(incompleteCount).isZero();
                });
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class DurabilityTestSecurityConfig {

        @Bean
        JwtDecoder jwtDecoder() {
            return token -> switch (token) {
                case DISPATCHER_TOKEN ->
                    Jwt.withTokenValue(token)
                            .header("alg", "none")
                            .subject("durability-dispatcher-sub")
                            .claim("name", "Durability Dispatcher")
                            .claim("preferred_username", "dispatcher1")
                            .claim("realm_access", Map.of("roles", List.of("dispatcher")))
                            .issuedAt(Instant.EPOCH)
                            .expiresAt(Instant.parse("2099-01-01T00:00:00Z"))
                            .build();
                case DRIVER_TOKEN ->
                    Jwt.withTokenValue(token)
                            .header("alg", "none")
                            .subject("durability-driver-sub")
                            .claim("name", "Durability Driver")
                            .claim("preferred_username", "driver1")
                            .claim("realm_access", Map.of("roles", List.of("driver")))
                            .issuedAt(Instant.EPOCH)
                            .expiresAt(Instant.parse("2099-01-01T00:00:00Z"))
                            .build();
                default -> throw new BadJwtException("Unknown test token");
            };
        }
    }
}
