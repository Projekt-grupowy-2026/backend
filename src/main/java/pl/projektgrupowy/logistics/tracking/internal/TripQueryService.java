package pl.projektgrupowy.logistics.tracking.internal;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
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
import pl.projektgrupowy.logistics.planning.RouteStepSummary;
import pl.projektgrupowy.logistics.tracking.TripEtaLookup;
import pl.projektgrupowy.logistics.tracking.TripStepEtaSummary;

@Service
class TripQueryService {

    private final TripExecutionRepository tripExecutionRepository;
    private final TripStepExecutionRepository tripStepExecutionRepository;
    private final VehiclePositionRepository vehiclePositionRepository;
    private final RouteAssignmentDirectory routeAssignmentDirectory;
    private final RoutePlanDirectory routePlanDirectory;
    private final CurrentParticipant currentParticipant;
    private final ParticipantDirectory participantDirectory;
    private final TripEtaLookup tripEtaLookup;

    TripQueryService(
            TripExecutionRepository tripExecutionRepository,
            TripStepExecutionRepository tripStepExecutionRepository,
            VehiclePositionRepository vehiclePositionRepository,
            RouteAssignmentDirectory routeAssignmentDirectory,
            RoutePlanDirectory routePlanDirectory,
            CurrentParticipant currentParticipant,
            ParticipantDirectory participantDirectory,
            TripEtaLookup tripEtaLookup) {
        this.tripExecutionRepository = tripExecutionRepository;
        this.tripStepExecutionRepository = tripStepExecutionRepository;
        this.vehiclePositionRepository = vehiclePositionRepository;
        this.routeAssignmentDirectory = routeAssignmentDirectory;
        this.routePlanDirectory = routePlanDirectory;
        this.currentParticipant = currentParticipant;
        this.participantDirectory = participantDirectory;
        this.tripEtaLookup = tripEtaLookup;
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

        List<RouteId> routeIds = assignmentsById.values().stream()
                .map(RouteAssignmentSummary::routeId)
                .distinct()
                .toList();
        Map<RouteId, RoutePlanSummary> routePlans = routePlanDirectory.findByIds(routeIds);
        Map<RouteId, List<RouteStepSummary>> stepsByRouteId = routePlanDirectory.findStepsByRouteIds(routeIds);
        Map<ParticipantId, ParticipantSummary> drivers =
                participantDirectory.findByIds(assignmentsById.values().stream()
                        .map(RouteAssignmentSummary::driverId)
                        .distinct()
                        .toList());
        List<UUID> tripIds = trips.stream().map(TripExecutionEntity::getId).toList();
        Map<UUID, LocationSampleResponse> latestPositionsByTripId =
                vehiclePositionRepository.findLatestByTripExecutionIds(tripIds).stream()
                        .collect(Collectors.toMap(
                                VehiclePositionEntity::getTripExecutionId, VehicleLocationService::toResponse));
        Map<UUID, List<TripStepEtaSummary>> etasByTripId = tripEtaLookup.findByTripIds(tripIds);
        Map<UUID, Map<UUID, TripStepExecutionEntity>> stepExecutionsByTripId =
                tripStepExecutionRepository.findByTripExecutionIdIn(tripIds).stream()
                        .collect(Collectors.groupingBy(
                                TripStepExecutionEntity::getTripExecutionId,
                                Collectors.toMap(TripStepExecutionEntity::getRouteStepId, Function.identity())));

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
            TripStepEtaSummary eta = selectMonitoringEta(
                    stepsByRouteId.getOrDefault(assignment.routeId(), List.of()),
                    stepExecutionsByTripId.getOrDefault(trip.getId(), Map.of()),
                    etasByTripId.getOrDefault(trip.getId(), List.of()));
            items.add(new TripMonitoringItemResponse(
                    trip.getId(),
                    trip.getRouteAssignmentId(),
                    assignment.routeId().value(),
                    trip.getStatus(),
                    trip.getStartedAt(),
                    trip.getCompletedAt(),
                    latestPositionsByTripId.get(trip.getId()),
                    eta,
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

        TripDriverResponse driver = toDriver(
                participantDirectory.findByIds(List.of(assignment.driverId())).get(assignment.driverId()));
        TripRoutePlanResponse routePlanResponse = toRoutePlanResponse(routePlan, driver);

        List<RouteStepSummary> orderedSteps = routePlanDirectory.findStepsByRouteId(assignment.routeId());
        Map<UUID, TripStepExecutionEntity> executionsByStepId =
                tripStepExecutionRepository.findByTripExecutionId(tripId).stream()
                        .collect(Collectors.toMap(TripStepExecutionEntity::getRouteStepId, Function.identity()));
        Map<UUID, TripStepEtaSummary> etasByStepId = tripEtaLookup.findByTripId(tripId).stream()
                .collect(Collectors.toMap(TripStepEtaSummary::routeStepId, Function.identity()));

        List<TripStepDetailsResponse> stepDetails =
                toStepDetails(orderedSteps, executionsByStepId, etasByStepId, routePlanResponse);
        return new TripDetailsResponse(tripResponse, routePlanResponse, stepDetails);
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

    private static List<TripStepDetailsResponse> toStepDetails(
            List<RouteStepSummary> orderedSteps,
            Map<UUID, TripStepExecutionEntity> executionsByStepId,
            Map<UUID, TripStepEtaSummary> etasByStepId,
            TripRoutePlanResponse routePlan) {
        if (orderedSteps.isEmpty()) {
            return List.of();
        }
        List<TripRoutePointResponse> points = routePlan.points();
        Map<UUID, TripRoutePointResponse> pointsById =
                points.stream().collect(Collectors.toMap(TripRoutePointResponse::id, Function.identity()));

        List<TripStepDetailsResponse> result = new ArrayList<>(orderedSteps.size());
        int nextDestinationPointIndex = points.size() > 1 ? 1 : 0;

        for (RouteStepSummary step : orderedSteps) {
            TripRoutePointResponse point;
            Instant plannedEndAt;

            if ("STOP".equals(step.stepType())) {
                point = pointsById.get(step.stepId());
                if (point == null && !points.isEmpty()) {
                    point = points.get(Math.min(nextDestinationPointIndex, points.size() - 1));
                }
                if (nextDestinationPointIndex < points.size() - 1) {
                    nextDestinationPointIndex++;
                }
                plannedEndAt = step.plannedStartAt() != null && step.plannedDurationSeconds() != null
                        ? step.plannedStartAt().plusSeconds(step.plannedDurationSeconds())
                        : step.plannedArrivalAt();
            } else {
                point = points.isEmpty() ? null : points.get(Math.min(nextDestinationPointIndex, points.size() - 1));
                plannedEndAt = step.plannedArrivalAt();
            }

            if (point == null) {
                throw new IllegalStateException("Missing route point for step " + step.stepId());
            }

            TripStepExecutionEntity execution = executionsByStepId.get(step.stepId());
            if (execution == null) {
                throw new IllegalStateException("Missing step execution for trip step " + step.stepId());
            }
            TripStepExecutionResponse executionResponse = TripStepExecutionResponse.from(execution);
            TripStepEtaSummary eta = etasByStepId.get(step.stepId());

            result.add(new TripStepDetailsResponse(
                    step.sequenceNo(),
                    step.stepType(),
                    point,
                    executionResponse,
                    step.plannedStartAt(),
                    plannedEndAt,
                    eta));
        }
        return List.copyOf(result);
    }

    private static TripStepEtaSummary selectMonitoringEta(
            List<RouteStepSummary> orderedSteps,
            Map<UUID, TripStepExecutionEntity> executionsByStepId,
            List<TripStepEtaSummary> tripEtas) {
        if (tripEtas.isEmpty()) {
            return null;
        }
        Map<UUID, TripStepEtaSummary> etasByStepId =
                tripEtas.stream().collect(Collectors.toMap(TripStepEtaSummary::routeStepId, Function.identity()));
        for (RouteStepSummary step : orderedSteps) {
            TripStepExecutionEntity execution = executionsByStepId.get(step.stepId());
            if (execution == null || execution.getStatus() != TripExecutionStatus.COMPLETED) {
                TripStepEtaSummary eta = etasByStepId.get(step.stepId());
                if (eta != null) {
                    return eta;
                }
            }
        }
        for (RouteStepSummary step : orderedSteps) {
            TripStepEtaSummary eta = etasByStepId.get(step.stepId());
            if (eta != null) {
                return eta;
            }
        }
        return tripEtas.getFirst();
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
