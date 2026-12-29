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
import pl.projektgrupowy.logistics.tracking.TripStepCompleted;
import pl.projektgrupowy.logistics.tracking.TripStepStarted;

@ApplicationIntegrationTest
@AutoConfigureMockMvc
class TripStepExecutionIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private ParticipantResolver participantResolver;

    @Autowired
    private JdbcClient jdbcClient;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void shouldTrackMultiStopStepLifecycleInOrderAndPublishModulithEvents_whenDriverExecutesRouteSteps() {
        // given: a route with START -> STOP -> END assigned to driver A
        ParticipantId driverA = participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);
        UUID routeId = createMultiStopRoute("Gdansk-Lodz-Warsaw");
        UUID tripId = assignRouteAndGetTripId(routeId, driverA.value());

        List<UUID> stepIds = orderedStepIds(tripId);
        assertThat(stepIds).hasSize(3);
        UUID segment1StepId = stepIds.get(0);
        UUID stopStepId = stepIds.get(1);
        UUID segment2StepId = stepIds.get(2);

        // when: trip starts
        assertThat(mvc.post().uri("/api/v1/trips/{tripId}/start", tripId).with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk();

        // when: driver attempts to start STOP before first SEGMENT
        var outOfOrderStart = mvc.post()
                .uri("/api/v1/trips/{tripId}/steps/{stepId}/start", tripId, stopStepId)
                .with(keycloakJwt("driver-sub-a", "driver"));

        // then: 409 Conflict
        assertThat(outOfOrderStart)
                .hasStatus(HttpStatus.CONFLICT)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 409,
                          "code": "TRIP_CONFLICT"
                        }
                        """);

        // when: driver starts step 1 (SEGMENT)
        var startStep1 = mvc.post()
                .uri("/api/v1/trips/{tripId}/steps/{stepId}/start", tripId, segment1StepId)
                .with(keycloakJwt("driver-sub-a", "driver"))
                .exchange();

        // then: 200 OK IN_PROGRESS and GET /api/v1/trips/{tripId} reflects active stage
        assertThat(startStep1).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "tripId": "%s",
                  "stepId": "%s",
                  "status": "IN_PROGRESS",
                  "completedAt": null
                }
                """.formatted(tripId, segment1StepId));
        assertThat(startStep1).bodyJson().extractingPath("$.startedAt").isNotNull();

        var detailsWhileSegment1Active =
                mvc.get().uri("/api/v1/trips/{tripId}", tripId).with(keycloakJwt("dispatcher-sub-1", "dispatcher"));
        assertThat(detailsWhileSegment1Active).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "steps": [
                    {
                      "sequence": 1,
                      "stepType": "SEGMENT",
                      "point": { "pointType": "STOP", "name": "Lodz warehouse" },
                      "execution": { "stepId": "%s", "status": "IN_PROGRESS" }
                    },
                    {
                      "sequence": 2,
                      "stepType": "STOP",
                      "point": { "pointType": "STOP", "name": "Lodz warehouse" },
                      "execution": { "stepId": "%s", "status": "PLANNED" }
                    },
                    {
                      "sequence": 3,
                      "stepType": "SEGMENT",
                      "point": { "pointType": "END", "name": "Warsaw warehouse" },
                      "execution": { "stepId": "%s", "status": "PLANNED" }
                    }
                  ]
                }
                """.formatted(
                        segment1StepId, stopStepId, segment2StepId));

        // when: driver tries to start step 2 while step 1 is still IN_PROGRESS
        var concurrentStart = mvc.post()
                .uri("/api/v1/trips/{tripId}/steps/{stepId}/start", tripId, stopStepId)
                .with(keycloakJwt("driver-sub-a", "driver"));
        assertThat(concurrentStart).hasStatus(HttpStatus.CONFLICT);

        // when: driver completes step 1 and starts step 2 (STOP)
        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/steps/{stepId}/finish", tripId, segment1StepId)
                        .with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.status")
                .isEqualTo("COMPLETED");

        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/steps/{stepId}/start", tripId, stopStepId)
                        .with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.status")
                .isEqualTo("IN_PROGRESS");

        // when: driver tries to finish trip while STOP is IN_PROGRESS and SEGMENT 2 is PLANNED
        var finishTripTooEarly =
                mvc.post().uri("/api/v1/trips/{tripId}/finish", tripId).with(keycloakJwt("driver-sub-a", "driver"));
        assertThat(finishTripTooEarly)
                .hasStatus(HttpStatus.CONFLICT)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 409,
                          "code": "TRIP_CONFLICT"
                        }
                        """);

        // when: driver finishes step 2, then starts & finishes step 3, then finishes trip
        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/steps/{stepId}/finish", tripId, stopStepId)
                        .with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk();
        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/steps/{stepId}/start", tripId, segment2StepId)
                        .with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk();
        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/steps/{stepId}/finish", tripId, segment2StepId)
                        .with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk();
        assertThat(mvc.post().uri("/api/v1/trips/{tripId}/finish", tripId).with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.status")
                .isEqualTo("COMPLETED");

        // then: Spring Modulith event_publication recorded TripStepStarted and TripStepCompleted
        List<String> publishedEvents = jdbcClient
                .sql("SELECT event_type FROM event_publication ORDER BY publication_date ASC")
                .query(String.class)
                .list();
        assertThat(publishedEvents).contains(TripStepStarted.class.getName(), TripStepCompleted.class.getName());
    }

    @Test
    void shouldReturnStepNotFoundForStepBelongingToAnotherTripAndForbiddenForOtherDriver() {
        // given: two trips belonging to driver A and driver B
        ParticipantId driverA = participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);
        ParticipantId driverB = participantResolver.resolveOrCreate("driver-sub-b", "Driver B", ParticipantRole.DRIVER);
        UUID routeA = createMultiStopRoute("Route A");
        UUID routeB = createMultiStopRoute("Route B");
        UUID tripA = assignRouteAndGetTripId(routeA, driverA.value());
        UUID tripB = assignRouteAndGetTripId(routeB, driverB.value());

        assertThat(mvc.post().uri("/api/v1/trips/{tripId}/start", tripA).with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk();

        UUID stepOnTripA = orderedStepIds(tripA).getFirst();
        UUID stepOnTripB = orderedStepIds(tripB).getFirst();

        // when: driver A calls trip A with a stepId from trip B
        var crossTripStep = mvc.post()
                .uri("/api/v1/trips/{tripId}/steps/{stepId}/start", tripA, stepOnTripB)
                .with(keycloakJwt("driver-sub-a", "driver"));

        // then: 404 TRIP_STEP_NOT_FOUND
        assertThat(crossTripStep)
                .hasStatus(HttpStatus.NOT_FOUND)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 404,
                          "code": "TRIP_STEP_NOT_FOUND"
                        }
                        """);

        // when: driver B calls trip A with trip A's stepId
        var otherDriver = mvc.post()
                .uri("/api/v1/trips/{tripId}/steps/{stepId}/start", tripA, stepOnTripA)
                .with(keycloakJwt("driver-sub-b", "driver"));

        // then: 403 TRIP_ACCESS_DENIED
        assertThat(otherDriver)
                .hasStatus(HttpStatus.FORBIDDEN)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 403,
                          "code": "TRIP_ACCESS_DENIED"
                        }
                        """);
    }

    private UUID createMultiStopRoute(String name) {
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
                      "pointType": "STOP",
                      "name": "Lodz warehouse",
                      "location": { "latitude": 51.7592, "longitude": 19.455 },
                      "stopType": "UNLOADING",
                      "plannedDurationSeconds": 1800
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
                .with(keycloakJwt("dispatcher-sub-1", "dispatcher"))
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

    private List<UUID> orderedStepIds(UUID tripId) {
        return jdbcClient.sql("""
                        SELECT tse.route_step_id
                        FROM trip_step_execution tse
                        JOIN route_step rs ON rs.id = tse.route_step_id
                        WHERE tse.trip_execution_id = :tripId
                        ORDER BY rs.sequence_no ASC
                        """).param("tripId", tripId).query(UUID.class).list();
    }
}
