package pl.projektgrupowy.logistics.planning.internal;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.locationtech.jts.geom.Point;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pl.projektgrupowy.logistics.planning.RouteId;
import pl.projektgrupowy.logistics.planning.RoutePlanDirectory;
import pl.projektgrupowy.logistics.planning.RoutePlanSummary;
import pl.projektgrupowy.logistics.planning.RouteStepSummary;

@Component
class JpaRoutePlanDirectory implements RoutePlanDirectory {

    private final RoutePlanRepository routePlanRepository;
    private final RouteStepRepository routeStepRepository;
    private final RouteSegmentRepository routeSegmentRepository;
    private final RouteStopRepository routeStopRepository;

    JpaRoutePlanDirectory(
            RoutePlanRepository routePlanRepository,
            RouteStepRepository routeStepRepository,
            RouteSegmentRepository routeSegmentRepository,
            RouteStopRepository routeStopRepository) {
        this.routePlanRepository = routePlanRepository;
        this.routeStepRepository = routeStepRepository;
        this.routeSegmentRepository = routeSegmentRepository;
        this.routeStopRepository = routeStopRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RoutePlanSummary> findById(RouteId routeId) {
        return routePlanRepository.findById(routeId.value()).map(entity -> {
            Map<UUID, List<RouteStopEntity>> orderedStopsByPlanId = RoutePlanResponseMapper.loadOrderedStopsByPlanId(
                    List.of(entity.getId()), routeStepRepository, routeStopRepository);
            List<RouteStopEntity> orderedStops = orderedStopsByPlanId.getOrDefault(entity.getId(), List.of());
            return RoutePlanResponseMapper.toSummary(entity, orderedStops);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public Map<RouteId, RoutePlanSummary> findByIds(Collection<RouteId> routeIds) {
        List<RoutePlanEntity> plans = routePlanRepository.findAllById(
                routeIds.stream().map(RouteId::value).toList());
        Map<UUID, List<RouteStopEntity>> stops = RoutePlanResponseMapper.loadOrderedStopsByPlanId(
                plans.stream().map(RoutePlanEntity::getId).toList(), routeStepRepository, routeStopRepository);
        return plans.stream()
                .collect(Collectors.toMap(
                        plan -> new RouteId(plan.getId()),
                        plan -> RoutePlanResponseMapper.toSummary(plan, stops.getOrDefault(plan.getId(), List.of()))));
    }

    @Override
    @Transactional(readOnly = true)
    public List<RouteStepSummary> findStepsByRouteId(RouteId routeId) {
        Objects.requireNonNull(routeId, "routeId must not be null");
        return findStepsByRouteIds(List.of(routeId)).getOrDefault(routeId, List.of());
    }

    @Override
    @Transactional(readOnly = true)
    public Map<RouteId, List<RouteStepSummary>> findStepsByRouteIds(Collection<RouteId> routeIds) {
        Objects.requireNonNull(routeIds, "routeIds must not be null");
        List<UUID> planIds = routeIds.stream().map(RouteId::value).distinct().toList();
        if (planIds.isEmpty()) {
            return Map.of();
        }

        List<RouteStepEntity> allSteps =
                routeStepRepository.findByRoutePlanIdInOrderByRoutePlanIdAscSequenceNoAsc(planIds);
        if (allSteps.isEmpty()) {
            return Map.of();
        }

        List<UUID> segmentStepIds = allSteps.stream()
                .filter(step -> step.getStepType() == RouteStepType.SEGMENT)
                .map(RouteStepEntity::getId)
                .toList();
        List<UUID> stopStepIds = allSteps.stream()
                .filter(step -> step.getStepType() == RouteStepType.STOP)
                .map(RouteStepEntity::getId)
                .toList();

        Map<UUID, RouteSegmentEntity> segmentsByStepId = segmentStepIds.isEmpty()
                ? Map.of()
                : routeSegmentRepository.findByStepIdIn(segmentStepIds).stream()
                        .collect(Collectors.toMap(RouteSegmentEntity::getStepId, Function.identity()));
        Map<UUID, RouteStopEntity> stopsByStepId = stopStepIds.isEmpty()
                ? Map.of()
                : routeStopRepository.findByStepIdIn(stopStepIds).stream()
                        .collect(Collectors.toMap(RouteStopEntity::getStepId, Function.identity()));

        Map<RouteId, List<RouteStepSummary>> grouped = new LinkedHashMap<>();
        for (RouteStepEntity step : allSteps) {
            RouteStepSummary summary = toStepSummary(step, segmentsByStepId, stopsByStepId);
            if (summary != null) {
                grouped.computeIfAbsent(new RouteId(step.getRoutePlanId()), ignored -> new ArrayList<>())
                        .add(summary);
            }
        }

        Map<RouteId, List<RouteStepSummary>> result = new LinkedHashMap<>(grouped.size());
        grouped.forEach((id, list) -> result.put(id, List.copyOf(list)));
        return Map.copyOf(result);
    }

    private static RouteStepSummary toStepSummary(
            RouteStepEntity step,
            Map<UUID, RouteSegmentEntity> segmentsByStepId,
            Map<UUID, RouteStopEntity> stopsByStepId) {
        if (step.getStepType() == RouteStepType.SEGMENT) {
            RouteSegmentEntity segment = segmentsByStepId.get(step.getId());
            if (segment == null) {
                return null;
            }
            Instant plannedArrivalAt = segment.getPlannedArrivalAt();
            Instant plannedStartAt = plannedArrivalAt != null
                    ? plannedArrivalAt.minusSeconds(segment.getPlannedDurationSeconds())
                    : null;
            Point startPoint = segment.getPath().getStartPoint();
            Point endPoint = segment.getPath().getEndPoint();
            return new RouteStepSummary(
                    step.getId(),
                    step.getSequenceNo(),
                    RouteStepType.SEGMENT.name(),
                    segment.getPlannedDistanceM(),
                    segment.getPlannedDurationSeconds(),
                    plannedStartAt,
                    plannedArrivalAt,
                    null,
                    null,
                    startPoint.getY(),
                    startPoint.getX(),
                    endPoint.getY(),
                    endPoint.getX());
        }
        RouteStopEntity stop = stopsByStepId.get(step.getId());
        if (stop == null) {
            return null;
        }
        Point location = stop.getLocation();
        return new RouteStepSummary(
                step.getId(),
                step.getSequenceNo(),
                RouteStepType.STOP.name(),
                null,
                stop.getPlannedDurationSeconds(),
                stop.getPlannedStartAt(),
                stop.getPlannedStartAt(),
                stop.getName(),
                stop.getStopType().name(),
                location.getY(),
                location.getX(),
                location.getY(),
                location.getX());
    }
}
