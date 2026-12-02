package pl.projektgrupowy.logistics.tracking;

import java.time.Instant;
import java.util.Objects;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.planning.RouteId;

public record VehiclePositionRecorded(
        RouteId routeId,
        ParticipantId driverId,
        Instant recordedAt,
        double latitude,
        double longitude,
        double speedKmh
) {

    public VehiclePositionRecorded {
        Objects.requireNonNull(routeId, "routeId must not be null");
        Objects.requireNonNull(driverId, "driverId must not be null");
        Objects.requireNonNull(recordedAt, "recordedAt must not be null");
    }
}
