package pl.projektgrupowy.logistics.planning.internal;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import pl.projektgrupowy.logistics.access.ParticipantDirectory;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.access.ParticipantSummary;
import pl.projektgrupowy.logistics.planning.RoutePlanSummary;
import pl.projektgrupowy.logistics.planning.RoutePointSummary;

final class RoutePlanResponseMapper {

    private RoutePlanResponseMapper() {}

    static Map<UUID, List<RouteStopEntity>> loadOrderedStopsByPlanId(
            List<UUID> planIds, RouteStepRepository routeStepRepository, RouteStopRepository routeStopRepository) {
        if (planIds.isEmpty()) {
            return Map.of();
        }
        List<RouteStepEntity> allSteps =
                routeStepRepository.findByRoutePlanIdInOrderByRoutePlanIdAscSequenceNoAsc(planIds);

        List<UUID> stopStepIds = allSteps.stream()
                .filter(step -> step.getStepType() == RouteStepType.STOP)
                .map(RouteStepEntity::getId)
                .toList();

        Map<UUID, RouteStopEntity> stopsByStepId = stopStepIds.isEmpty()
                ? Map.of()
                : routeStopRepository.findByStepIdIn(stopStepIds).stream()
                        .collect(Collectors.toMap(RouteStopEntity::getStepId, Function.identity()));

        Map<UUID, List<RouteStopEntity>> orderedStopsByPlanId = new LinkedHashMap<>();
        for (RouteStepEntity step : allSteps) {
            if (step.getStepType() == RouteStepType.STOP) {
                RouteStopEntity stop = stopsByStepId.get(step.getId());
                if (stop != null) {
                    orderedStopsByPlanId
                            .computeIfAbsent(step.getRoutePlanId(), ignored -> new ArrayList<>())
                            .add(stop);
                }
            }
        }
        return orderedStopsByPlanId;
    }

    static RoutePlanResponse toResponse(
            RoutePlanEntity entity, List<RouteStopEntity> orderedStops, RouteDriverResponse driver) {
        List<RoutePointResponse> points = new ArrayList<>(orderedStops.size() + 2);
        int sequence = 1;

        points.add(new RoutePointResponse(
                deterministicEndpointId(entity.getId(), "START"),
                sequence++,
                RoutePointType.START,
                entity.getStartPointName(),
                RouteGeometry.toDto(entity.getStartPoint()),
                null,
                null,
                null));

        for (RouteStopEntity stop : orderedStops) {
            points.add(new RoutePointResponse(
                    stop.getStepId(),
                    sequence++,
                    RoutePointType.STOP,
                    stop.getName(),
                    RouteGeometry.toDto(stop.getLocation()),
                    stop.getStopType(),
                    stop.getPlannedDurationSeconds(),
                    stop.getPlannedStartAt()));
        }

        points.add(new RoutePointResponse(
                deterministicEndpointId(entity.getId(), "END"),
                sequence,
                RoutePointType.END,
                entity.getEndPointName(),
                RouteGeometry.toDto(entity.getEndPoint()),
                null,
                null,
                entity.getPlannedEndAt()));

        return new RoutePlanResponse(
                entity.getId(),
                entity.getName(),
                entity.getStatus(),
                entity.getPlannedStartAt(),
                entity.getStartPointName(),
                entity.getEndPointName(),
                entity.getPlannedEndAt(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                List.copyOf(points),
                driver);
    }

    static RoutePlanSummary toSummary(RoutePlanEntity entity, List<RouteStopEntity> orderedStops) {
        RoutePlanResponse response = toResponse(entity, orderedStops, null);
        List<RoutePointSummary> points = response.points().stream()
                .map(point -> new RoutePointSummary(
                        point.id(),
                        point.sequence(),
                        point.pointType().name(),
                        point.name(),
                        point.location().latitude(),
                        point.location().longitude(),
                        point.stopType() == null ? null : point.stopType().name(),
                        point.plannedDurationSeconds(),
                        point.plannedArrivalAt()))
                .toList();
        return new RoutePlanSummary(
                response.id(),
                response.name(),
                response.status().name(),
                response.plannedStartAt(),
                response.startPointName(),
                response.endPointName(),
                response.plannedEndAt(),
                response.createdAt(),
                response.updatedAt(),
                points);
    }

    static Map<UUID, RouteDriverResponse> loadDriversByPlanId(
            List<UUID> planIds,
            RouteAssignmentRepository routeAssignmentRepository,
            ParticipantDirectory participantDirectory) {
        List<RouteAssignmentEntity> assignments =
                routeAssignmentRepository.findByRoutePlanIdInAndRevokedAtIsNull(planIds);
        if (assignments.isEmpty()) {
            return Map.of();
        }
        Map<ParticipantId, ParticipantSummary> drivers = participantDirectory.findByIds(assignments.stream()
                .map(assignment -> new ParticipantId(assignment.getDriverParticipantId()))
                .distinct()
                .toList());
        Map<UUID, RouteDriverResponse> driversByPlanId = new HashMap<>();
        for (RouteAssignmentEntity assignment : assignments) {
            ParticipantSummary driver = drivers.get(new ParticipantId(assignment.getDriverParticipantId()));
            if (driver != null) {
                driversByPlanId.put(assignment.getRoutePlanId(), toDriver(driver));
            }
        }
        return driversByPlanId;
    }

    static RouteDriverResponse toDriver(ParticipantSummary driver) {
        return new RouteDriverResponse(driver.id().value(), driver.displayName());
    }

    private static UUID deterministicEndpointId(UUID routePlanId, String role) {
        return UUID.nameUUIDFromBytes((routePlanId + ":" + role).getBytes(StandardCharsets.UTF_8));
    }
}
