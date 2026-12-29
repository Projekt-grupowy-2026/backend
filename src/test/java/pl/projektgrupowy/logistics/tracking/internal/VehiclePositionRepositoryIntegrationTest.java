package pl.projektgrupowy.logistics.tracking.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.PrecisionModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import pl.projektgrupowy.logistics.testsupport.RepositoryIntegrationTest;

@RepositoryIntegrationTest
class VehiclePositionRepositoryIntegrationTest {

    private static final GeometryFactory GEOMETRY_FACTORY = new GeometryFactory(new PrecisionModel(), 4326);
    private static final Instant BASE_TIME = Instant.parse("2026-12-10T09:00:00Z");

    @Autowired
    private VehiclePositionRepository vehiclePositionRepository;

    @Autowired
    private DataSource dataSource;

    @Test
    void shouldReturnLatestSampleByRecordedAtPerTrip_whenOlderSampleIsInsertedLater() {
        // given
        UUID dispatcherId = insertParticipant("dispatcher-sub-1", "Dispatcher", "DISPATCHER");
        UUID driverId = insertParticipant("driver-sub-1", "Driver", "DRIVER");
        UUID tripA = insertTripExecution(dispatcherId, driverId, "Route A");
        UUID tripB = insertTripExecution(dispatcherId, driverId, "Route B");
        UUID tripWithoutSamples = insertTripExecution(dispatcherId, driverId, "Route C");
        UUID excludedTripWithSample = insertTripExecution(dispatcherId, driverId, "Route D");

        UUID tripALatestId = UUID.randomUUID();
        vehiclePositionRepository.save(position(
                tripALatestId,
                tripA,
                53.0,
                19.0,
                "45.00",
                SharingState.DISABLED,
                BASE_TIME.plusSeconds(120),
                BASE_TIME.plusSeconds(121)));
        // Late-arriving older measurement has a newer receivedAt, but recordedAt is older.
        vehiclePositionRepository.save(position(
                UUID.randomUUID(),
                tripA,
                54.352,
                18.6466,
                "70.00",
                SharingState.ENABLED,
                BASE_TIME.plusSeconds(60),
                BASE_TIME.plusSeconds(130)));

        UUID tripBLatestId = UUID.randomUUID();
        vehiclePositionRepository.save(position(
                UUID.randomUUID(),
                tripB,
                51.7592,
                19.455,
                "55.00",
                SharingState.ENABLED,
                BASE_TIME.plusSeconds(30),
                BASE_TIME.plusSeconds(31)));
        vehiclePositionRepository.save(position(
                tripBLatestId,
                tripB,
                52.2297,
                21.0122,
                "80.00",
                SharingState.ENABLED,
                BASE_TIME.plusSeconds(90),
                BASE_TIME.plusSeconds(91)));
        vehiclePositionRepository.save(position(
                UUID.randomUUID(),
                excludedTripWithSample,
                50.0647,
                19.945,
                "65.00",
                SharingState.ENABLED,
                BASE_TIME.plusSeconds(150),
                BASE_TIME.plusSeconds(151)));

        // when
        Map<UUID, VehiclePositionEntity> latestByTripId =
                vehiclePositionRepository
                        .findLatestByTripExecutionIds(List.of(tripA, tripB, tripWithoutSamples))
                        .stream()
                        .collect(Collectors.toMap(VehiclePositionEntity::getTripExecutionId, Function.identity()));

        // then
        assertThat(latestByTripId).containsOnlyKeys(tripA, tripB);
        assertThat(latestByTripId.get(tripA).getId()).isEqualTo(tripALatestId);
        assertThat(latestByTripId.get(tripA).getSharingState()).isEqualTo(SharingState.DISABLED);
        assertThat(latestByTripId.get(tripA).getPosition().getY()).isEqualTo(53.0);
        assertThat(latestByTripId.get(tripA).getPosition().getX()).isEqualTo(19.0);
        assertThat(latestByTripId.get(tripB).getId()).isEqualTo(tripBLatestId);
        assertThat(latestByTripId.get(tripB).getSpeedKmh()).isEqualByComparingTo("80.00");
    }

