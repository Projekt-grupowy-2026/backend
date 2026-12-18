package pl.projektgrupowy.logistics.planning.internal;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.planning.RouteAssignmentDirectory;
import pl.projektgrupowy.logistics.planning.RouteAssignmentSummary;
import pl.projektgrupowy.logistics.planning.RouteId;

@Component
class JpaRouteAssignmentDirectory implements RouteAssignmentDirectory {

    private final RouteAssignmentRepository routeAssignmentRepository;

    JpaRouteAssignmentDirectory(RouteAssignmentRepository routeAssignmentRepository) {
        this.routeAssignmentRepository = routeAssignmentRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RouteAssignmentSummary> findById(UUID assignmentId) {
        return routeAssignmentRepository.findById(assignmentId).map(JpaRouteAssignmentDirectory::toSummary);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, RouteAssignmentSummary> findByIds(Collection<UUID> assignmentIds) {
        if (assignmentIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, RouteAssignmentSummary> summaries = new LinkedHashMap<>();
        for (RouteAssignmentEntity entity : routeAssignmentRepository.findAllById(assignmentIds)) {
            summaries.put(entity.getId(), toSummary(entity));
        }
        return summaries;
    }

    private static RouteAssignmentSummary toSummary(RouteAssignmentEntity entity) {
        return new RouteAssignmentSummary(
                entity.getId(),
                new RouteId(entity.getRoutePlanId()),
                new ParticipantId(entity.getDriverParticipantId()),
                entity.getAssignedAt(),
                entity.getRevokedAt());
    }
}
