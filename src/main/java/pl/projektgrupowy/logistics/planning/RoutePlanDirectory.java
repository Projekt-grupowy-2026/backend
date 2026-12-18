package pl.projektgrupowy.logistics.planning;

import java.util.Optional;

/** Read-only lookup of persisted route plans for downstream modules. */
public interface RoutePlanDirectory {

    Optional<RoutePlanSummary> findById(RouteId routeId);
}
