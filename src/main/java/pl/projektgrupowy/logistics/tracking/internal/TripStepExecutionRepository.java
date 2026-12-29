package pl.projektgrupowy.logistics.tracking.internal;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface TripStepExecutionRepository extends JpaRepository<TripStepExecutionEntity, UUID> {

    List<TripStepExecutionEntity> findByTripExecutionId(UUID tripExecutionId);

    List<TripStepExecutionEntity> findByTripExecutionIdIn(Collection<UUID> tripExecutionIds);

    boolean existsByTripExecutionIdAndStatusNot(UUID tripExecutionId, TripExecutionStatus status);
}
