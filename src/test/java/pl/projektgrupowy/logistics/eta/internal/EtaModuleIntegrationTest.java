package pl.projektgrupowy.logistics.eta.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static pl.projektgrupowy.logistics.testsupport.TestJwts.keycloakJwt;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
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
import pl.projektgrupowy.logistics.tracking.TripCreated;
import pl.projektgrupowy.logistics.tracking.TripId;
import pl.projektgrupowy.logistics.tracking.TripStarted;
import pl.projektgrupowy.logistics.tracking.TripStepCompleted;
import pl.projektgrupowy.logistics.tracking.TripStepStarted;
import pl.projektgrupowy.logistics.tracking.VehiclePositionRecorded;

@ApplicationIntegrationTest
@AutoConfigureMockMvc
class EtaModuleIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private ParticipantResolver participantResolver;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private EtaRecalculationService etaRecalculationService;

    @Autowired
    private Clock clock;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void shouldInitializeUnknownEtaEntries_whenRouteIsAssignedAndTripIsPlanned() {
        // given
        ParticipantId driver = participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);
        Instant plannedStartAt = clock.instant().plus(Duration.ofMinutes(30)).truncatedTo(ChronoUnit.SECONDS);
        UUID routeId = createMultiStopRoute("Planned ETA route", plannedStartAt);

        // when
        UUID tripId = assignRouteAndGetTripId(routeId, driver.value());

        // then: TripCreated initializes UNKNOWN ETAs for all ordered route steps while trip is PLANNED
        awaitEventCompleted(TripCreated.class, 1);

        List<UUID> stepIds = orderedStepIds(tripId);
        assertThat(stepIds).hasSize(3);

        var etaResponse = mvc.get()
                .uri("/api/v1/trips/{tripId}/eta", tripId)
                .with(keycloakJwt("dispatcher-sub-1", "dispatcher"))
                .exchange();
        assertThat(etaResponse).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                [
                  { "tripId": "%s", "routeStepId": "%s", "estimatedArrivalAt": null, "delayMinutes": null, "delayStatus": "UNKNOWN" },
                  { "tripId": "%s", "routeStepId": "%s", "estimatedArrivalAt": null, "delayMinutes": null, "delayStatus": "UNKNOWN" },
                  { "tripId": "%s", "routeStepId": "%s", "estimatedArrivalAt": null, "delayMinutes": null, "delayStatus": "UNKNOWN" }
                ]
                """.formatted(
                        tripId, stepIds.get(0), tripId, stepIds.get(1), tripId, stepIds.get(2)));
        assertThat(etaResponse)
                .bodyJson()
                .extractingPath("$[*].routeStepId")
                .isEqualTo(stepIds.stream().map(UUID::toString).toList());

        var tripsResponse = mvc.get().uri("/api/v1/trips").with(keycloakJwt("dispatcher-sub-1", "dispatcher"));
        assertThat(tripsResponse).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "items": [
                    {
                      "id": "%s",
                      "status": "PLANNED",
                      "eta": {
                        "tripId": "%s",
                        "routeStepId": "%s",
                        "estimatedArrivalAt": null,
                        "delayMinutes": null,
                        "delayStatus": "UNKNOWN"
                      }
                    }
                  ]
                }
                """.formatted(
                        tripId, tripId, stepIds.get(0)));
    }

    @Test
    void shouldRecalculateAndExposeEtaAcrossTripLifecycle_whenTrackingEventsArePublished() {
        // given: a multi-stop route whose plannedStartAt is 15 minutes in the past so startTrip is initially DELAYED
        ParticipantId driver = participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);
        Instant plannedStartAt = clock.instant().minus(Duration.ofMinutes(15)).truncatedTo(ChronoUnit.SECONDS);
        UUID routeId = createMultiStopRoute("Gdansk-Lodz-Warsaw", plannedStartAt);
        UUID tripId = assignRouteAndGetTripId(routeId, driver.value());

        List<UUID> stepIds = orderedStepIds(tripId);
        assertThat(stepIds).hasSize(3);
        UUID segment1StepId = stepIds.get(0);
        UUID stopStepId = stepIds.get(1);
        UUID segment2StepId = stepIds.get(2);

        // when: driver starts the trip
        assertThat(mvc.post().uri("/api/v1/trips/{tripId}/start", tripId).with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk();

        // then: TripStarted event completes asynchronously and all 3 steps are DELAYED
        awaitEventCompleted(TripStarted.class, 1);
        Map<UUID, Map<String, Object>> afterStart = loadEtaByStepId(tripId);
        assertThat(afterStart).hasSize(3);
        for (UUID stepId : stepIds) {
            assertThat(afterStart.get(stepId).get("delay_status")).isEqualTo("DELAYED");
            assertThat(((Number) afterStart.get(stepId).get("delay_minutes")).intValue())
                    .isGreaterThanOrEqualTo(14);
            assertThat(afterStart.get(stepId).get("estimated_arrival_at")).isNotNull();
        }
        Instant initialSegment1Eta =
                ((Timestamp) afterStart.get(segment1StepId).get("estimated_arrival_at")).toInstant();

        // when: driver sends a fresh GPS fix right at Lodz stop with 80 km/h
        Instant recordedAt = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/locations", tripId)
                        .with(keycloakJwt("driver-sub-a", "driver"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "recordedAt": "%s",
                                  "position": { "latitude": 51.7592, "longitude": 19.455 },
                                  "speedKmh": 80.0,
                                  "sharingState": "ENABLED"
                                }
                                """.formatted(recordedAt)))
                .hasStatus(HttpStatus.CREATED);

        // then: VehiclePositionRecorded completes and ETA improves to ON_TIME
        awaitEventCompleted(VehiclePositionRecorded.class, 1);
        Map<UUID, Map<String, Object>> afterGps = loadEtaByStepId(tripId);
        Instant updatedSegment1Eta = ((Timestamp) afterGps.get(segment1StepId).get("estimated_arrival_at")).toInstant();
        assertThat(updatedSegment1Eta).isBefore(initialSegment1Eta);
        for (UUID stepId : stepIds) {
            assertThat(afterGps.get(stepId).get("delay_status")).isEqualTo("ON_TIME");
            assertThat(((Number) afterGps.get(stepId).get("delay_minutes")).intValue())
                    .isZero();
        }

        // then: GET /api/v1/trips/{tripId}/eta returns items in exact route step sequence order
        var etaResponse = mvc.get()
                .uri("/api/v1/trips/{tripId}/eta", tripId)
                .with(keycloakJwt("dispatcher-sub-1", "dispatcher"))
                .exchange();
        assertThat(etaResponse).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                [
                  { "tripId": "%s", "routeStepId": "%s", "delayStatus": "ON_TIME", "delayMinutes": 0 },
                  { "tripId": "%s", "routeStepId": "%s", "delayStatus": "ON_TIME", "delayMinutes": 0 },
                  { "tripId": "%s", "routeStepId": "%s", "delayStatus": "ON_TIME", "delayMinutes": 0 }
                ]
                """.formatted(
                        tripId, segment1StepId, tripId, stopStepId, tripId, segment2StepId));
        assertThat(etaResponse)
                .bodyJson()
                .extractingPath("$[*].routeStepId")
                .isEqualTo(stepIds.stream().map(UUID::toString).toList());

        // then: GET /api/v1/trips selects the first non-completed step (segment 1)
        var listAfterGps = mvc.get().uri("/api/v1/trips").with(keycloakJwt("dispatcher-sub-1", "dispatcher"));
        assertThat(listAfterGps).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "items": [
                    {
                      "id": "%s",
                      "eta": {
                        "tripId": "%s",
                        "routeStepId": "%s",
                        "delayStatus": "ON_TIME",
                        "delayMinutes": 0
                      }
                    }
                  ]
                }
                """.formatted(
                        tripId, tripId, segment1StepId));

        // when: driver completes segment 1 and starts the stop
        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/steps/{stepId}/start", tripId, segment1StepId)
                        .with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk();
        awaitEventCompleted(TripStepStarted.class, 1);

        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/steps/{stepId}/finish", tripId, segment1StepId)
                        .with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk();
        awaitEventCompleted(TripStepCompleted.class, 1);

        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/steps/{stepId}/start", tripId, stopStepId)
                        .with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk();
        awaitEventCompleted(TripStepStarted.class, 2);

        // then: segment 1 and IN_PROGRESS stop are NOT_APPLICABLE, monitoring list advances to stop, details match per
        // step
        var listAtStop = mvc.get().uri("/api/v1/trips").with(keycloakJwt("dispatcher-sub-1", "dispatcher"));
        assertThat(listAtStop).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "items": [
                    {
                      "id": "%s",
                      "eta": {
                        "tripId": "%s",
                        "routeStepId": "%s",
                        "estimatedArrivalAt": null,
                        "delayStatus": "NOT_APPLICABLE",
                        "delayMinutes": null
                      }
                    }
                  ]
                }
                """.formatted(tripId, tripId, stopStepId));

        var detailsAtStop =
                mvc.get().uri("/api/v1/trips/{tripId}", tripId).with(keycloakJwt("dispatcher-sub-1", "dispatcher"));
        assertThat(detailsAtStop).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "steps": [
                    {
                      "sequence": 1,
                      "eta": {
                        "routeStepId": "%s",
                        "estimatedArrivalAt": null,
                        "delayMinutes": null,
                        "delayStatus": "NOT_APPLICABLE"
                      }
                    },
                    {
                      "sequence": 2,
                      "eta": {
                        "routeStepId": "%s",
                        "estimatedArrivalAt": null,
                        "delayMinutes": null,
                        "delayStatus": "NOT_APPLICABLE"
                      }
                    },
                    {
                      "sequence": 3,
                      "eta": {
                        "routeStepId": "%s",
                        "delayMinutes": 0,
                        "delayStatus": "ON_TIME"
                      }
                    }
                  ]
                }
                """.formatted(
                        segment1StepId, stopStepId, segment2StepId));

        // when: driver finishes the stop, completes segment 2, and finishes the trip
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
                .hasStatusOk();

        // then: TripCompleted completes and all steps become NOT_APPLICABLE with null ETA and delay
        awaitEventCompleted(TripCompleted.class, 1);
        awaitAllEventsCompleted();

        Map<UUID, Map<String, Object>> afterComplete = loadEtaByStepId(tripId);
        for (UUID stepId : stepIds) {
            assertThat(afterComplete.get(stepId).get("delay_status")).isEqualTo("NOT_APPLICABLE");
            assertThat(afterComplete.get(stepId).get("estimated_arrival_at")).isNull();
            assertThat(afterComplete.get(stepId).get("delay_minutes")).isNull();
        }
    }

    @Test
    void shouldRejectInconsistentEtaRow_whenDelayStatusAndMinutesDisagree() {
        // given
        ParticipantId driver = participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);
        UUID routeId = createMultiStopRoute("Constraint route", clock.instant().truncatedTo(ChronoUnit.SECONDS));
        UUID tripId = assignRouteAndGetTripId(routeId, driver.value());
        UUID stepId = orderedStepIds(tripId).getFirst();

        // when & then: database check constraint rejects DELAYED with delay_minutes = 0
        assertThatThrownBy(() -> jdbcClient
                        .sql("""
                                INSERT INTO trip_step_eta (
                                    trip_execution_id, route_step_id, estimated_arrival_at,
                                    delay_minutes, delay_status, calculated_at)
                                VALUES (:tripId, :stepId, CURRENT_TIMESTAMP, 0, 'DELAYED', CURRENT_TIMESTAMP)
                                """)
                        .param("tripId", tripId)
                        .param("stepId", stepId)
                        .update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void shouldEnforceEtaEndpointAccessPoliciesAndNotFoundResponse() {
        // given
        ParticipantId driver = participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);
        UUID routeId =
                createMultiStopRoute("Access policy route", clock.instant().truncatedTo(ChronoUnit.SECONDS));
        UUID tripId = assignRouteAndGetTripId(routeId, driver.value());

        // when & then: unknown trip returns 404; driver and client receive 403
        assertThat(mvc.get()
                        .uri("/api/v1/trips/{tripId}/eta", UUID.randomUUID())
                        .with(keycloakJwt("dispatcher-sub-1", "dispatcher")))
                .hasStatus(HttpStatus.NOT_FOUND)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 404,
                          "code": "TRIP_NOT_FOUND"
                        }
                        """);
        assertThat(mvc.get().uri("/api/v1/trips/{tripId}/eta", tripId).with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(mvc.get().uri("/api/v1/trips/{tripId}/eta", tripId).with(keycloakJwt("client-sub-1", "client")))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void shouldSerializeAndUpsertCleanly_whenRecalculateRunsConcurrentlyForSameTrip() throws Exception {
        // given
        ParticipantId driver = participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);
        UUID routeId =
                createMultiStopRoute("Concurrent ETA route", clock.instant().truncatedTo(ChronoUnit.SECONDS));
        UUID tripId = assignRouteAndGetTripId(routeId, driver.value());
        assertThat(mvc.post().uri("/api/v1/trips/{tripId}/start", tripId).with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk();
        awaitEventCompleted(TripStarted.class, 1);

        int threads = 4;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>(threads);

        // when
        try (var executor = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    try {
                        go.await();
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(ex);
                    }
                    etaRecalculationService.recalculate(new TripId(tripId));
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            for (Future<?> future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        }

        // then
        long rowCount = jdbcClient
                .sql("SELECT COUNT(*) FROM trip_step_eta WHERE trip_execution_id = :tripId")
                .param("tripId", tripId)
                .query(Long.class)
                .single();
        assertThat(rowCount).isEqualTo(3);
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

    private UUID createMultiStopRoute(String name, Instant plannedStartAt) {
        var created = mvc.post()
                .uri("/api/v1/routes")
                .with(keycloakJwt("dispatcher-sub-1", "dispatcher"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                          "name": "%s",
                          "plannedStartAt": "%s",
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
                        """.formatted(name, plannedStartAt))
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
