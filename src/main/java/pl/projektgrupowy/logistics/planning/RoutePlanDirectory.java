package pl.projektgrupowy.logistics.planning;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Read-only lookup of persisted route plans for downstream modules. */
public interface RoutePlanDirectory {

    Optional<RoutePlanSummary> findById(RouteId routeId);

    Map<RouteId, RoutePlanSummary> findByIds(Collection<RouteId> routeIds);

    List<RouteStepSummary> findStepsByRouteId(RouteId routeId);

    Map<RouteId, List<RouteStepSummary>> findStepsByRouteIds(Collection<RouteId> routeIds);
}
