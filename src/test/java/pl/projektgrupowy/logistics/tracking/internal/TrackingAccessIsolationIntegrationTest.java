package pl.projektgrupowy.logistics.tracking.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.projektgrupowy.logistics.testsupport.TestJwts.keycloakJwt;

import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.access.ParticipantResolver;
import pl.projektgrupowy.logistics.access.ParticipantRole;
import pl.projektgrupowy.logistics.testsupport.ApplicationIntegrationTest;
import pl.projektgrupowy.logistics.tracking.VehiclePositionRecorded;

@ApplicationIntegrationTest
@AutoConfigureMockMvc
class TrackingAccessIsolationIntegrationTest {

    private static final String LOCATION_PAYLOAD = """
            {
              "recordedAt": "2026-12-10T09:05:12Z",
              "position": { "latitude": 54.352, "longitude": 18.6466 },
              "speedKmh": 63.5,
              "sharingState": "ENABLED"
            }
            """;

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private ParticipantResolver participantResolver;

    @Autowired
    private JdbcClient jdbcClient;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Nested
    class DriverIsolation {

        @Test
        void shouldAllowOwnTripDetailsAndDenyOtherDriversTripsAndDispatcherList_whenDriversCallTrackingEndpoints() {
            // given: driver A owns trip A, driver B owns trip B
            ParticipantId driverA =
                    participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);
            ParticipantId driverB =
                    participantResolver.resolveOrCreate("driver-sub-b", "Driver B", ParticipantRole.DRIVER);
            UUID routeA = createRoute("Route A");
            UUID routeB = createRoute("Route B");
            UUID tripA = assignRouteAndGetTripId(routeA, driverA.value());
            UUID tripB = assignRouteAndGetTripId(routeB, driverB.value());
            UUID stepA = getFirstStepId(tripA);
            UUID stepB = getFirstStepId(tripB);

            // when: driver A accesses own trip and attempts to access driver B's trip, steps, and dispatcher list
            var driverAOwnDetails =
                    mvc.get().uri("/api/v1/trips/{tripId}", tripA).with(keycloakJwt("driver-sub-a", "driver"));
            var driverAReadsTripB =
                    mvc.get().uri("/api/v1/trips/{tripId}", tripB).with(keycloakJwt("driver-sub-a", "driver"));
            var driverAStartsTripB =
                    mvc.post().uri("/api/v1/trips/{tripId}/start", tripB).with(keycloakJwt("driver-sub-a", "driver"));
            var driverAFinishesTripB =
                    mvc.post().uri("/api/v1/trips/{tripId}/finish", tripB).with(keycloakJwt("driver-sub-a", "driver"));
            var driverAStartsTripBStep = mvc.post()
                    .uri("/api/v1/trips/{tripId}/steps/{stepId}/start", tripB, stepB)
                    .with(keycloakJwt("driver-sub-a", "driver"));
            var driverAFinishesTripBStep = mvc.post()
                    .uri("/api/v1/trips/{tripId}/steps/{stepId}/finish", tripB, stepB)
                    .with(keycloakJwt("driver-sub-a", "driver"));
            var driverAListsTrips = mvc.get().uri("/api/v1/trips").with(keycloakJwt("driver-sub-a", "driver"));

            // when: driver B accesses own trip and attempts to access driver A's trip and steps
            var driverBOwnDetails =
                    mvc.get().uri("/api/v1/trips/{tripId}", tripB).with(keycloakJwt("driver-sub-b", "driver"));
            var driverBReadsTripA =
                    mvc.get().uri("/api/v1/trips/{tripId}", tripA).with(keycloakJwt("driver-sub-b", "driver"));
            var driverBStartsTripA =
                    mvc.post().uri("/api/v1/trips/{tripId}/start", tripA).with(keycloakJwt("driver-sub-b", "driver"));
            var driverBFinishesTripA =
                    mvc.post().uri("/api/v1/trips/{tripId}/finish", tripA).with(keycloakJwt("driver-sub-b", "driver"));
            var driverBStartsTripAStep = mvc.post()
                    .uri("/api/v1/trips/{tripId}/steps/{stepId}/start", tripA, stepA)
                    .with(keycloakJwt("driver-sub-b", "driver"));
            var driverBFinishesTripAStep = mvc.post()
                    .uri("/api/v1/trips/{tripId}/steps/{stepId}/finish", tripA, stepA)
                    .with(keycloakJwt("driver-sub-b", "driver"));

