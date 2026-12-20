package pl.projektgrupowy.logistics.planning.internal;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pl.projektgrupowy.logistics.planning.RouteId;
import pl.projektgrupowy.logistics.planning.RoutePlanDirectory;
import pl.projektgrupowy.logistics.planning.RoutePlanSummary;

@Component
class JpaRoutePlanDirectory implements RoutePlanDirectory {

    private final RoutePlanRepository routePlanRepository;
    private final RouteStepRepository routeStepRepository;
    private final RouteStopRepository routeStopRepository;

    JpaRoutePlanDirectory(
            RoutePlanRepository routePlanRepository,
            RouteStepRepository routeStepRepository,
            RouteStopRepository routeStopRepository) {
        this.routePlanRepository = routePlanRepository;
        this.routeStepRepository = routeStepRepository;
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
}
