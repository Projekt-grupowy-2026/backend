package pl.projektgrupowy.logistics.tracking.internal;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.projektgrupowy.logistics.access.CurrentParticipant;
import pl.projektgrupowy.logistics.access.ParticipantDirectory;
import pl.projektgrupowy.logistics.planning.RouteAssignmentDirectory;
import pl.projektgrupowy.logistics.planning.RouteAssignmentSummary;
import pl.projektgrupowy.logistics.tracking.TripCompleted;
import pl.projektgrupowy.logistics.tracking.TripId;
import pl.projektgrupowy.logistics.tracking.TripStarted;

@Service
class TripExecutionService {

    private final TripExecutionRepository tripExecutionRepository;
    private final TripStepExecutionRepository tripStepExecutionRepository;
    private final RouteAssignmentDirectory routeAssignmentDirectory;
    private final CurrentParticipant currentParticipant;
    private final ParticipantDirectory participantDirectory;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    TripExecutionService(
            TripExecutionRepository tripExecutionRepository,
            TripStepExecutionRepository tripStepExecutionRepository,
            RouteAssignmentDirectory routeAssignmentDirectory,
            CurrentParticipant currentParticipant,
            ParticipantDirectory participantDirectory,
            ApplicationEventPublisher eventPublisher,
            Clock clock) {
        this.tripExecutionRepository = tripExecutionRepository;
        this.tripStepExecutionRepository = tripStepExecutionRepository;
        this.routeAssignmentDirectory = routeAssignmentDirectory;
        this.currentParticipant = currentParticipant;
        this.participantDirectory = participantDirectory;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Transactional
    TripExecutionResponse startTrip(UUID tripId) {
        TripExecutionEntity trip = tripExecutionRepository
                .findByIdForUpdate(tripId)
                .orElseThrow(() -> new TripExecutionNotFoundException(tripId));
        RouteAssignmentSummary assignment = routeAssignmentDirectory
                .findById(trip.getRouteAssignmentId())
                .orElseThrow(() -> new TripExecutionNotFoundException(tripId));

        TripAccessSupport.verifyDriverOwnership(tripId, assignment, currentParticipant, participantDirectory);

        if (assignment.isRevoked()) {
            throw new TripExecutionConflictException("Cannot start trip for revoked assignment: " + tripId);
        }

        Instant now = clock.instant();
        trip.start(now);
        tripExecutionRepository.save(trip);

        eventPublisher.publishEvent(
                new TripStarted(new TripId(trip.getId()), assignment.routeId(), assignment.driverId(), now));

        return toResponse(trip, assignment);
    }

    @Transactional
    TripExecutionResponse finishTrip(UUID tripId) {
        TripExecutionEntity trip = tripExecutionRepository
                .findByIdForUpdate(tripId)
                .orElseThrow(() -> new TripExecutionNotFoundException(tripId));
        RouteAssignmentSummary assignment = routeAssignmentDirectory
                .findById(trip.getRouteAssignmentId())
                .orElseThrow(() -> new TripExecutionNotFoundException(tripId));

        TripAccessSupport.verifyDriverOwnership(tripId, assignment, currentParticipant, participantDirectory);

        if (trip.getStatus() != TripExecutionStatus.IN_PROGRESS) {
            throw new TripExecutionConflictException(
                    "Trip " + tripId + " cannot be completed from status " + trip.getStatus());
        }
        if (tripStepExecutionRepository.existsByTripExecutionIdAndStatusNot(tripId, TripExecutionStatus.COMPLETED)) {
            throw new TripExecutionConflictException("Cannot complete trip with unfinished steps: " + tripId);
        }

        Instant now = clock.instant();
        trip.finish(now);
        tripExecutionRepository.save(trip);

        eventPublisher.publishEvent(
                new TripCompleted(new TripId(trip.getId()), assignment.routeId(), assignment.driverId(), now));

        return toResponse(trip, assignment);
    }

    private static TripExecutionResponse toResponse(TripExecutionEntity trip, RouteAssignmentSummary assignment) {
        return new TripExecutionResponse(
                trip.getId(),
                trip.getRouteAssignmentId(),
                assignment.routeId().value(),
                trip.getStatus(),
                trip.getStartedAt(),
                trip.getCompletedAt());
    }
}