            // then
            assertThat(driverAOwnDetails)
                    .hasStatusOk()
                    .bodyJson()
                    .extractingPath("$.trip.id")
                    .isEqualTo(tripA.toString());
            assertThat(driverAReadsTripB)
                    .hasStatus(HttpStatus.FORBIDDEN)
                    .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                    .bodyJson()
                    .isLenientlyEqualTo("""
                            {
                              "status": 403,
                              "code": "TRIP_ACCESS_DENIED"
                            }
                            """);
            assertThat(driverAStartsTripB).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(driverAFinishesTripB).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(driverAStartsTripBStep)
                    .hasStatus(HttpStatus.FORBIDDEN)
                    .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                    .bodyJson()
                    .isLenientlyEqualTo("""
                            {
                              "status": 403,
                              "code": "TRIP_ACCESS_DENIED"
                            }
                            """);
            assertThat(driverAFinishesTripBStep).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(driverAListsTrips).hasStatus(HttpStatus.FORBIDDEN);

            assertThat(driverBOwnDetails)
                    .hasStatusOk()
                    .bodyJson()
                    .extractingPath("$.trip.id")
                    .isEqualTo(tripB.toString());
            assertThat(driverBReadsTripA).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(driverBStartsTripA).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(driverBFinishesTripA).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(driverBStartsTripAStep).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(driverBFinishesTripAStep).hasStatus(HttpStatus.FORBIDDEN);
        }

        @Test
        void shouldAllowOwnLocationIngestionAndDenyAnotherDriversTrip_whenDriversPostLocations() {
            // given: driver A owns in-progress trip A, driver B owns in-progress trip B
            ParticipantId driverA =
                    participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);
            ParticipantId driverB =
                    participantResolver.resolveOrCreate("driver-sub-b", "Driver B", ParticipantRole.DRIVER);
            UUID routeA = createRoute("Route A");
            UUID routeB = createRoute("Route B");
            UUID tripA = assignRouteAndGetTripId(routeA, driverA.value());
            UUID tripB = assignRouteAndGetTripId(routeB, driverB.value());
            assertThat(mvc.post()
                            .uri("/api/v1/trips/{tripId}/start", tripA)
                            .with(keycloakJwt("driver-sub-a", "driver")))
                    .hasStatusOk();
            assertThat(mvc.post()
                            .uri("/api/v1/trips/{tripId}/start", tripB)
                            .with(keycloakJwt("driver-sub-b", "driver")))
                    .hasStatusOk();

