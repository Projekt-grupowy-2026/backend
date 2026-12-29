package pl.projektgrupowy.logistics.tracking.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.projektgrupowy.logistics.testsupport.TestJwts.keycloakJwt;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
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
import pl.projektgrupowy.logistics.tracking.TripCompleted;
import pl.projektgrupowy.logistics.tracking.TripStarted;

@ApplicationIntegrationTest
@AutoConfigureMockMvc
class TripLifecycleIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private ParticipantResolver participantResolver;

    @Autowired
    private JdbcClient jdbcClient;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void
            shouldCreatePlannedTripOnAssignmentTransitionThroughLifecycleAndPublishModulithEvents_whenDriverExecutesTrip() {
        // given: a driver and a route assigned by a dispatcher
        ParticipantId driverA =
                participantResolver.resolveOrCreate("driver-sub-a", "Jan Nowak", ParticipantRole.DRIVER);
        UUID routeId = createRoute("Gdansk-Warsaw delivery", "dispatcher-sub-1");

        // when: dispatcher assigns route to driver A
        var assignResult = mvc.post()
                .uri("/api/v1/routes/{routeId}/assignments", routeId)
                .with(keycloakJwt("dispatcher-sub-1", "dispatcher"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        { "driverParticipantId": "%s" }
                        """.formatted(driverA.value()))
                .exchange();

        // then: a PLANNED trip execution is created atomically and returned as tripId
        assertThat(assignResult).hasStatus(HttpStatus.CREATED);
        UUID tripId = jdbcClient
                .sql("SELECT id FROM trip_execution")
                .query(UUID.class)
                .single();
        UUID assignmentId = jdbcClient
                .sql("SELECT id FROM route_assignment")
                .query(UUID.class)
                .single();
        String initialStatus = jdbcClient
                .sql("SELECT status FROM trip_execution WHERE id = :id")
                .param("id", tripId)
                .query(String.class)
                .single();
        assertThat(initialStatus).isEqualTo("PLANNED");
        assertThat(assignResult).bodyJson().isLenientlyEqualTo("""
                {
                  "id": "%s",
                  "routeId": "%s",
                  "driverParticipantId": "%s",
                  "tripId": "%s"
                }
                """.formatted(
                        assignmentId, routeId, driverA.value(), tripId));

        // when: driver tries to finish a PLANNED trip before starting it
        var finishBeforeStart =
                mvc.post().uri("/api/v1/trips/{tripId}/finish", tripId).with(keycloakJwt("driver-sub-a", "driver"));

        // then: 409 Conflict
        assertThat(finishBeforeStart)
                .hasStatus(HttpStatus.CONFLICT)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 409,
                          "code": "TRIP_CONFLICT"
                        }
                        """);

        // when: driver starts the trip
        var startResult = mvc.post()
                .uri("/api/v1/trips/{tripId}/start", tripId)
                .with(keycloakJwt("driver-sub-a", "driver"))
                .exchange();

        // then: 200 OK with IN_PROGRESS status, non-null startedAt, and TripStarted event persisted
        assertThat(startResult).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "id": "%s",
                  "assignmentId": "%s",
                  "routePlanId": "%s",
                  "status": "IN_PROGRESS",
                  "completedAt": null
                }
                """.formatted(
                        tripId, assignmentId, routeId));
        assertThat(startResult).bodyJson().extractingPath("$.startedAt").isNotNull();

        // when: driver tries to start an already IN_PROGRESS trip
        var duplicateStart =
                mvc.post().uri("/api/v1/trips/{tripId}/start", tripId).with(keycloakJwt("driver-sub-a", "driver"));

        // then: 409 Conflict
        assertThat(duplicateStart)
                .hasStatus(HttpStatus.CONFLICT)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 409,
                          "code": "TRIP_CONFLICT"
                        }
                        """);

        // when: driver tries to finish the trip before completing its steps
        var finishWithIncompleteStep =
                mvc.post().uri("/api/v1/trips/{tripId}/finish", tripId).with(keycloakJwt("driver-sub-a", "driver"));

        // then: 409 Conflict
        assertThat(finishWithIncompleteStep)
                .hasStatus(HttpStatus.CONFLICT)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 409,
                          "code": "TRIP_CONFLICT"
                        }
                        """);

        // when: driver completes the route step and finishes the trip
        UUID stepId = jdbcClient
                .sql("SELECT route_step_id FROM trip_step_execution WHERE trip_execution_id = :tripId")
                .param("tripId", tripId)
                .query(UUID.class)
                .single();
        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/steps/{stepId}/start", tripId, stepId)
                        .with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk();
        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/steps/{stepId}/finish", tripId, stepId)
                        .with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk();

        var finishResult = mvc.post()
                .uri("/api/v1/trips/{tripId}/finish", tripId)
                .with(keycloakJwt("driver-sub-a", "driver"))
                .exchange();

        // then: 200 OK with COMPLETED status and non-null startedAt & completedAt
        assertThat(finishResult).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "id": "%s",
                  "assignmentId": "%s",
                  "routePlanId": "%s",
                  "status": "COMPLETED"
                }
                """.formatted(
                        tripId, assignmentId, routeId));
        assertThat(finishResult).bodyJson().extractingPath("$.startedAt").isNotNull();
        assertThat(finishResult).bodyJson().extractingPath("$.completedAt").isNotNull();

        // when: driver tries to start or finish a COMPLETED trip
        var startAfterComplete =
                mvc.post().uri("/api/v1/trips/{tripId}/start", tripId).with(keycloakJwt("driver-sub-a", "driver"));
        var finishAfterComplete =
                mvc.post().uri("/api/v1/trips/{tripId}/finish", tripId).with(keycloakJwt("driver-sub-a", "driver"));

        // then: both rejected with 409 Conflict
        assertThat(startAfterComplete).hasStatus(HttpStatus.CONFLICT);
        assertThat(finishAfterComplete).hasStatus(HttpStatus.CONFLICT);

        // then: Spring Modulith event_publication contains both TripStarted and TripCompleted
        List<String> publishedEventTypes = jdbcClient
                .sql("SELECT event_type FROM event_publication ORDER BY publication_date ASC")
                .query(String.class)
                .list();
        assertThat(publishedEventTypes).contains(TripStarted.class.getName(), TripCompleted.class.getName());
    }

    @Test
    void shouldIsolateTripExecutionAcrossDrivers_whenAnotherDriverAttemptsLifecycleTransitions() {
        // given: driver A owns a trip, driver B is another registered driver
        ParticipantId driverA = participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);
        participantResolver.resolveOrCreate("driver-sub-b", "Driver B", ParticipantRole.DRIVER);
        UUID routeId = createRoute("Driver A exclusive route", "dispatcher-sub-1");
        UUID tripId = assignRouteAndGetTripId(routeId, driverA.value());

        // when: driver B tries to start driver A's PLANNED trip
        var driverBStart =
                mvc.post().uri("/api/v1/trips/{tripId}/start", tripId).with(keycloakJwt("driver-sub-b", "driver"));

        // then: 403 Forbidden and trip remains PLANNED
        assertThat(driverBStart)
                .hasStatus(HttpStatus.FORBIDDEN)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 403,
                          "code": "TRIP_ACCESS_DENIED"
                        }
                        """);

        // when: driver A starts the trip and driver B tries to finish it
        assertThat(mvc.post().uri("/api/v1/trips/{tripId}/start", tripId).with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk();
        var driverBFinish =
                mvc.post().uri("/api/v1/trips/{tripId}/finish", tripId).with(keycloakJwt("driver-sub-b", "driver"));

        // then: 403 Forbidden and trip remains IN_PROGRESS
        assertThat(driverBFinish)
                .hasStatus(HttpStatus.FORBIDDEN)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 403,
                          "code": "TRIP_ACCESS_DENIED"
                        }
                        """);
        String persistedStatus = jdbcClient
                .sql("SELECT status FROM trip_execution WHERE id = :id")
                .param("id", tripId)
                .query(String.class)
                .single();
        assertThat(persistedStatus).isEqualTo("IN_PROGRESS");
    }

    @Test
    void shouldRejectStartingTripForRevokedAssignmentButAllowFinishingStartedTrip_whenAssignmentIsRevoked() {
        // given: two routes assigned to driver A
        ParticipantId driverA = participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);
        UUID routePlanned = createRoute("Revoked before start", "dispatcher-sub-1");
        UUID routeInProgress = createRoute("Revoked after start", "dispatcher-sub-1");
        UUID plannedTripId = assignRouteAndGetTripId(routePlanned, driverA.value());
        UUID inProgressTripId = assignRouteAndGetTripId(routeInProgress, driverA.value());

        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/start", inProgressTripId)
                        .with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk();

        // revoke both assignments
        jdbcClient
                .sql("UPDATE route_assignment SET revoked_at = CURRENT_TIMESTAMP")
                .update();

        // when: driver A tries to start the revoked PLANNED trip
        var startRevoked = mvc.post()
                .uri("/api/v1/trips/{tripId}/start", plannedTripId)
                .with(keycloakJwt("driver-sub-a", "driver"));

        // then: 409 Conflict
        assertThat(startRevoked).hasStatus(HttpStatus.CONFLICT);

        // when: driver A completes the step and finishes the already IN_PROGRESS trip despite assignment revocation
        UUID inProgressStepId = jdbcClient
                .sql("SELECT route_step_id FROM trip_step_execution WHERE trip_execution_id = :tripId")
                .param("tripId", inProgressTripId)
                .query(UUID.class)
                .single();
        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/steps/{stepId}/start", inProgressTripId, inProgressStepId)
                        .with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk();
        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/steps/{stepId}/finish", inProgressTripId, inProgressStepId)
                        .with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk();

        var finishRevokedInProgress = mvc.post()
                .uri("/api/v1/trips/{tripId}/finish", inProgressTripId)
                .with(keycloakJwt("driver-sub-a", "driver"));

        // then: 200 OK COMPLETED
        assertThat(finishRevokedInProgress).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "id": "%s",
                  "status": "COMPLETED"
                }
                """.formatted(
                        inProgressTripId));
    }

    @Test
    void shouldReturnNotFound_whenDriverTargetsNonExistentTrip() {
        // when
        var result = mvc.post()
                .uri("/api/v1/trips/{tripId}/start", UUID.randomUUID())
                .with(keycloakJwt("driver-sub-a", "driver"));

        // then
        assertThat(result)
                .hasStatus(HttpStatus.NOT_FOUND)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 404,
                          "code": "TRIP_NOT_FOUND"
                        }
                        """);
    }

    private UUID createRoute(String name, String dispatcherSubject) {
        String payload = """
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

        var created = mvc.post()
                .uri("/api/v1/routes")
                .with(keycloakJwt(dispatcherSubject, "dispatcher"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload)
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
}
