package pl.projektgrupowy.logistics.planning;

import java.util.Objects;
import pl.projektgrupowy.logistics.access.ParticipantId;

/**
 * Assigns a planned route to a driver. Client read-scope authorization is owned separately by {@code access}.
 */
public record RouteAssignment(
        RouteId routeId,
        ParticipantId driverId
) {

    public RouteAssignment {
        Objects.requireNonNull(routeId, "routeId must not be null");
        Objects.requireNonNull(driverId, "driverId must not be null");
    }
}
