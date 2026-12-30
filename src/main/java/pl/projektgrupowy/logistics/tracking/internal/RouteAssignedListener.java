package pl.projektgrupowy.logistics.tracking.internal;

import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import pl.projektgrupowy.logistics.planning.RouteAssigned;
import pl.projektgrupowy.logistics.planning.RoutePlanDirectory;
import pl.projektgrupowy.logistics.planning.RouteStepSummary;
import pl.projektgrupowy.logistics.tracking.TripCreated;
import pl.projektgrupowy.logistics.tracking.TripId;

@Component
class RouteAssignedListener {

    private final TripExecutionRepository tripExecutionRepository;
    private final TripStepExecutionRepository tripStepExecutionRepository;
    private final RoutePlanDirectory routePlanDirectory;
    private final ApplicationEventPublisher eventPublisher;

    RouteAssignedListener(
            TripExecutionRepository tripExecutionRepository,
            TripStepExecutionRepository tripStepExecutionRepository,
            RoutePlanDirectory routePlanDirectory,
            ApplicationEventPublisher eventPublisher) {
        this.tripExecutionRepository = tripExecutionRepository;
        this.tripStepExecutionRepository = tripStepExecutionRepository;
        this.routePlanDirectory = routePlanDirectory;
        this.eventPublisher = eventPublisher;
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
        tripExecutionRepository.saveAndFlush(trip);

        List<RouteStepSummary> steps = routePlanDirectory.findStepsByRouteId(event.routeId());
        if (!steps.isEmpty()) {
            List<TripStepExecutionEntity> stepExecutions = steps.stream()
                    .map(step -> new TripStepExecutionEntity(
                            UUID.randomUUID(), trip.getId(), step.stepId(), TripExecutionStatus.PLANNED, null, null))
                    .toList();
            tripStepExecutionRepository.saveAll(stepExecutions);
        }

        eventPublisher.publishEvent(
                new TripCreated(new TripId(trip.getId()), event.routeId(), event.driverId(), event.assignedAt()));
    }
}
