package pl.projektgrupowy.logistics;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.projektgrupowy.logistics.testsupport.TestJwts.keycloakJwtWithProfile;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import pl.projektgrupowy.logistics.testsupport.ApplicationIntegrationTest;
import pl.projektgrupowy.logistics.tracking.TripCompleted;
import pl.projektgrupowy.logistics.tracking.TripStarted;
import pl.projektgrupowy.logistics.tracking.TripStepCompleted;
import pl.projektgrupowy.logistics.tracking.TripStepStarted;
import pl.projektgrupowy.logistics.tracking.VehiclePositionRecorded;

@ApplicationIntegrationTest
@AutoConfigureMockMvc
class MvpWorkflowFlowIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private Clock clock;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void shouldExecuteCompleteScenarioAWorkflow_whenDriverRunsTripWithSharingToggleAndStops() {
        // given: dispatcher1 and driver1 authenticate via JWT and are auto-provisioned
        var dispatcherJwt = keycloakJwtWithProfile("dispatcher1-sub", "Anna Nowak", "dispatcher1", "dispatcher");
        var driverJwt = keycloakJwtWithProfile("driver1-sub", "Jan Kowalski", "driver1", "driver");

        assertThat(mvc.get().uri("/api/v1/me").with(dispatcherJwt).exchange())
                .hasStatusOk()
                .bodyJson()
                .isStrictlyEqualTo("""
                        {
                          "subject": "dispatcher1-sub",
                          "roles": ["DISPATCHER"]
                        }
                        """);
        assertThat(mvc.get().uri("/api/v1/me").with(driverJwt).exchange())
                .hasStatusOk()
                .bodyJson()
                .isStrictlyEqualTo("""
                        {
                          "subject": "driver1-sub",
                          "roles": ["DRIVER"]
                        }
                        """);

        var driversResult = mvc.get().uri("/api/v1/drivers").with(dispatcherJwt).exchange();
        assertThat(driversResult)
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$[0].displayName")
                .isEqualTo("Jan Kowalski");
        String driverParticipantId = assertThat(driversResult)
                .bodyJson()
                .extractingPath("$[0].id")
                .asString()
                .actual();

