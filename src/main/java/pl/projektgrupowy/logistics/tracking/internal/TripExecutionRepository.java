package pl.projektgrupowy.logistics.tracking.internal;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface TripExecutionRepository extends JpaRepository<TripExecutionEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM TripExecutionEntity t WHERE t.id = :id")
    Optional<TripExecutionEntity> findByIdForUpdate(UUID id);

    Optional<TripExecutionEntity> findFirstByRouteAssignmentIdOrderByCreatedAtDescIdDesc(UUID routeAssignmentId);

    List<TripExecutionEntity> findByRouteAssignmentIdInOrderByCreatedAtDescIdDesc(Collection<UUID> routeAssignmentIds);

    List<TripExecutionEntity> findAllByOrderByCreatedAtDescIdDesc();

    List<TripExecutionEntity> findByStatusOrderByCreatedAtDescIdDesc(TripExecutionStatus status);

    boolean existsByRouteAssignmentIdAndStatusNot(UUID routeAssignmentId, TripExecutionStatus status);
}
