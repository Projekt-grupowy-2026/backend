package pl.projektgrupowy.logistics.tracking;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record TripStepEtaSummary(
        UUID tripId,
        UUID routeStepId,
        Instant estimatedArrivalAt,
        Integer delayMinutes,
        String delayStatus,
        Instant calculatedAt) {

    public TripStepEtaSummary {
        Objects.requireNonNull(tripId, "tripId must not be null");
        Objects.requireNonNull(routeStepId, "routeStepId must not be null");
        Objects.requireNonNull(delayStatus, "delayStatus must not be null");
        Objects.requireNonNull(calculatedAt, "calculatedAt must not be null");
    }
}
