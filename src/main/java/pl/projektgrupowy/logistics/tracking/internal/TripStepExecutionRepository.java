package pl.projektgrupowy.logistics.tracking.internal;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface TripStepExecutionRepository extends JpaRepository<TripStepExecutionEntity, UUID> {

    List<TripStepExecutionEntity> findByTripExecutionId(UUID tripExecutionId);

    boolean existsByTripExecutionIdAndStatusNot(UUID tripExecutionId, TripExecutionStatus status);
}
