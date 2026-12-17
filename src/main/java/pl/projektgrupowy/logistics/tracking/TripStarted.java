package pl.projektgrupowy.logistics.tracking;

import java.time.Instant;
import java.util.Objects;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.planning.RouteId;

public record TripStarted(TripId tripId, RouteId routeId, ParticipantId driverId, Instant startedAt) {

    public TripStarted {
        Objects.requireNonNull(tripId, "tripId must not be null");
        Objects.requireNonNull(routeId, "routeId must not be null");
        Objects.requireNonNull(driverId, "driverId must not be null");
        Objects.requireNonNull(startedAt, "startedAt must not be null");
    }
}
