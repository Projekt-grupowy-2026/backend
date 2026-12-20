package pl.projektgrupowy.logistics.tracking.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.projektgrupowy.logistics.access.AuthenticatedParticipant;
import pl.projektgrupowy.logistics.access.CurrentParticipant;
import pl.projektgrupowy.logistics.access.ParticipantDirectory;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.access.ParticipantRole;
import pl.projektgrupowy.logistics.access.ParticipantSummary;
import pl.projektgrupowy.logistics.planning.RouteAssignmentDirectory;
import pl.projektgrupowy.logistics.planning.RouteAssignmentSummary;
import pl.projektgrupowy.logistics.planning.RouteId;
import pl.projektgrupowy.logistics.planning.RoutePlanDirectory;
import pl.projektgrupowy.logistics.planning.RoutePlanSummary;

@Service
class TripQueryService {

    private final TripExecutionRepository tripExecutionRepository;
    private final RouteAssignmentDirectory routeAssignmentDirectory;
    private final RoutePlanDirectory routePlanDirectory;
    private final CurrentParticipant currentParticipant;
    private final ParticipantDirectory participantDirectory;

    TripQueryService(
            TripExecutionRepository tripExecutionRepository,
            RouteAssignmentDirectory routeAssignmentDirectory,
            RoutePlanDirectory routePlanDirectory,
            CurrentParticipant currentParticipant,
            ParticipantDirectory participantDirectory) {
        this.tripExecutionRepository = tripExecutionRepository;
        this.routeAssignmentDirectory = routeAssignmentDirectory;
        this.routePlanDirectory = routePlanDirectory;
        this.currentParticipant = currentParticipant;
        this.participantDirectory = participantDirectory;
    }

    @Transactional(readOnly = true)
    TripListResponse listTrips(TripExecutionStatus status) {
        List<TripExecutionEntity> trips = status == null
                ? tripExecutionRepository.findAllByOrderByCreatedAtDescIdDesc()
                : tripExecutionRepository.findByStatusOrderByCreatedAtDescIdDesc(status);
        if (trips.isEmpty()) {
            return new TripListResponse(List.of());
        }

        List<UUID> assignmentIds = trips.stream()
                .map(TripExecutionEntity::getRouteAssignmentId)
                .distinct()
                .toList();
        Map<UUID, RouteAssignmentSummary> assignmentsById = routeAssignmentDirectory.findByIds(assignmentIds);

        Map<RouteId, RoutePlanSummary> routePlans = routePlanDirectory.findByIds(assignmentsById.values().stream()
                .map(RouteAssignmentSummary::routeId)
                .distinct()
                .toList());
        Map<ParticipantId, ParticipantSummary> drivers =
                participantDirectory.findByIds(assignmentsById.values().stream()
                        .map(RouteAssignmentSummary::driverId)
                        .distinct()
                        .toList());

        List<TripMonitoringItemResponse> items = new ArrayList<>(trips.size());
        for (TripExecutionEntity trip : trips) {
            RouteAssignmentSummary assignment = assignmentsById.get(trip.getRouteAssignmentId());
            if (assignment == null) {
                continue;
            }
            RoutePlanSummary routePlan = routePlans.get(assignment.routeId());
            if (routePlan == null) {
                continue;
            }
            // TODO(#15): populate lastPosition once vehicle position ingestion is implemented.
            // TODO(#17): populate eta once ETA lookup SPI is exposed.
            items.add(new TripMonitoringItemResponse(
                    trip.getId(),
                    trip.getRouteAssignmentId(),
                    assignment.routeId().value(),
                    trip.getStatus(),
                    trip.getStartedAt(),
                    trip.getCompletedAt(),
                    null,
                    null,
                    toDriver(drivers.get(assignment.driverId())),
                    new TripRouteSummaryResponse(
                            routePlan.id(),
                            routePlan.name(),
                            routePlan.startPointName(),
                            routePlan.endPointName(),
                            routePlan.plannedStartAt())));
        }
        return new TripListResponse(List.copyOf(items));
    }

    @Transactional(readOnly = true)
    TripDetailsResponse getTrip(UUID tripId) {
        TripExecutionEntity trip =
                tripExecutionRepository.findById(tripId).orElseThrow(() -> new TripExecutionNotFoundException(tripId));
        RouteAssignmentSummary assignment = routeAssignmentDirectory
                .findById(trip.getRouteAssignmentId())
                .orElseThrow(() -> new TripExecutionNotFoundException(tripId));

        verifyReadAccess(tripId, assignment);

        RoutePlanSummary routePlan = routePlanDirectory
                .findById(assignment.routeId())
                .orElseThrow(() -> new TripExecutionNotFoundException(tripId));

        TripExecutionResponse tripResponse = new TripExecutionResponse(
                trip.getId(),
                trip.getRouteAssignmentId(),
                assignment.routeId().value(),
                trip.getStatus(),
                trip.getStartedAt(),
                trip.getCompletedAt());

        // TODO(#16): populate step executions once trip_step_execution tracking is implemented.
        TripDriverResponse driver = toDriver(
                participantDirectory.findByIds(List.of(assignment.driverId())).get(assignment.driverId()));
        return new TripDetailsResponse(tripResponse, toRoutePlanResponse(routePlan, driver), List.of());
    }

    private void verifyReadAccess(UUID tripId, RouteAssignmentSummary assignment) {
        AuthenticatedParticipant caller = currentParticipant.get();
        if (caller.roles().contains(ParticipantRole.DISPATCHER)) {
            return;
        }
        Optional<ParticipantId> callerId = participantDirectory.findIdByKeycloakSubject(caller.subject());
        if (callerId.isEmpty() || !callerId.get().equals(assignment.driverId())) {
            throw new TripExecutionAccessDeniedException(tripId);
        }
    }

    private static TripDriverResponse toDriver(ParticipantSummary driver) {
        return driver == null ? null : new TripDriverResponse(driver.id().value(), driver.displayName());
    }

    private static TripRoutePlanResponse toRoutePlanResponse(RoutePlanSummary summary, TripDriverResponse driver) {
        List<TripRoutePointResponse> points = summary.points().stream()
                .map(point -> new TripRoutePointResponse(
                        point.id(),
                        point.sequence(),
                        point.pointType(),
                        point.name(),
                        new TripGeoPointResponse(point.latitude(), point.longitude()),
                        point.stopType(),
                        point.plannedDurationSeconds(),
                        point.plannedArrivalAt()))
                .toList();
        return new TripRoutePlanResponse(
                summary.id(),
                summary.name(),
                summary.status(),
                summary.plannedStartAt(),
                summary.startPointName(),
                summary.endPointName(),
                summary.plannedEndAt(),
                summary.createdAt(),
                summary.updatedAt(),
                points,
                driver);
    }
}