    @Test
    void shouldBreakTiesDeterministicallyByReceivedAtThenIdDesc_whenRecordedAtMatches() {
        // given
        UUID dispatcherId = insertParticipant("dispatcher-sub-1", "Dispatcher", "DISPATCHER");
        UUID driverId = insertParticipant("driver-sub-1", "Driver", "DRIVER");
        UUID tripReceivedTie = insertTripExecution(dispatcherId, driverId, "Route Received Tie");
        UUID tripIdTie = insertTripExecution(dispatcherId, driverId, "Route ID Tie");

        UUID newerReceivedLowId = UUID.fromString("00000000-0000-4000-8000-000000000001");
        UUID olderReceivedHighId = UUID.fromString("00000000-0000-4000-8000-000000000099");
        vehiclePositionRepository.save(position(
                olderReceivedHighId,
                tripReceivedTie,
                54.0,
                18.0,
                "50.00",
                SharingState.ENABLED,
                BASE_TIME,
                BASE_TIME.plusSeconds(1)));
        vehiclePositionRepository.save(position(
                newerReceivedLowId,
                tripReceivedTie,
                54.1,
                18.1,
                "52.00",
                SharingState.DISABLED,
                BASE_TIME,
                BASE_TIME.plusSeconds(2)));

        UUID highId = UUID.fromString("00000000-0000-4000-8000-000000000002");
        UUID lowId = UUID.fromString("00000000-0000-4000-8000-000000000001");
        vehiclePositionRepository.save(position(
                highId, tripIdTie, 52.1, 21.1, "60.00", SharingState.DISABLED, BASE_TIME, BASE_TIME.plusSeconds(1)));
        vehiclePositionRepository.save(position(
                lowId, tripIdTie, 52.0, 21.0, "58.00", SharingState.ENABLED, BASE_TIME, BASE_TIME.plusSeconds(1)));

        // when
        Map<UUID, VehiclePositionEntity> latestByTripId =
                vehiclePositionRepository.findLatestByTripExecutionIds(List.of(tripReceivedTie, tripIdTie)).stream()
                        .collect(Collectors.toMap(VehiclePositionEntity::getTripExecutionId, Function.identity()));

        // then
        assertThat(latestByTripId).containsOnlyKeys(tripReceivedTie, tripIdTie);
        assertThat(latestByTripId.get(tripReceivedTie).getId()).isEqualTo(newerReceivedLowId);
        assertThat(latestByTripId.get(tripIdTie).getId()).isEqualTo(highId);
    }

    private UUID insertParticipant(String subject, String displayName, String role) {
        UUID id = UUID.randomUUID();
        JdbcClient.create(dataSource)
                .sql("""
                        INSERT INTO participant (id, keycloak_subject, display_name, role)
                        VALUES (:id, :subject, :displayName, :role)
                        """)
                .param("id", id)
                .param("subject", subject)
                .param("displayName", displayName)
                .param("role", role)
                .update();
        return id;
    }

    private UUID insertTripExecution(UUID dispatcherId, UUID driverId, String routeName) {
        JdbcClient jdbc = JdbcClient.create(dataSource);
        UUID routeId = UUID.randomUUID();
        UUID assignmentId = UUID.randomUUID();
        UUID tripId = UUID.randomUUID();

        jdbc.sql("""
                        INSERT INTO route_plan (
                            id, name, status, start_point_name, start_point,
                            end_point_name, end_point, created_by_participant_id, created_at, updated_at)
                        VALUES (
                            :id, :name, 'ASSIGNED', 'Start', ST_GeogFromText('SRID=4326;POINT(18.6466 54.352)'),
                            'End', ST_GeogFromText('SRID=4326;POINT(21.0122 52.2297)'),
                            :createdBy, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                        """)
                .param("id", routeId)
                .param("name", routeName)
                .param("createdBy", dispatcherId)
                .update();

        jdbc.sql("""
                        INSERT INTO route_assignment (id, route_plan_id, driver_participant_id, assigned_at)
                        VALUES (:id, :routePlanId, :driverId, CURRENT_TIMESTAMP)
                        """)
                .param("id", assignmentId)
                .param("routePlanId", routeId)
                .param("driverId", driverId)
                .update();

        jdbc.sql("""
                        INSERT INTO trip_execution (id, route_assignment_id, status, started_at, created_at)
                        VALUES (:id, :assignmentId, 'IN_PROGRESS', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                        """).param("id", tripId).param("assignmentId", assignmentId).update();

        return tripId;
    }

    private static VehiclePositionEntity position(
            UUID id,
            UUID tripId,
            double latitude,
            double longitude,
            String speedKmh,
            SharingState sharingState,
            Instant recordedAt,
            Instant receivedAt) {
        return new VehiclePositionEntity(
                id,
                tripId,
                GEOMETRY_FACTORY.createPoint(new Coordinate(longitude, latitude)),
                new BigDecimal(speedKmh),
                sharingState,
                recordedAt,
                receivedAt);
    }
}
