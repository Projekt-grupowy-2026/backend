package pl.projektgrupowy.logistics.planning.internal;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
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
}
