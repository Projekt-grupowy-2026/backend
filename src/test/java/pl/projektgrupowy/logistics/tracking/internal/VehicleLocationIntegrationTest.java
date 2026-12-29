package pl.projektgrupowy.logistics.tracking.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static pl.projektgrupowy.logistics.testsupport.TestJwts.keycloakJwt;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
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
import pl.projektgrupowy.logistics.tracking.VehiclePositionRecorded;

@ApplicationIntegrationTest
@AutoConfigureMockMvc
class VehicleLocationIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private ParticipantResolver participantResolver;

    @Autowired
    private JdbcClient jdbcClient;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void shouldPersistPostgisPointAndPublishModulithEvent_whenDriverSubmitsLocationForInProgressTrip() {
        // given
        ParticipantId driver = participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);
        UUID routeId = createRoute("Gdansk-Warsaw route");
        UUID tripId = assignRouteAndGetTripId(routeId, driver.value());
        assertThat(mvc.post().uri("/api/v1/trips/{tripId}/start", tripId).with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk();

        // when
        var result = mvc.post()
                .uri("/api/v1/trips/{tripId}/locations", tripId)
                .with(keycloakJwt("driver-sub-a", "driver"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                          "recordedAt": "2026-12-10T09:05:12Z",
                          "position": {
                            "latitude": 54.352,
                            "longitude": 18.6466
                          },
                          "speedKmh": 63.555,
                          "sharingState": "ENABLED"
                        }
                        """)
                .exchange();

        // then
        assertThat(result).hasStatus(HttpStatus.CREATED).bodyJson().isLenientlyEqualTo("""
                {
                  "recordedAt": "2026-12-10T09:05:12Z",
                  "position": {
                    "latitude": 54.352,
                    "longitude": 18.6466
                  },
                  "speedKmh": 63.56,
                  "sharingState": "ENABLED"
                }
                """);
        assertThat(result).bodyJson().extractingPath("$.receivedAt").isNotNull();

        Map<String, Object> persisted =
                jdbcClient.sql("""
                        SELECT ST_Y(position::geometry) AS lat,
                               ST_X(position::geometry) AS lon,
                               speed_kmh,
                               sharing_state,
                               recorded_at
                        FROM vehicle_position
                        WHERE trip_execution_id = :tripId
                        """).param("tripId", tripId).query().singleRow();
        assertThat(((Number) persisted.get("lat")).doubleValue()).isCloseTo(54.352, within(1e-6));
        assertThat(((Number) persisted.get("lon")).doubleValue()).isCloseTo(18.6466, within(1e-6));
        assertThat((BigDecimal) persisted.get("speed_kmh")).isEqualByComparingTo("63.56");
        assertThat(persisted.get("sharing_state")).isEqualTo("ENABLED");
        assertThat(((Timestamp) persisted.get("recorded_at")).toInstant())
                .isEqualTo(Instant.parse("2026-12-10T09:05:12Z"));

        Map<String, Object> publishedEvent = jdbcClient
                .sql("""
                        SELECT serialized_event::jsonb -> 'tripId' ->> 'value' AS trip_id,
                               (serialized_event::jsonb ->> 'latitude')::double precision AS latitude,
                               (serialized_event::jsonb ->> 'longitude')::double precision AS longitude,
                               (serialized_event::jsonb ->> 'speedKmh')::double precision AS speed_kmh
                        FROM event_publication
                        WHERE event_type = :eventType
                        """)
                .param("eventType", VehiclePositionRecorded.class.getName())
                .query()
                .singleRow();
        assertThat(publishedEvent.get("trip_id")).isEqualTo(tripId.toString());
        assertThat(((Number) publishedEvent.get("latitude")).doubleValue()).isCloseTo(54.352, within(1e-6));
        assertThat(((Number) publishedEvent.get("longitude")).doubleValue()).isCloseTo(18.6466, within(1e-6));
        assertThat(((Number) publishedEvent.get("speed_kmh")).doubleValue()).isCloseTo(63.56, within(1e-6));
    }

    @Test
    void shouldRejectLocationWithConflict_whenTripIsPlannedOrCompleted() {
        // given
        ParticipantId driver = participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);
        UUID routeId = createRoute("Lifecycle route");
        UUID tripId = assignRouteAndGetTripId(routeId, driver.value());

        String payload = """
                {
                  "recordedAt": "2026-12-10T09:05:12Z",
                  "position": { "latitude": 54.352, "longitude": 18.6466 },
                  "speedKmh": 63.5,
                  "sharingState": "ENABLED"
                }
                """;

        // when: trip is PLANNED
        var plannedResult = mvc.post()
                .uri("/api/v1/trips/{tripId}/locations", tripId)
                .with(keycloakJwt("driver-sub-a", "driver"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload)
                .exchange();

        // then
        assertThat(plannedResult)
                .hasStatus(HttpStatus.CONFLICT)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 409,
                          "code": "TRIP_CONFLICT"
                        }
                        """);

        // when: trip is started, all steps are completed, and trip is finished
        assertThat(mvc.post().uri("/api/v1/trips/{tripId}/start", tripId).with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk();
        var stepIds =
                jdbcClient.sql("""
                        SELECT tse.route_step_id
                        FROM trip_step_execution tse
                        JOIN route_step rs ON rs.id = tse.route_step_id
                        WHERE tse.trip_execution_id = :tripId
                        ORDER BY rs.sequence_no ASC
                        """).param("tripId", tripId).query(UUID.class).list();
        for (UUID stepId : stepIds) {
            assertThat(mvc.post()
                            .uri("/api/v1/trips/{tripId}/steps/{stepId}/start", tripId, stepId)
                            .with(keycloakJwt("driver-sub-a", "driver")))
                    .hasStatusOk();
            assertThat(mvc.post()
                            .uri("/api/v1/trips/{tripId}/steps/{stepId}/finish", tripId, stepId)
                            .with(keycloakJwt("driver-sub-a", "driver")))
                    .hasStatusOk();
        }
        assertThat(mvc.post().uri("/api/v1/trips/{tripId}/finish", tripId).with(keycloakJwt("driver-sub-a", "driver")))
                .hasStatusOk();

        var completedResult = mvc.post()
                .uri("/api/v1/trips/{tripId}/locations", tripId)
                .with(keycloakJwt("driver-sub-a", "driver"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload)
                .exchange();

        // then
        assertThat(completedResult)
                .hasStatus(HttpStatus.CONFLICT)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 409,
                          "code": "TRIP_CONFLICT"
                        }
                        """);

        long positionCount = jdbcClient
                .sql("SELECT COUNT(*) FROM vehicle_position WHERE trip_execution_id = :tripId")
                .param("tripId", tripId)
                .query(Long.class)
                .single();
        assertThat(positionCount).isZero();

        long eventCount = jdbcClient
                .sql("SELECT COUNT(*) FROM event_publication WHERE event_type = :eventType")
                .param("eventType", VehiclePositionRecorded.class.getName())
                .query(Long.class)
                .single();
        assertThat(eventCount).isZero();
    }

    @Test
    void shouldReturnNotFound_whenDriverSubmitsLocationForNonExistentTrip() {
        // given
        participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);

        // when
        var result = mvc.post()
                .uri("/api/v1/trips/{tripId}/locations", UUID.randomUUID())
                .with(keycloakJwt("driver-sub-a", "driver"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                          "recordedAt": "2026-12-10T09:05:12Z",
                          "position": { "latitude": 54.352, "longitude": 18.6466 },
                          "speedKmh": 63.5,
                          "sharingState": "ENABLED"
                        }
                        """)
                .exchange();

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
}
