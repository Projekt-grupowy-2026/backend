package pl.projektgrupowy.logistics.tracking;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record TripStepTrackingSnapshot(UUID routeStepId, String status, Instant startedAt, Instant completedAt) {

    public TripStepTrackingSnapshot {
        Objects.requireNonNull(routeStepId, "routeStepId must not be null");
        Objects.requireNonNull(status, "status must not be null");
    }
}
