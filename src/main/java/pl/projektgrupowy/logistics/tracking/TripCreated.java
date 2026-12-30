package pl.projektgrupowy.logistics.tracking;

import java.time.Instant;
import java.util.Objects;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.planning.RouteId;

public record TripCreated(TripId tripId, RouteId routeId, ParticipantId driverId, Instant createdAt) {

    public TripCreated {
        Objects.requireNonNull(tripId, "tripId must not be null");
        Objects.requireNonNull(routeId, "routeId must not be null");
        Objects.requireNonNull(driverId, "driverId must not be null");
        Objects.requireNonNull(createdAt, "createdAt must not be null");
    }
}
