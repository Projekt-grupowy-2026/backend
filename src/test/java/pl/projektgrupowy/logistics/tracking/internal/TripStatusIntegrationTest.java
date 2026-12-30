package pl.projektgrupowy.logistics.tracking.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.projektgrupowy.logistics.testsupport.TestJwts.keycloakJwt;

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

@ApplicationIntegrationTest
@AutoConfigureMockMvc
class TripStatusIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private ParticipantResolver participantResolver;

    @Autowired
    private JdbcClient jdbcClient;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void shouldReflectLifecycleTransitionsImmediatelyInListAndDetails_whenDispatcherMonitorsAndDriverExecutesTrip() {
        // given: two routes assigned to driver A and driver B
        ParticipantId driverA = participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);
        ParticipantId driverB = participantResolver.resolveOrCreate("driver-sub-b", "Driver B", ParticipantRole.DRIVER);
        UUID routeA = createRouteWithStop("Gdansk-Warsaw delivery");
        UUID routeB = createRouteWithStop("Krakow-Poznan delivery");
        UUID tripA = assignRouteAndGetTripId(routeA, driverA.value());
        UUID tripB = assignRouteAndGetTripId(routeB, driverB.value());
        UUID assignmentA = getAssignmentId(routeA);

        // when: dispatcher lists all trips and filters by PLANNED
        var allInitial = mvc.get().uri("/api/v1/trips").with(keycloakJwt("dispatcher-sub-1", "dispatcher"));
        var plannedInitial = mvc.get()
                .uri("/api/v1/trips")
                .param("status", "PLANNED")
                .with(keycloakJwt("dispatcher-sub-1", "dispatcher"));
        var inProgressInitial = mvc.get()
                .uri("/api/v1/trips")
                .param("status", "IN_PROGRESS")
                .with(keycloakJwt("dispatcher-sub-1", "dispatcher"));

        // then: both trips are PLANNED
        assertThat(allInitial)
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.items.length()")
                .isEqualTo(2);
        assertThat(plannedInitial)
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.items.length()")
                .isEqualTo(2);
        assertThat(inProgressInitial)
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.items.length()")
                .isEqualTo(0);

        assertThat(mvc.get()
                        .uri("/api/v1/routes/{routeId}", routeA)
                        .with(keycloakJwt("dispatcher-sub-1", "dispatcher")))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.driver.displayName")
                .isEqualTo("Driver A");
        assertThat(mvc.get().uri("/api/v1/routes").with(keycloakJwt("dispatcher-sub-1", "dispatcher")))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.items[*].driver.displayName")
                .asArray()
                .containsExactlyInAnyOrder("Driver A", "Driver B");
        assertThat(mvc.get().uri("/api/v1/driver/routes").with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk()
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "items": [
                            {
                              "tripId": "%s",
                              "tripStatus": "PLANNED",
                              "route": {
                                "driver": { "displayName": "Driver A" }
                              }
                            }
                          ]
                        }
                        """.formatted(tripA));

        // when: driver A starts trip A
        assertThat(mvc.post().uri("/api/v1/trips/{tripId}/start", tripA).with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk();

        // then: dispatcher immediately sees 1 IN_PROGRESS and 1 PLANNED trip
        var inProgressAfterStart = mvc.get()
                .uri("/api/v1/trips")
                .param("status", "IN_PROGRESS")
                .with(keycloakJwt("dispatcher-sub-1", "dispatcher"));
        var plannedAfterStart = mvc.get()
                .uri("/api/v1/trips")
                .param("status", "PLANNED")
                .with(keycloakJwt("dispatcher-sub-1", "dispatcher"));

        assertThat(inProgressAfterStart).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "items": [
                    {
                      "id": "%s",
                      "assignmentId": "%s",
                      "routePlanId": "%s",
                      "status": "IN_PROGRESS",
                      "completedAt": null,
                      "lastPosition": null,
                      "driver": { "id": "%s", "displayName": "Driver A" },
                      "route": {
                        "id": "%s",
                        "name": "Gdansk-Warsaw delivery",
                        "startPointName": "Gdansk depot",
                        "endPointName": "Warsaw warehouse"
                      }
                    }
                  ]
                }
                """.formatted(
                        tripA, assignmentA, routeA, driverA.value(), routeA));
        assertThat(inProgressAfterStart)
                .bodyJson()
                .extractingPath("$.items[0].startedAt")
                .isNotNull();
        assertThat(plannedAfterStart).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "items": [
                    {
                      "id": "%s",
                      "routePlanId": "%s",
                      "status": "PLANNED"
                    }
                  ]
                }
                """.formatted(tripB, routeB));

        // when: dispatcher and driver A fetch full details for trip A
        var dispatcherDetails =
                mvc.get().uri("/api/v1/trips/{tripId}", tripA).with(keycloakJwt("dispatcher-sub-1", "dispatcher"));
        var driverDetails = mvc.get().uri("/api/v1/trips/{tripId}", tripA).with(keycloakJwt("driver-sub-a", "driver"));

        // then: both see IN_PROGRESS trip, full route plan with START/STOP/END points, and 3 PLANNED steps
        String expectedInProgressDetails =
                """
                {
                  "trip": {
                    "id": "%s",
                    "assignmentId": "%s",
                    "routePlanId": "%s",
                    "status": "IN_PROGRESS",
                    "completedAt": null
                  },
                  "route": {
                    "id": "%s",
                    "name": "Gdansk-Warsaw delivery",
                    "status": "ASSIGNED",
                    "startPointName": "Gdansk depot",
                    "endPointName": "Warsaw warehouse",
                    "driver": { "id": "%s", "displayName": "Driver A" },
                    "points": [
                      {
                        "sequence": 1,
                        "pointType": "START",
                        "name": "Gdansk depot",
                        "location": { "latitude": 54.352, "longitude": 18.6466 }
                      },
                      {
                        "sequence": 2,
                        "pointType": "STOP",
                        "name": "Lodz warehouse",
                        "location": { "latitude": 51.7592, "longitude": 19.455 },
                        "stopType": "UNLOADING",
                        "plannedDurationSeconds": 1800
                      },
                      {
                        "sequence": 3,
                        "pointType": "END",
                        "name": "Warsaw warehouse",
                        "location": { "latitude": 52.2297, "longitude": 21.0122 }
                      }
                    ]
                  },
                  "steps": [
                    {
                      "sequence": 1,
                      "stepType": "SEGMENT",
                      "point": { "pointType": "STOP", "name": "Lodz warehouse" },
                      "execution": { "tripId": "%s", "status": "PLANNED" }
                    },
                    {
                      "sequence": 2,
                      "stepType": "STOP",
                      "point": { "pointType": "STOP", "name": "Lodz warehouse" },
                      "execution": { "tripId": "%s", "status": "PLANNED" }
                    },
                    {
                      "sequence": 3,
                      "stepType": "SEGMENT",
                      "point": { "pointType": "END", "name": "Warsaw warehouse" },
                      "execution": { "tripId": "%s", "status": "PLANNED" }
                    }
                  ]
                }
                """.formatted(tripA, assignmentA, routeA, routeA, driverA.value(), tripA, tripA, tripA);

        assertThat(dispatcherDetails).hasStatusOk().bodyJson().isLenientlyEqualTo(expectedInProgressDetails);
        assertThat(dispatcherDetails)
                .bodyJson()
                .extractingPath("$.trip.startedAt")
                .isNotNull();
        assertThat(driverDetails).hasStatusOk().bodyJson().isLenientlyEqualTo(expectedInProgressDetails);
        assertThat(driverDetails).bodyJson().extractingPath("$.trip.startedAt").isNotNull();

        assertThat(mvc.get().uri("/api/v1/driver/routes").with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk()
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "items": [
                            {
                              "tripId": "%s",
                              "tripStatus": "IN_PROGRESS"
                            }
                          ]
                        }
                        """.formatted(tripA));

        // when: driver A completes all steps and finishes trip A
        var stepIds =
                jdbcClient.sql("""
                        SELECT tse.route_step_id
                        FROM trip_step_execution tse
                        JOIN route_step rs ON rs.id = tse.route_step_id
                        WHERE tse.trip_execution_id = :tripId
                        ORDER BY rs.sequence_no ASC
                        """).param("tripId", tripA).query(UUID.class).list();
        for (UUID stepId : stepIds) {
            assertThat(mvc.post()
                            .uri("/api/v1/trips/{tripId}/steps/{stepId}/start", tripA, stepId)
                            .with(keycloakJwt("driver-sub-a", "driver")))
                    .hasStatusOk();
            assertThat(mvc.post()
                            .uri("/api/v1/trips/{tripId}/steps/{stepId}/finish", tripA, stepId)
                            .with(keycloakJwt("driver-sub-a", "driver")))
                    .hasStatusOk();
        }
        assertThat(mvc.post().uri("/api/v1/trips/{tripId}/finish", tripA).with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk();

        // then: dispatcher filter for COMPLETED and driver details immediately reflect COMPLETED + completedAt
        var completedList = mvc.get()
                .uri("/api/v1/trips")
                .param("status", "COMPLETED")
                .with(keycloakJwt("dispatcher-sub-1", "dispatcher"));
        var driverDetailsAfterFinish =
                mvc.get().uri("/api/v1/trips/{tripId}", tripA).with(keycloakJwt("driver-sub-a", "driver"));

        assertThat(completedList).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "items": [
                    {
                      "id": "%s",
                      "status": "COMPLETED"
                    }
                  ]
                }
                """.formatted(tripA));
        assertThat(completedList)
                .bodyJson()
                .extractingPath("$.items[0].completedAt")
                .isNotNull();

        assertThat(driverDetailsAfterFinish).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "trip": {
                    "id": "%s",
                    "status": "COMPLETED"
                  }
                }
                """.formatted(tripA));
        assertThat(driverDetailsAfterFinish)
                .bodyJson()
                .extractingPath("$.trip.startedAt")
                .isNotNull();
        assertThat(driverDetailsAfterFinish)
                .bodyJson()
                .extractingPath("$.trip.completedAt")
                .isNotNull();

        assertThat(mvc.get().uri("/api/v1/driver/routes").with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk()
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "items": [
                            {
                              "tripId": "%s",
                              "tripStatus": "COMPLETED"
                            }
                          ]
                        }
                        """.formatted(tripA));
    }

    @Test
    void shouldReturnNotFound_whenDispatcherOrDriverQueriesNonExistentTrip() {
        // given
        UUID missingTripId = UUID.randomUUID();

        // when
        var dispatcherResult = mvc.get()
                .uri("/api/v1/trips/{tripId}", missingTripId)
                .with(keycloakJwt("dispatcher-sub-1", "dispatcher"));
        var driverResult =
                mvc.get().uri("/api/v1/trips/{tripId}", missingTripId).with(keycloakJwt("driver-sub-a", "driver"));

        // then
        assertThat(dispatcherResult)
                .hasStatus(HttpStatus.NOT_FOUND)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 404,
                          "code": "TRIP_NOT_FOUND"
                        }
                        """);
        assertThat(driverResult)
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

    private UUID createRouteWithStop(String name) {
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

    private UUID getAssignmentId(UUID routeId) {
        return jdbcClient
                .sql("SELECT id FROM route_assignment WHERE route_plan_id = :routeId")
                .param("routeId", routeId)
                .query(UUID.class)
                .single();
    }
}
