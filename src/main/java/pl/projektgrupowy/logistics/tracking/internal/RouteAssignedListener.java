package pl.projektgrupowy.logistics.tracking.internal;

import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import pl.projektgrupowy.logistics.planning.RouteAssigned;

@Component
class RouteAssignedListener {

    private final TripExecutionRepository tripExecutionRepository;

    RouteAssignedListener(TripExecutionRepository tripExecutionRepository) {
        this.tripExecutionRepository = tripExecutionRepository;
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    void on(RouteAssigned event) {
        if (tripExecutionRepository.existsByRouteAssignmentIdAndStatusNot(
                event.assignmentId(), TripExecutionStatus.COMPLETED)) {
            return;
        }
        TripExecutionEntity trip = new TripExecutionEntity(
                UUID.randomUUID(), event.assignmentId(), TripExecutionStatus.PLANNED, null, null, event.assignedAt());
        tripExecutionRepository.save(trip);
    }
}
