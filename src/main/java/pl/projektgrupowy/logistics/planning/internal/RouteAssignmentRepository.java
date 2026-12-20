package pl.projektgrupowy.logistics.planning.internal;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface RouteAssignmentRepository extends JpaRepository<RouteAssignmentEntity, UUID> {

    boolean existsByRoutePlanIdAndRevokedAtIsNull(UUID routePlanId);

    boolean existsByRoutePlanId(UUID routePlanId);

    List<RouteAssignmentEntity> findByRoutePlanIdInAndRevokedAtIsNull(Collection<UUID> routePlanIds);

    List<RouteAssignmentEntity> findByDriverParticipantIdAndRevokedAtIsNullOrderByAssignedAtDescIdDesc(
            UUID driverParticipantId);
}
