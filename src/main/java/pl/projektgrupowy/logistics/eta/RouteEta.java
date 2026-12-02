package pl.projektgrupowy.logistics.eta;

import java.time.Instant;
import java.util.Objects;
import pl.projektgrupowy.logistics.planning.RouteId;

public record RouteEta(
        RouteId routeId,
        Instant estimatedArrival,
        boolean delayed
) {

    public RouteEta {
        Objects.requireNonNull(routeId, "routeId must not be null");
        Objects.requireNonNull(estimatedArrival, "estimatedArrival must not be null");
    }
}
