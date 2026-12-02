package pl.projektgrupowy.logistics.planning;

import java.util.Objects;
import pl.projektgrupowy.logistics.access.ParticipantId;

public record RouteAssignment(
        RouteId routeId,
        ParticipantId driverId,
        ParticipantId clientId
) {

    public RouteAssignment {
        Objects.requireNonNull(routeId, "routeId must not be null");
        Objects.requireNonNull(driverId, "driverId must not be null");
    }
}
