package pl.projektgrupowy.logistics.tracking.internal;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pl.projektgrupowy.logistics.planning.AssignedTripLookup;
import pl.projektgrupowy.logistics.planning.AssignedTripSummary;

@Component
class JpaAssignedTripLookup implements AssignedTripLookup {

    private final TripExecutionRepository tripExecutionRepository;

    JpaAssignedTripLookup(TripExecutionRepository tripExecutionRepository) {
        this.tripExecutionRepository = tripExecutionRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UUID> findTripIdByAssignmentId(UUID assignmentId) {
        return tripExecutionRepository
                .findFirstByRouteAssignmentIdOrderByCreatedAtDescIdDesc(assignmentId)
                .map(TripExecutionEntity::getId);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, AssignedTripSummary> findTripsByAssignmentIds(Collection<UUID> assignmentIds) {
        if (assignmentIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, AssignedTripSummary> result = new LinkedHashMap<>();
        for (TripExecutionEntity trip :
                tripExecutionRepository.findByRouteAssignmentIdInOrderByCreatedAtDescIdDesc(assignmentIds)) {
            result.putIfAbsent(
                    trip.getRouteAssignmentId(),
                    new AssignedTripSummary(trip.getId(), trip.getStatus().name()));
        }
        return Map.copyOf(result);
    }
}
