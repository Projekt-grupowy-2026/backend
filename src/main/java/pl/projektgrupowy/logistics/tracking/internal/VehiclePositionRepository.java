package pl.projektgrupowy.logistics.tracking.internal;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface VehiclePositionRepository extends JpaRepository<VehiclePositionEntity, UUID> {

    Optional<VehiclePositionEntity> findFirstByTripExecutionIdOrderByRecordedAtDescReceivedAtDescIdDesc(
            UUID tripExecutionId);
}
