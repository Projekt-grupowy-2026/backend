package pl.projektgrupowy.logistics.tracking.internal;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.projektgrupowy.logistics.access.CurrentParticipant;
import pl.projektgrupowy.logistics.access.ParticipantDirectory;
import pl.projektgrupowy.logistics.planning.RouteAssignmentDirectory;
import pl.projektgrupowy.logistics.planning.RouteAssignmentSummary;
import pl.projektgrupowy.logistics.planning.RoutePlanDirectory;
import pl.projektgrupowy.logistics.planning.RouteStepSummary;
import pl.projektgrupowy.logistics.tracking.TripId;
import pl.projektgrupowy.logistics.tracking.TripStepCompleted;
import pl.projektgrupowy.logistics.tracking.TripStepStarted;

@Service
class TripStepExecutionService {

    private final TripExecutionRepository tripExecutionRepository;
    private final TripStepExecutionRepository tripStepExecutionRepository;
    private final RouteAssignmentDirectory routeAssignmentDirectory;
    private final RoutePlanDirectory routePlanDirectory;
    private final CurrentParticipant currentParticipant;
    private final ParticipantDirectory participantDirectory;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    TripStepExecutionService(
            TripExecutionRepository tripExecutionRepository,
            TripStepExecutionRepository tripStepExecutionRepository,
            RouteAssignmentDirectory routeAssignmentDirectory,
            RoutePlanDirectory routePlanDirectory,
            CurrentParticipant currentParticipant,
            ParticipantDirectory participantDirectory,
            ApplicationEventPublisher eventPublisher,
            Clock clock) {
        this.tripExecutionRepository = tripExecutionRepository;
        this.tripStepExecutionRepository = tripStepExecutionRepository;
        this.routeAssignmentDirectory = routeAssignmentDirectory;
        this.routePlanDirectory = routePlanDirectory;
        this.currentParticipant = currentParticipant;
        this.participantDirectory = participantDirectory;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Transactional
    TripStepExecutionResponse startStep(UUID tripId, UUID stepId) {
        StepContext context = loadStepContext(tripId, stepId);

        if (context.targetExecution().getStatus() != TripExecutionStatus.PLANNED) {
            throw new TripExecutionConflictException("Trip step " + stepId + " cannot be started from status "
                    + context.targetExecution().getStatus());
        }

        boolean anotherStepInProgress = context.executionsByStepId().values().stream()
                .anyMatch(execution -> execution.getStatus() == TripExecutionStatus.IN_PROGRESS);
        if (anotherStepInProgress) {
            throw new TripExecutionConflictException("Another step is already in progress for trip " + tripId);
        }

        for (RouteStepSummary step : context.orderedSteps()) {
            if (step.sequenceNo() >= context.targetStep().sequenceNo()) {
                break;
            }
            TripStepExecutionEntity priorExecution =
                    context.executionsByStepId().get(step.stepId());
            if (priorExecution == null || priorExecution.getStatus() != TripExecutionStatus.COMPLETED) {
                throw new TripExecutionConflictException(
                        "Cannot start step " + stepId + " before prior step " + step.stepId() + " is completed");
            }
        }

        Instant now = clock.instant();
        context.targetExecution().start(now);
        tripStepExecutionRepository.save(context.targetExecution());

        eventPublisher.publishEvent(new TripStepStarted(
                new TripId(tripId),
                context.targetStep().stepId(),
                context.targetStep().stepType(),
                context.assignment().driverId(),
                now));

        return TripStepExecutionResponse.from(context.targetExecution());
    }

    @Transactional
    TripStepExecutionResponse finishStep(UUID tripId, UUID stepId) {
        StepContext context = loadStepContext(tripId, stepId);

        Instant now = clock.instant();
        context.targetExecution().finish(now);
        tripStepExecutionRepository.save(context.targetExecution());

        eventPublisher.publishEvent(new TripStepCompleted(
                new TripId(tripId),
                context.targetStep().stepId(),
                context.targetStep().stepType(),
                context.assignment().driverId(),
                now));

        return TripStepExecutionResponse.from(context.targetExecution());
    }

    private StepContext loadStepContext(UUID tripId, UUID stepId) {
        TripExecutionEntity trip = tripExecutionRepository
                .findByIdForUpdate(tripId)
                .orElseThrow(() -> new TripExecutionNotFoundException(tripId));
        RouteAssignmentSummary assignment = routeAssignmentDirectory
                .findById(trip.getRouteAssignmentId())
                .orElseThrow(() -> new TripExecutionNotFoundException(tripId));

        TripAccessSupport.verifyDriverOwnership(tripId, assignment, currentParticipant, participantDirectory);

        if (trip.getStatus() != TripExecutionStatus.IN_PROGRESS) {
            throw new TripExecutionConflictException(
                    "Trip " + tripId + " must be IN_PROGRESS to update step " + stepId);
        }

        List<RouteStepSummary> orderedSteps = routePlanDirectory.findStepsByRouteId(assignment.routeId());
        Map<UUID, TripStepExecutionEntity> executionsByStepId =
                tripStepExecutionRepository.findByTripExecutionId(tripId).stream()
                        .collect(Collectors.toMap(TripStepExecutionEntity::getRouteStepId, Function.identity()));

        RouteStepSummary targetStep = orderedSteps.stream()
                .filter(step -> step.stepId().equals(stepId))
                .findFirst()
                .orElseThrow(() -> new TripStepNotFoundException(tripId, stepId));
        TripStepExecutionEntity targetExecution = executionsByStepId.get(stepId);
        if (targetExecution == null) {
            throw new TripStepNotFoundException(tripId, stepId);
        }

        return new StepContext(assignment, orderedSteps, executionsByStepId, targetStep, targetExecution);
    }

    private record StepContext(
            RouteAssignmentSummary assignment,
            List<RouteStepSummary> orderedSteps,
            Map<UUID, TripStepExecutionEntity> executionsByStepId,
            RouteStepSummary targetStep,
            TripStepExecutionEntity targetExecution) {}
}
