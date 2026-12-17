package pl.projektgrupowy.logistics.tracking.internal;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.projektgrupowy.logistics.access.CurrentParticipant;
import pl.projektgrupowy.logistics.access.ParticipantDirectory;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.planning.RouteAssignmentDirectory;
import pl.projektgrupowy.logistics.planning.RouteAssignmentSummary;
import pl.projektgrupowy.logistics.tracking.TripCompleted;
import pl.projektgrupowy.logistics.tracking.TripId;
import pl.projektgrupowy.logistics.tracking.TripStarted;

@Service
class TripExecutionService {

    private final TripExecutionRepository tripExecutionRepository;
    private final RouteAssignmentDirectory routeAssignmentDirectory;
    private final CurrentParticipant currentParticipant;
    private final ParticipantDirectory participantDirectory;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    TripExecutionService(
            TripExecutionRepository tripExecutionRepository,
            RouteAssignmentDirectory routeAssignmentDirectory,
            CurrentParticipant currentParticipant,
            ParticipantDirectory participantDirectory,
            ApplicationEventPublisher eventPublisher,
            Clock clock) {
        this.tripExecutionRepository = tripExecutionRepository;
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

        verifyDriverOwnership(tripId, assignment);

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

        verifyDriverOwnership(tripId, assignment);

        Instant now = clock.instant();
        trip.finish(now);
        tripExecutionRepository.save(trip);

        eventPublisher.publishEvent(
                new TripCompleted(new TripId(trip.getId()), assignment.routeId(), assignment.driverId(), now));

        return toResponse(trip, assignment);
    }

    private void verifyDriverOwnership(UUID tripId, RouteAssignmentSummary assignment) {
        String subject = currentParticipant.get().subject();
        Optional<ParticipantId> callerId = participantDirectory.findIdByKeycloakSubject(subject);
        if (callerId.isEmpty() || !callerId.get().equals(assignment.driverId())) {
            throw new TripExecutionAccessDeniedException(tripId);
        }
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
