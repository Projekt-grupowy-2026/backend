package pl.projektgrupowy.logistics;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.projektgrupowy.logistics.testsupport.TestJwts.keycloakJwt;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.access.ParticipantResolver;
import pl.projektgrupowy.logistics.access.ParticipantRole;
import pl.projektgrupowy.logistics.testsupport.ApplicationIntegrationTest;

@ApplicationIntegrationTest
@AutoConfigureMockMvc
class MvpAuthorizationIsolationIntegrationTest {

    private static final String DISPATCHER_SUB = "dispatcher-1-sub";
    private static final String DRIVER_1_SUB = "driver-1-sub";
    private static final String DRIVER_2_SUB = "driver-2-sub";
    private static final String CLIENT_1_SUB = "client-1-sub";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private ParticipantResolver participantResolver;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private Clock clock;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "health root, /actuator/health",
        "liveness probe, /actuator/health/liveness",
        "readiness probe, /actuator/health/readiness"
    })
    void shouldAllowUnauthenticatedAccess_whenCallingPublicHealthProbes(String description, String path) {
        // when
        var result = mvc.get().uri(path).exchange();

        // then
        assertThat(result).hasStatusOk();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "dispatcher, dispatcher-1-sub, dispatcher, DISPATCHER",
        "driver, driver-1-sub, driver, DRIVER",
        "client, client-1-sub, client, CLIENT"
    })
    void shouldReturnOwnIdentity_whenAuthenticatedUserCallsMe(
            String description, String subject, String realmRole, String expectedRole) {
        // when
        var result = mvc.get()
                .uri("/api/v1/me")
                .with(keycloakJwt(subject, realmRole))
                .exchange();

        // then
        assertThat(result).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {
                  "subject": "%s",
                  "roles": ["%s"]
                }
                """.formatted(subject, expectedRole));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("allProtectedEndpointCases")
    void shouldReturnUnauthorized_whenUnauthenticatedCallerAccessesProtectedEndpoints(
            String description, HttpMethod method, String pathTemplate, String jsonBody) {
        // given: synthetic UUIDs suffice because authentication fails before route or trip resolution
        Fixtures fixtures = randomFixtures();
        String uri = resolvePath(pathTemplate, fixtures);

        // when
        var result = buildRequest(method, uri, resolveBody(jsonBody, fixtures)).exchange();

        // then
        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("dispatcherOnlyEndpointCases")
    void shouldDenyDriversAndClients_whenCallingDispatcherOnlyEndpoints(
            String description, HttpMethod method, String pathTemplate, String jsonBody) {
        // given
        Fixtures fixtures = setupFixtures();
        String uri = resolvePath(pathTemplate, fixtures);
        String body = resolveBody(jsonBody, fixtures);

        // when & then
        assertThat(buildRequest(method, uri, body)
                        .with(keycloakJwt(DRIVER_1_SUB, "driver"))
                        .exchange())
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(buildRequest(method, uri, body)
                        .with(keycloakJwt(DRIVER_2_SUB, "driver"))
                        .exchange())
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(buildRequest(method, uri, body)
                        .with(keycloakJwt(CLIENT_1_SUB, "client"))
                        .exchange())
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("driverTripMutationEndpointCases")
    void shouldDenyDispatcherClientAndOtherDriver_whenCallingDriverTripEndpoints(
            String description, HttpMethod method, String pathTemplate, String jsonBody) {
        // given
        Fixtures fixtures = setupFixtures();
        String uri = resolvePath(pathTemplate, fixtures);
        String body = resolveBody(jsonBody, fixtures);

        // when & then
        assertThat(buildRequest(method, uri, body)
                        .with(keycloakJwt(DISPATCHER_SUB, "dispatcher"))
                        .exchange())
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(buildRequest(method, uri, body)
                        .with(keycloakJwt(CLIENT_1_SUB, "client"))
                        .exchange())
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(buildRequest(method, uri, body)
                        .with(keycloakJwt(DRIVER_2_SUB, "driver"))
                        .exchange())
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void shouldEnforceDriverRoutesIsolation_whenDifferentRolesAndDriversRequestRoutes() {
        // given
        Fixtures fixtures = setupFixtures();
        UUID secondRouteId = createRoute("Driver 2 route");
        assignRouteAndGetTripId(secondRouteId, fixtures.driver2Id());

        // when & then: dispatcher and client are forbidden
        assertThat(mvc.get()
                        .uri("/api/v1/driver/routes")
                        .with(keycloakJwt(DISPATCHER_SUB, "dispatcher"))
                        .exchange())
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(mvc.get()
                        .uri("/api/v1/driver/routes")
                        .with(keycloakJwt(CLIENT_1_SUB, "client"))
                        .exchange())
                .hasStatus(HttpStatus.FORBIDDEN);

        // when & then: each driver sees only their own assigned route
        var driver1Routes = mvc.get()
                .uri("/api/v1/driver/routes")
                .with(keycloakJwt(DRIVER_1_SUB, "driver"))
                .exchange();
        assertThat(driver1Routes)
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.items.length()")
                .isEqualTo(1);
        assertThat(driver1Routes)
                .bodyJson()
                .extractingPath("$.items[0].route.id")
                .isEqualTo(fixtures.assignedRouteId().toString());

        var driver2Routes = mvc.get()
                .uri("/api/v1/driver/routes")
                .with(keycloakJwt(DRIVER_2_SUB, "driver"))
                .exchange();
        assertThat(driver2Routes)
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.items.length()")
                .isEqualTo(1);
        assertThat(driver2Routes)
                .bodyJson()
                .extractingPath("$.items[0].route.id")
                .isEqualTo(secondRouteId.toString());
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "dispatcher allowed, dispatcher-1-sub, dispatcher, 200",
        "owning driver allowed, driver-1-sub, driver, 200",
        "other driver denied, driver-2-sub, driver, 403",
        "client denied, client-1-sub, client, 403"
    })
    void shouldEnforceSharedTripDetailsPolicy_whenDifferentRolesAndDriversReadTrip(
            String description, String subject, String role, int expectedStatus) {
        // given
        Fixtures fixtures = setupFixtures();

        // when
        var result = mvc.get()
                .uri("/api/v1/trips/{tripId}", fixtures.tripId())
                .with(keycloakJwt(subject, role))
                .exchange();

        // then
        assertThat(result).hasStatus(expectedStatus);
    }

    @Test
    void shouldAllowAuthorizedCalls_whenDispatcherAndOwningDriverCallEndpoints() {
        // given
        Fixtures fixtures = setupFixtures();
        var dispatcherJwt = keycloakJwt(DISPATCHER_SUB, "dispatcher");
        var driver1Jwt = keycloakJwt(DRIVER_1_SUB, "driver");

        // when & then: dispatcher endpoints succeed
        assertThat(mvc.get().uri("/api/v1/drivers").with(dispatcherJwt).exchange())
                .hasStatusOk();
        assertThat(mvc.get().uri("/api/v1/routes").with(dispatcherJwt).exchange())
                .hasStatusOk();
        assertThat(mvc.get()
                        .uri("/api/v1/routes/{routeId}", fixtures.draftRouteId())
                        .with(dispatcherJwt)
                        .exchange())
                .hasStatusOk();
        assertThat(mvc.put()
                        .uri("/api/v1/routes/{routeId}", fixtures.draftRouteId())
                        .with(dispatcherJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(routePayload("Updated Draft Route"))
                        .exchange())
                .hasStatusOk();
        assertThat(mvc.delete()
                        .uri("/api/v1/routes/{routeId}", fixtures.draftRouteId())
                        .with(dispatcherJwt)
                        .exchange())
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(mvc.get().uri("/api/v1/trips").with(dispatcherJwt).exchange())
                .hasStatusOk();
        assertThat(mvc.get()
                        .uri("/api/v1/trips/{tripId}/locations/latest", fixtures.tripId())
                        .with(dispatcherJwt)
                        .exchange())
                .hasStatusOk();
        assertThat(mvc.get()
                        .uri("/api/v1/trips/{tripId}/eta", fixtures.tripId())
                        .with(dispatcherJwt)
                        .exchange())
                .hasStatusOk();

        // when & then: owning driver endpoints succeed
        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/locations", fixtures.tripId())
                        .with(driver1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(locationPayload(clock.instant().truncatedTo(ChronoUnit.SECONDS)))
                        .exchange())
                .hasStatus(HttpStatus.CREATED);
        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/steps/{stepId}/start", fixtures.tripId(), fixtures.stepId())
                        .with(driver1Jwt)
                        .exchange())
                .hasStatusOk();
        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/steps/{stepId}/finish", fixtures.tripId(), fixtures.stepId())
                        .with(driver1Jwt)
                        .exchange())
                .hasStatusOk();
        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/finish", fixtures.tripId())
                        .with(driver1Jwt)
                        .exchange())
                .hasStatusOk();
    }

    private static Stream<Arguments> allProtectedEndpointCases() {
        return Stream.concat(
                Stream.of(
                        Arguments.of("GET /api/v1/me", HttpMethod.GET, "/api/v1/me", null),
                        Arguments.of("GET /api/v1/driver/routes", HttpMethod.GET, "/api/v1/driver/routes", null),
                        Arguments.of("GET /api/v1/trips/{tripId}", HttpMethod.GET, "/api/v1/trips/{tripId}", null)),
                Stream.concat(dispatcherOnlyEndpointCases(), driverTripMutationEndpointCases()));
    }

    private static Stream<Arguments> dispatcherOnlyEndpointCases() {
        return Stream.of(
                Arguments.of("GET /api/v1/drivers", HttpMethod.GET, "/api/v1/drivers", null),
                Arguments.of("GET /api/v1/routes", HttpMethod.GET, "/api/v1/routes", null),
                Arguments.of("POST /api/v1/routes", HttpMethod.POST, "/api/v1/routes", "{ROUTE_PAYLOAD}"),
                Arguments.of("GET /api/v1/routes/{routeId}", HttpMethod.GET, "/api/v1/routes/{draftRouteId}", null),
                Arguments.of(
                        "PUT /api/v1/routes/{routeId}",
                        HttpMethod.PUT,
                        "/api/v1/routes/{draftRouteId}",
                        "{ROUTE_PAYLOAD}"),
                Arguments.of(
                        "DELETE /api/v1/routes/{routeId}", HttpMethod.DELETE, "/api/v1/routes/{draftRouteId}", null),
                Arguments.of(
                        "POST /api/v1/routes/{routeId}/assignments",
                        HttpMethod.POST,
                        "/api/v1/routes/{draftRouteId}/assignments",
                        "{ASSIGN_PAYLOAD}"),
                Arguments.of("GET /api/v1/trips", HttpMethod.GET, "/api/v1/trips", null),
                Arguments.of(
                        "GET /api/v1/trips/{tripId}/locations/latest",
                        HttpMethod.GET,
                        "/api/v1/trips/{tripId}/locations/latest",
                        null),
                Arguments.of("GET /api/v1/trips/{tripId}/eta", HttpMethod.GET, "/api/v1/trips/{tripId}/eta", null));
    }

    private static Stream<Arguments> driverTripMutationEndpointCases() {
        return Stream.of(
                Arguments.of(
                        "POST /api/v1/trips/{tripId}/start", HttpMethod.POST, "/api/v1/trips/{tripId}/start", null),
                Arguments.of(
                        "POST /api/v1/trips/{tripId}/finish", HttpMethod.POST, "/api/v1/trips/{tripId}/finish", null),
                Arguments.of(
                        "POST /api/v1/trips/{tripId}/steps/{stepId}/start",
                        HttpMethod.POST,
                        "/api/v1/trips/{tripId}/steps/{stepId}/start",
                        null),
                Arguments.of(
                        "POST /api/v1/trips/{tripId}/steps/{stepId}/finish",
                        HttpMethod.POST,
                        "/api/v1/trips/{tripId}/steps/{stepId}/finish",
                        null),
                Arguments.of(
                        "POST /api/v1/trips/{tripId}/locations",
                        HttpMethod.POST,
                        "/api/v1/trips/{tripId}/locations",
                        "{LOCATION_PAYLOAD}"));
    }

    private MockMvcRequestBuilder buildRequest(HttpMethod method, String uri, String body) {
        MockMvcRequestBuilder builder = mvc.method(method).uri(uri);
        if (body != null) {
            builder = builder.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return builder;
    }

    private String resolvePath(String template, Fixtures fixtures) {
        return template.replace("{draftRouteId}", fixtures.draftRouteId().toString())
                .replace("{tripId}", fixtures.tripId().toString())
                .replace("{stepId}", fixtures.stepId().toString());
    }

    private String resolveBody(String placeholder, Fixtures fixtures) {
        if (placeholder == null) {
            return null;
        }
        return switch (placeholder) {
            case "{ROUTE_PAYLOAD}" -> routePayload("Matrix Route");
            case "{ASSIGN_PAYLOAD}" -> """
                    { "driverParticipantId": "%s" }
                    """.formatted(fixtures.driver1Id());
            case "{LOCATION_PAYLOAD}" -> locationPayload(clock.instant().truncatedTo(ChronoUnit.SECONDS));
            default -> throw new IllegalArgumentException("Unknown placeholder: " + placeholder);
        };
    }

    private static Fixtures randomFixtures() {
        return new Fixtures(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID());
    }

    private Fixtures setupFixtures() {
        ParticipantId driver1 = participantResolver.resolveOrCreate(DRIVER_1_SUB, "Driver One", ParticipantRole.DRIVER);
        ParticipantId driver2 = participantResolver.resolveOrCreate(DRIVER_2_SUB, "Driver Two", ParticipantRole.DRIVER);
        participantResolver.resolveOrCreate(CLIENT_1_SUB, "Client One", ParticipantRole.CLIENT);

        UUID assignedRouteId = createRoute("Assigned Route");
        UUID draftRouteId = createRoute("Draft Route");
        UUID tripId = assignRouteAndGetTripId(assignedRouteId, driver1.value());
        UUID stepId = getFirstStepId(tripId);

        RequestPostProcessor driver1Jwt = keycloakJwt(DRIVER_1_SUB, "driver");
        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/start", tripId)
                        .with(driver1Jwt)
                        .exchange())
                .hasStatusOk();
        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/locations", tripId)
                        .with(driver1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(locationPayload(clock.instant().minusSeconds(5).truncatedTo(ChronoUnit.SECONDS)))
                        .exchange())
                .hasStatus(HttpStatus.CREATED);

        return new Fixtures(driver1.value(), driver2.value(), assignedRouteId, draftRouteId, tripId, stepId);
    }

    private UUID createRoute(String name) {
        var created = mvc.post()
                .uri("/api/v1/routes")
                .with(keycloakJwt(DISPATCHER_SUB, "dispatcher"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(routePayload(name))
                .exchange();
        assertThat(created).hasStatus(HttpStatus.CREATED);
        String location = created.getResponse().getHeader("Location");
        return UUID.fromString(location.substring("/api/v1/routes/".length()));
    }

    private UUID assignRouteAndGetTripId(UUID routeId, UUID driverParticipantId) {
        var assigned = mvc.post()
                .uri("/api/v1/routes/{routeId}/assignments", routeId)
                .with(keycloakJwt(DISPATCHER_SUB, "dispatcher"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        { "driverParticipantId": "%s" }
                        """.formatted(driverParticipantId))
                .exchange();
        assertThat(assigned).hasStatus(HttpStatus.CREATED);
        return UUID.fromString(assertThat(assigned)
                .bodyJson()
                .extractingPath("$.tripId")
                .asString()
                .actual());
    }

    private UUID getFirstStepId(UUID tripId) {
        return jdbcClient.sql("""
                        SELECT tse.route_step_id
                        FROM trip_step_execution tse
                        JOIN route_step rs ON rs.id = tse.route_step_id
                        WHERE tse.trip_execution_id = :tripId
                        ORDER BY rs.sequence_no ASC
                        LIMIT 1
                        """).param("tripId", tripId).query(UUID.class).single();
    }

    private static String routePayload(String name) {
        return """
                {
                  "name": "%s",
                  "plannedStartAt": "2026-12-10T08:30:00Z",
                  "points": [
                    {
                      "pointType": "START",
                      "name": "Gdansk depot",
                      "location": { "latitude": 54.352, "longitude": 18.6466 }
                    },
                    {
                      "pointType": "END",
                      "name": "Warsaw warehouse",
                      "location": { "latitude": 52.2297, "longitude": 21.0122 }
                    }
                  ]
                }
                """.formatted(name);
    }

    private static String locationPayload(Instant recordedAt) {
        return """
                {
                  "recordedAt": "%s",
                  "position": { "latitude": 54.352, "longitude": 18.6466 },
                  "speedKmh": 65.0,
                  "sharingState": "ENABLED"
                }
                """.formatted(recordedAt);
    }

    private record Fixtures(
            UUID driver1Id, UUID driver2Id, UUID assignedRouteId, UUID draftRouteId, UUID tripId, UUID stepId) {}
}