        // when: dispatcher1 creates Scenario A route (Port A -> Warehouse B -> Warehouse C -> Port A)
        Instant plannedStartAt = clock.instant().minus(Duration.ofMinutes(15)).truncatedTo(ChronoUnit.SECONDS);
        var createRouteResult = mvc.post()
                .uri("/api/v1/routes")
                .with(dispatcherJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                          "name": "Scenario A Port Loop",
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
                              "pointType": "STOP",
                              "name": "Warehouse C",
                              "location": { "latitude": 52.4064, "longitude": 16.9252 },
                              "stopType": "UNLOADING",
                              "plannedDurationSeconds": 1200
                            },
                            {
                              "pointType": "END",
                              "name": "Port A",
                              "location": { "latitude": 54.4070, "longitude": 18.6680 }
                            }
                          ]
                        }
                        """.formatted(plannedStartAt))
                .exchange();
        assertThat(createRouteResult).hasStatus(HttpStatus.CREATED);
        UUID routeId = UUID.fromString(assertThat(createRouteResult)
                .bodyJson()
                .extractingPath("$.id")
                .asString()
                .actual());

        // when: dispatcher1 assigns driver1
        var assignResult = mvc.post()
                .uri("/api/v1/routes/{routeId}/assignments", routeId)
                .with(dispatcherJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        { "driverParticipantId": "%s" }
                        """.formatted(driverParticipantId))
                .exchange();
        assertThat(assignResult).hasStatus(HttpStatus.CREATED);
        UUID tripId = UUID.fromString(assertThat(assignResult)
                .bodyJson()
                .extractingPath("$.tripId")
                .asString()
                .actual());

        // then: trip is PLANNED with 5 ordered trip_step_execution rows (SEG 1 -> STOP B -> SEG 2 -> STOP C -> SEG 3)
        var plannedDetails =
                mvc.get().uri("/api/v1/trips/{tripId}", tripId).with(driverJwt).exchange();
        assertThat(plannedDetails).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "trip": {
                    "id": "%s",
                    "routePlanId": "%s",
                    "status": "PLANNED"
                  },
                  "steps": [
                    { "sequence": 1, "stepType": "SEGMENT", "execution": { "status": "PLANNED" } },
                    { "sequence": 2, "stepType": "STOP", "point": { "name": "Warehouse B", "stopType": "UNLOADING", "plannedDurationSeconds": 1800 }, "execution": { "status": "PLANNED" } },
                    { "sequence": 3, "stepType": "SEGMENT", "execution": { "status": "PLANNED" } },
                    { "sequence": 4, "stepType": "STOP", "point": { "name": "Warehouse C", "stopType": "UNLOADING", "plannedDurationSeconds": 1200 }, "execution": { "status": "PLANNED" } },
                    { "sequence": 5, "stepType": "SEGMENT", "execution": { "status": "PLANNED" } }
                  ]
                }
                """.formatted(tripId, routeId));

        List<Map<String, Object>> persistedStepRows =
                jdbcClient.sql("""
                        SELECT tse.route_step_id, rs.step_type, rs.sequence_no, tse.status
                        FROM trip_step_execution tse
                        JOIN route_step rs ON rs.id = tse.route_step_id
                        WHERE tse.trip_execution_id = :tripId
                        ORDER BY rs.sequence_no ASC
                        """).param("tripId", tripId).query().listOfRows();
        assertThat(persistedStepRows).hasSize(5);
        assertThat(persistedStepRows)
                .extracting(row -> row.get("step_type").toString())
                .containsExactly("SEGMENT", "STOP", "SEGMENT", "STOP", "SEGMENT");
        assertThat(persistedStepRows)
                .extracting(row -> ((Number) row.get("sequence_no")).intValue())
                .containsExactly(1, 2, 3, 4, 5);
        assertThat(persistedStepRows)
                .extracting(row -> row.get("status").toString())
                .containsOnly("PLANNED");

        List<UUID> stepIds = persistedStepRows.stream()
                .map(row -> (UUID) row.get("route_step_id"))
                .toList();
        UUID seg1Id = stepIds.get(0);
        UUID stopBId = stepIds.get(1);
        UUID seg2Id = stepIds.get(2);
        UUID stopCId = stepIds.get(3);
        UUID seg3Id = stepIds.get(4);

        // when: driver1 starts the trip
        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/start", tripId)
                        .with(driverJwt)
                        .exchange())
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.status")
                .isEqualTo("IN_PROGRESS");

        // then: Modulith async ETA computation populates 5 initial ETA rows
        awaitEventCompleted(TripStarted.class, 1);
        Map<UUID, Map<String, Object>> initialEtaByStep = loadEtaByStepId(tripId);
        assertThat(initialEtaByStep).hasSize(5);
        for (UUID stepId : stepIds) {
            assertThat(initialEtaByStep.get(stepId).get("delay_status")).isEqualTo("DELAYED");
            assertThat(initialEtaByStep.get(stepId).get("estimated_arrival_at")).isNotNull();
        }
        Instant initialSeg1Eta = ((Timestamp) initialEtaByStep.get(seg1Id).get("estimated_arrival_at")).toInstant();

        // when: driver1 ingests fresh GPS near Warehouse B with ENABLED sharing
        Instant firstGpsAt = clock.instant().minusSeconds(2).truncatedTo(ChronoUnit.SECONDS);
        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/locations", tripId)
                        .with(driverJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "recordedAt": "%s",
                                  "position": { "latitude": 51.7592, "longitude": 19.4550 },
                                  "speedKmh": 80.0,
                                  "sharingState": "ENABLED"
                                }
                                """.formatted(firstGpsAt)))
                .hasStatus(HttpStatus.CREATED);

        // then: event_publication completes and /locations/latest, /trips, /trips/{id}, and /eta reflect live position
        awaitEventCompleted(VehiclePositionRecorded.class, 1);

        assertThat(mvc.get()
                        .uri("/api/v1/trips/{tripId}/locations/latest", tripId)
                        .with(dispatcherJwt)
                        .exchange())
                .hasStatusOk()
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "recordedAt": "%s",
                          "position": { "latitude": 51.7592, "longitude": 19.455 },
                          "speedKmh": 80.00,
                          "sharingState": "ENABLED"
                        }
                        """.formatted(firstGpsAt));

        assertThat(mvc.get().uri("/api/v1/trips").with(dispatcherJwt).exchange())
                .hasStatusOk()
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "items": [
                            {
                              "id": "%s",
                              "status": "IN_PROGRESS",
                              "lastPosition": {
                                "position": { "latitude": 51.7592, "longitude": 19.455 },
                                "sharingState": "ENABLED"
                              },
                              "eta": {
                                "tripId": "%s",
                                "routeStepId": "%s",
                                "delayStatus": "ON_TIME",
                                "delayMinutes": 0
                              }
                            }
                          ]
                        }
                        """.formatted(tripId, tripId, seg1Id));

        assertThat(mvc.get()
                        .uri("/api/v1/trips/{tripId}", tripId)
                        .with(dispatcherJwt)
                        .exchange())
                .hasStatusOk()
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "trip": { "id": "%s", "status": "IN_PROGRESS" },
                          "steps": [
                            { "sequence": 1, "eta": { "routeStepId": "%s", "delayStatus": "ON_TIME", "delayMinutes": 0 } },
                            { "sequence": 2, "eta": { "routeStepId": "%s", "delayStatus": "ON_TIME", "delayMinutes": 0 } },
                            { "sequence": 3, "eta": { "routeStepId": "%s", "delayStatus": "ON_TIME", "delayMinutes": 0 } },
                            { "sequence": 4, "eta": { "routeStepId": "%s", "delayStatus": "ON_TIME", "delayMinutes": 0 } },
                            { "sequence": 5, "eta": { "routeStepId": "%s", "delayStatus": "ON_TIME", "delayMinutes": 0 } }
                          ]
                        }
                        """.formatted(tripId, seg1Id, stopBId, seg2Id, stopCId, seg3Id));

        var liveEtaResult = mvc.get()
                .uri("/api/v1/trips/{tripId}/eta", tripId)
                .with(dispatcherJwt)
                .exchange();
        assertThat(liveEtaResult)
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$[*].routeStepId")
                .isEqualTo(stepIds.stream().map(UUID::toString).toList());
        Instant updatedSeg1Eta = Instant.parse(assertThat(liveEtaResult)
                .bodyJson()
                .extractingPath("$[0].estimatedArrivalAt")
                .asString()
                .actual());
        assertThat(updatedSeg1Eta).isBefore(initialSeg1Eta);

        // when: driver1 disables location sharing
        Instant disabledGpsAt = clock.instant().minusSeconds(1).truncatedTo(ChronoUnit.SECONDS);
        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/locations", tripId)
                        .with(driverJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "recordedAt": "%s",
                                  "position": { "latitude": 51.7592, "longitude": 19.4550 },
                                  "speedKmh": 0.0,
                                  "sharingState": "DISABLED"
                                }
                                """.formatted(disabledGpsAt)))
                .hasStatus(HttpStatus.CREATED);
        awaitEventCompleted(VehiclePositionRecorded.class, 2);

        // then: /locations/latest and /trips explicitly report sharingState DISABLED
        assertThat(mvc.get()
                        .uri("/api/v1/trips/{tripId}/locations/latest", tripId)
                        .with(dispatcherJwt)
                        .exchange())
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.sharingState")
                .isEqualTo("DISABLED");
        assertThat(mvc.get().uri("/api/v1/trips").with(dispatcherJwt).exchange())
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.items[0].lastPosition.sharingState")
                .isEqualTo("DISABLED");

        // when: driver1 re-enables location sharing and steps through SEG 1 and starts STOP B
        Instant reEnabledGpsAt = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/locations", tripId)
                        .with(driverJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "recordedAt": "%s",
                                  "position": { "latitude": 51.7592, "longitude": 19.4550 },
                                  "speedKmh": 75.0,
                                  "sharingState": "ENABLED"
                                }
                                """.formatted(reEnabledGpsAt)))
                .hasStatus(HttpStatus.CREATED);
        awaitEventCompleted(VehiclePositionRecorded.class, 3);
        assertThat(mvc.get()
                        .uri("/api/v1/trips/{tripId}/locations/latest", tripId)
                        .with(dispatcherJwt)
                        .exchange())
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.sharingState")
                .isEqualTo("ENABLED");

        completeStep(driverJwt, tripId, seg1Id);
        startStep(driverJwt, tripId, stopBId);
        awaitEventCompleted(TripStepStarted.class, 2);
        awaitAllEventsCompleted();

        // then: STOP B is IN_PROGRESS and its ETA becomes NOT_APPLICABLE
        assertThat(mvc.get()
                        .uri("/api/v1/trips/{tripId}/eta", tripId)
                        .with(dispatcherJwt)
                        .exchange())
                .hasStatusOk()
                .bodyJson()
                .isLenientlyEqualTo("""
                        [
                          { "routeStepId": "%s", "estimatedArrivalAt": null, "delayStatus": "NOT_APPLICABLE", "delayMinutes": null },
                          { "routeStepId": "%s", "estimatedArrivalAt": null, "delayStatus": "NOT_APPLICABLE", "delayMinutes": null },
                          { "routeStepId": "%s" },
                          { "routeStepId": "%s" },
                          { "routeStepId": "%s" }
                        ]
                        """.formatted(seg1Id, stopBId, seg2Id, stopCId, seg3Id));

        // when: driver1 finishes STOP B and awaits ETA recalculation
        finishStep(driverJwt, tripId, stopBId);
        awaitEventCompleted(TripStepCompleted.class, 2);
        awaitAllEventsCompleted();

        // then: downstream steps (SEG 2, STOP C, SEG 3) have recalculated ETAs while completed steps stay
        // NOT_APPLICABLE
        var etaAfterStopB = mvc.get()
                .uri("/api/v1/trips/{tripId}/eta", tripId)
                .with(dispatcherJwt)
                .exchange();
        assertThat(etaAfterStopB).hasStatusOk();
        assertThat(etaAfterStopB).bodyJson().extractingPath("$[0].delayStatus").isEqualTo("NOT_APPLICABLE");
        assertThat(etaAfterStopB).bodyJson().extractingPath("$[1].delayStatus").isEqualTo("NOT_APPLICABLE");
        assertThat(etaAfterStopB)
                .bodyJson()
                .extractingPath("$[2].estimatedArrivalAt")
                .isNotNull();
        assertThat(etaAfterStopB)
                .bodyJson()
                .extractingPath("$[3].estimatedArrivalAt")
                .isNotNull();
        assertThat(etaAfterStopB)
                .bodyJson()
                .extractingPath("$[4].estimatedArrivalAt")
                .isNotNull();

        // when: driver1 completes SEG 2, STOP C, SEG 3 and finishes the trip
        completeStep(driverJwt, tripId, seg2Id);
        completeStep(driverJwt, tripId, stopCId);
        completeStep(driverJwt, tripId, seg3Id);

        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/finish", tripId)
                        .with(driverJwt)
                        .exchange())
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.status")
                .isEqualTo("COMPLETED");

        // then: event_publication completes, trip is COMPLETED, and all step ETAs are NOT_APPLICABLE with null
        // ETA/delay
        awaitEventCompleted(TripCompleted.class, 1);
        awaitAllEventsCompleted();

        assertThat(mvc.get()
                        .uri("/api/v1/trips/{tripId}", tripId)
                        .with(dispatcherJwt)
                        .exchange())
                .hasStatusOk()
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "trip": { "id": "%s", "status": "COMPLETED" },
                          "steps": [
                            { "sequence": 1, "execution": { "status": "COMPLETED" } },
                            { "sequence": 2, "execution": { "status": "COMPLETED" } },
                            { "sequence": 3, "execution": { "status": "COMPLETED" } },
                            { "sequence": 4, "execution": { "status": "COMPLETED" } },
                            { "sequence": 5, "execution": { "status": "COMPLETED" } }
                          ]
                        }
                        """.formatted(tripId));

        assertThat(mvc.get()
                        .uri("/api/v1/trips/{tripId}/eta", tripId)
                        .with(dispatcherJwt)
                        .exchange())
                .hasStatusOk()
                .bodyJson()
                .isLenientlyEqualTo("""
                        [
                          { "routeStepId": "%s", "estimatedArrivalAt": null, "delayStatus": "NOT_APPLICABLE", "delayMinutes": null },
                          { "routeStepId": "%s", "estimatedArrivalAt": null, "delayStatus": "NOT_APPLICABLE", "delayMinutes": null },
                          { "routeStepId": "%s", "estimatedArrivalAt": null, "delayStatus": "NOT_APPLICABLE", "delayMinutes": null },
                          { "routeStepId": "%s", "estimatedArrivalAt": null, "delayStatus": "NOT_APPLICABLE", "delayMinutes": null },
                          { "routeStepId": "%s", "estimatedArrivalAt": null, "delayStatus": "NOT_APPLICABLE", "delayMinutes": null }
                        ]
                        """.formatted(seg1Id, stopBId, seg2Id, stopCId, seg3Id));

        var completedList = mvc.get().uri("/api/v1/trips").with(dispatcherJwt).exchange();
        assertThat(completedList)
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.items[0].status")
                .isEqualTo("COMPLETED");
        assertThat(completedList)
                .bodyJson()
                .extractingPath("$.items[0].completedAt")
                .isNotNull();
    }

    private void completeStep(RequestPostProcessor driverJwt, UUID tripId, UUID stepId) {
        startStep(driverJwt, tripId, stepId);
        finishStep(driverJwt, tripId, stepId);
    }

    private void startStep(RequestPostProcessor driverJwt, UUID tripId, UUID stepId) {
        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/steps/{stepId}/start", tripId, stepId)
                        .with(driverJwt)
                        .exchange())
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.status")
                .isEqualTo("IN_PROGRESS");
    }

    private void finishStep(RequestPostProcessor driverJwt, UUID tripId, UUID stepId) {
        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/steps/{stepId}/finish", tripId, stepId)
                        .with(driverJwt)
                        .exchange())
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.status")
                .isEqualTo("COMPLETED");
    }

    private void awaitEventCompleted(Class<?> eventType, long expectedCount) {
        Awaitility.await()
                .atMost(Duration.ofSeconds(10))
                .pollInterval(Duration.ofMillis(50))
                .untilAsserted(() -> {
                    long completedCount = jdbcClient
                            .sql("""
                                    SELECT COUNT(*)
                                    FROM event_publication
                                    WHERE event_type = :eventType
                                      AND completion_date IS NOT NULL
                                    """)
                            .param("eventType", eventType.getName())
                            .query(Long.class)
                            .single();
                    assertThat(completedCount).isEqualTo(expectedCount);
                });
    }

    private void awaitAllEventsCompleted() {
        Awaitility.await()
                .atMost(Duration.ofSeconds(10))
                .pollInterval(Duration.ofMillis(50))
                .untilAsserted(() -> {
                    long incompleteCount = jdbcClient
                            .sql("SELECT COUNT(*) FROM event_publication WHERE completion_date IS NULL")
                            .query(Long.class)
                            .single();
                    assertThat(incompleteCount).isZero();
                });
    }

    private Map<UUID, Map<String, Object>> loadEtaByStepId(UUID tripId) {
        return jdbcClient.sql("""
                        SELECT route_step_id, estimated_arrival_at, delay_minutes, delay_status
                        FROM trip_step_eta
                        WHERE trip_execution_id = :tripId
                        """).param("tripId", tripId).query().listOfRows().stream()
                .collect(Collectors.toMap(row -> (UUID) row.get("route_step_id"), row -> row));
    }
}
