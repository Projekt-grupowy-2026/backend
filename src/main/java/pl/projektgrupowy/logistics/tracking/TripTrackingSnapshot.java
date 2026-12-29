package pl.projektgrupowy.logistics.tracking;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import pl.projektgrupowy.logistics.planning.RouteId;

public record TripTrackingSnapshot(
        TripId tripId,
        RouteId routeId,
        String status,
        Instant startedAt,
        Instant completedAt,
        List<TripStepTrackingSnapshot> steps,
        VehiclePositionSnapshot latestPosition) {

    public TripTrackingSnapshot {
        Objects.requireNonNull(tripId, "tripId must not be null");
        Objects.requireNonNull(routeId, "routeId must not be null");
        Objects.requireNonNull(status, "status must not be null");
        steps = List.copyOf(Objects.requireNonNull(steps, "steps must not be null"));
    }
}
