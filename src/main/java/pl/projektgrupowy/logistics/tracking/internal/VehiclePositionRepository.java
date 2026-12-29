package pl.projektgrupowy.logistics.tracking.internal;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface VehiclePositionRepository extends JpaRepository<VehiclePositionEntity, UUID> {

    Optional<VehiclePositionEntity> findFirstByTripExecutionIdOrderByRecordedAtDescReceivedAtDescIdDesc(
            UUID tripExecutionId);

    @Query(value = """
                    SELECT vp.id, vp.trip_execution_id, vp.position, vp.speed_kmh, vp.sharing_state, vp.recorded_at, vp.received_at
                    FROM unnest(CAST(:tripExecutionIds AS uuid[])) AS req(trip_execution_id)
                    CROSS JOIN LATERAL (
                        SELECT id, trip_execution_id, position, speed_kmh, sharing_state, recorded_at, received_at
                        FROM vehicle_position
                        WHERE trip_execution_id = req.trip_execution_id
                        ORDER BY recorded_at DESC, received_at DESC, id DESC
                        LIMIT 1
                    ) vp
                    """, nativeQuery = true)
    List<VehiclePositionEntity> findLatestByTripExecutionIds(@Param("tripExecutionIds") UUID[] tripExecutionIds);

    default List<VehiclePositionEntity> findLatestByTripExecutionIds(Collection<UUID> tripExecutionIds) {
        if (tripExecutionIds == null || tripExecutionIds.isEmpty()) {
            return List.of();
        }
        return findLatestByTripExecutionIds(tripExecutionIds.stream().distinct().toArray(UUID[]::new));
    }
}