            // when: each driver attempts to submit location for the other driver's trip
            var driverALocationOnTripB = mvc.post()
                    .uri("/api/v1/trips/{tripId}/locations", tripB)
                    .with(keycloakJwt("driver-sub-a", "driver"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(LOCATION_PAYLOAD);
            var driverBLocationOnTripA = mvc.post()
                    .uri("/api/v1/trips/{tripId}/locations", tripA)
                    .with(keycloakJwt("driver-sub-b", "driver"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(LOCATION_PAYLOAD);

            // then: both cross-driver attempts are rejected with 403 and persist nothing
            assertThat(driverALocationOnTripB)
                    .hasStatus(HttpStatus.FORBIDDEN)
                    .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                    .bodyJson()
                    .isLenientlyEqualTo("""
                            {
                              "status": 403,
                              "code": "TRIP_ACCESS_DENIED"
                            }
                            """);
            assertThat(driverBLocationOnTripA)
                    .hasStatus(HttpStatus.FORBIDDEN)
                    .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                    .bodyJson()
                    .isLenientlyEqualTo("""
                            {
                              "status": 403,
                              "code": "TRIP_ACCESS_DENIED"
                            }
                            """);
            long persistedPositionsAfterDeniedAttempts = jdbcClient
                    .sql("SELECT COUNT(*) FROM vehicle_position")
                    .query(Long.class)
                    .single();
            assertThat(persistedPositionsAfterDeniedAttempts).isZero();
            long publishedLocationEventsAfterDeniedAttempts = jdbcClient
                    .sql("SELECT COUNT(*) FROM event_publication WHERE event_type = :eventType")
                    .param("eventType", VehiclePositionRecorded.class.getName())
                    .query(Long.class)
                    .single();
            assertThat(publishedLocationEventsAfterDeniedAttempts).isZero();

            // when: each driver submits location for their own trip
            var driverAOwnLocation = mvc.post()
                    .uri("/api/v1/trips/{tripId}/locations", tripA)
                    .with(keycloakJwt("driver-sub-a", "driver"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(LOCATION_PAYLOAD);
            var driverBOwnLocation = mvc.post()
                    .uri("/api/v1/trips/{tripId}/locations", tripB)
                    .with(keycloakJwt("driver-sub-b", "driver"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(LOCATION_PAYLOAD);

            // then
            assertThat(driverAOwnLocation).hasStatus(HttpStatus.CREATED);
            assertThat(driverBOwnLocation).hasStatus(HttpStatus.CREATED);
        }

        @Test
        void shouldDenyLatestLocationRead_whenDriverRequestsOwnOrAnotherDriversTrip() {
            // given: driver A owns in-progress trip A with a recorded position, driver B owns trip B
            ParticipantId driverA =
                    participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);
            ParticipantId driverB =
                    participantResolver.resolveOrCreate("driver-sub-b", "Driver B", ParticipantRole.DRIVER);
            UUID routeA = createRoute("Route A");
            UUID routeB = createRoute("Route B");
            UUID tripA = assignRouteAndGetTripId(routeA, driverA.value());
            UUID tripB = assignRouteAndGetTripId(routeB, driverB.value());
            assertThat(mvc.post()
                            .uri("/api/v1/trips/{tripId}/start", tripA)
                            .with(keycloakJwt("driver-sub-a", "driver")))
                    .hasStatusOk();
            assertThat(mvc.post()
                            .uri("/api/v1/trips/{tripId}/locations", tripA)
                            .with(keycloakJwt("driver-sub-a", "driver"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(LOCATION_PAYLOAD))
                    .hasStatus(HttpStatus.CREATED);

            // when
            var driverAReadsOwnLatest = mvc.get()
                    .uri("/api/v1/trips/{tripId}/locations/latest", tripA)
                    .with(keycloakJwt("driver-sub-a", "driver"));
            var driverAReadsTripBLatest = mvc.get()
                    .uri("/api/v1/trips/{tripId}/locations/latest", tripB)
                    .with(keycloakJwt("driver-sub-a", "driver"));
            var dispatcherReadsTripALatest = mvc.get()
                    .uri("/api/v1/trips/{tripId}/locations/latest", tripA)
                    .with(keycloakJwt("dispatcher-sub-1", "dispatcher"));

            // then
            assertThat(driverAReadsOwnLatest).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(driverAReadsTripBLatest).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(dispatcherReadsTripALatest).hasStatusOk();
        }
    }

    @Nested
    class ClientIsolation {

        @ParameterizedTest(name = "{0}")
        @CsvSource({"client A, client-sub-a", "client B, client-sub-b"})
        void shouldDenyAllDispatcherAndDriverTripEndpoints_whenClientsAttemptAccess(
                String description, String clientSubject) {
            // given
            ParticipantId driverA =
                    participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);
            participantResolver.resolveOrCreate("client-sub-a", "Client A", ParticipantRole.CLIENT);
            participantResolver.resolveOrCreate("client-sub-b", "Client B", ParticipantRole.CLIENT);
            UUID routeId = createRoute("Assigned route");
            UUID tripId = assignRouteAndGetTripId(routeId, driverA.value());
            UUID stepId = getFirstStepId(tripId);

            // when
            var listTrips = mvc.get().uri("/api/v1/trips").with(keycloakJwt(clientSubject, "client"));
            var getTrip = mvc.get().uri("/api/v1/trips/{tripId}", tripId).with(keycloakJwt(clientSubject, "client"));
            var startTrip =
                    mvc.post().uri("/api/v1/trips/{tripId}/start", tripId).with(keycloakJwt(clientSubject, "client"));
            var finishTrip =
                    mvc.post().uri("/api/v1/trips/{tripId}/finish", tripId).with(keycloakJwt(clientSubject, "client"));
            var postLocation = mvc.post()
                    .uri("/api/v1/trips/{tripId}/locations", tripId)
                    .with(keycloakJwt(clientSubject, "client"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(LOCATION_PAYLOAD);
            var getLatestLocation = mvc.get()
                    .uri("/api/v1/trips/{tripId}/locations/latest", tripId)
                    .with(keycloakJwt(clientSubject, "client"));
            var startStep = mvc.post()
                    .uri("/api/v1/trips/{tripId}/steps/{stepId}/start", tripId, stepId)
                    .with(keycloakJwt(clientSubject, "client"));
            var finishStep = mvc.post()
                    .uri("/api/v1/trips/{tripId}/steps/{stepId}/finish", tripId, stepId)
                    .with(keycloakJwt(clientSubject, "client"));

            // then
            assertThat(listTrips).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(getTrip).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(startTrip).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(finishTrip).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(postLocation).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(getLatestLocation).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(startStep).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(finishStep).hasStatus(HttpStatus.FORBIDDEN);
        }
    }

    @Nested
    class DispatcherIsolation {

        @Test
        void shouldAllowReadingTripsAndDenyLifecycleMutations_whenDispatcherCallsTrackingEndpoints() {
            // given
            ParticipantId driverA =
                    participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);
            UUID routeId = createRoute("Assigned route");
            UUID tripId = assignRouteAndGetTripId(routeId, driverA.value());
            UUID stepId = getFirstStepId(tripId);

            // when
            var listTrips = mvc.get().uri("/api/v1/trips").with(keycloakJwt("dispatcher-sub-1", "dispatcher"));
            var getTrip =
                    mvc.get().uri("/api/v1/trips/{tripId}", tripId).with(keycloakJwt("dispatcher-sub-1", "dispatcher"));
            var getLatestLocationWhenEmpty = mvc.get()
                    .uri("/api/v1/trips/{tripId}/locations/latest", tripId)
                    .with(keycloakJwt("dispatcher-sub-1", "dispatcher"));
            var startTrip = mvc.post()
                    .uri("/api/v1/trips/{tripId}/start", tripId)
                    .with(keycloakJwt("dispatcher-sub-1", "dispatcher"));
            var finishTrip = mvc.post()
                    .uri("/api/v1/trips/{tripId}/finish", tripId)
                    .with(keycloakJwt("dispatcher-sub-1", "dispatcher"));
            var postLocation = mvc.post()
                    .uri("/api/v1/trips/{tripId}/locations", tripId)
                    .with(keycloakJwt("dispatcher-sub-1", "dispatcher"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(LOCATION_PAYLOAD);
            var startStep = mvc.post()
                    .uri("/api/v1/trips/{tripId}/steps/{stepId}/start", tripId, stepId)
                    .with(keycloakJwt("dispatcher-sub-1", "dispatcher"));
            var finishStep = mvc.post()
                    .uri("/api/v1/trips/{tripId}/steps/{stepId}/finish", tripId, stepId)
                    .with(keycloakJwt("dispatcher-sub-1", "dispatcher"));

            // then
            assertThat(listTrips).hasStatusOk();
            assertThat(getTrip).hasStatusOk();
            assertThat(getLatestLocationWhenEmpty)
                    .hasStatus(HttpStatus.NOT_FOUND)
                    .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                    .bodyJson()
                    .isLenientlyEqualTo("""
                            {
                              "status": 404,
                              "code": "LOCATION_NOT_FOUND"
                            }
                            """);
            assertThat(startTrip).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(finishTrip).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(postLocation).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(startStep).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(finishStep).hasStatus(HttpStatus.FORBIDDEN);
        }
    }

    @Nested
    class UnauthenticatedIsolation {

        @Test
        void shouldReturnUnauthorized_whenUnauthenticatedCallerAccessesLocationEndpoints() {
            // given
            ParticipantId driverA =
                    participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);
            UUID routeId = createRoute("Assigned route");
            UUID tripId = assignRouteAndGetTripId(routeId, driverA.value());

            // when
            var postLocation = mvc.post()
                    .uri("/api/v1/trips/{tripId}/locations", tripId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(LOCATION_PAYLOAD);
            var getLatestLocation = mvc.get().uri("/api/v1/trips/{tripId}/locations/latest", tripId);

            // then
            assertThat(postLocation).hasStatus(HttpStatus.UNAUTHORIZED);
            assertThat(getLatestLocation).hasStatus(HttpStatus.UNAUTHORIZED);
        }
    }

    private UUID createRoute(String name) {
        var created = mvc.post()
                .uri("/api/v1/routes")
                .with(keycloakJwt("dispatcher-sub-1", "dispatcher"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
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
                        """.formatted(name))
                .exchange();
        assertThat(created).hasStatus(HttpStatus.CREATED);
        String location = created.getResponse().getHeader("Location");
        return UUID.fromString(location.substring("/api/v1/routes/".length()));
    }

    private UUID assignRouteAndGetTripId(UUID routeId, UUID driverParticipantId) {
        var assigned = mvc.post()
                .uri("/api/v1/routes/{routeId}/assignments", routeId)
                .with(keycloakJwt("dispatcher-sub-1", "dispatcher"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        { "driverParticipantId": "%s" }
                        """.formatted(driverParticipantId))
                .exchange();
        assertThat(assigned).hasStatus(HttpStatus.CREATED);
        return jdbcClient.sql("""
                        SELECT te.id
                        FROM trip_execution te
                        JOIN route_assignment ra ON ra.id = te.route_assignment_id
                        WHERE ra.route_plan_id = :routeId
                        """).param("routeId", routeId).query(UUID.class).single();
    }

    private UUID getFirstStepId(UUID tripId) {
        return jdbcClient
                .sql("SELECT route_step_id FROM trip_step_execution WHERE trip_execution_id = :tripId LIMIT 1")
                .param("tripId", tripId)
                .query(UUID.class)
                .single();
    }
}
