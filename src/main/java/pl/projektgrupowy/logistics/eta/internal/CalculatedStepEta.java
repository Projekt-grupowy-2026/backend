package pl.projektgrupowy.logistics.eta.internal;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

record CalculatedStepEta(
        UUID tripId,
        UUID routeStepId,
        Instant estimatedArrivalAt,
        Integer delayMinutes,
        DelayStatus delayStatus,
        Instant calculatedAt) {

    CalculatedStepEta {
        Objects.requireNonNull(tripId, "tripId must not be null");
        Objects.requireNonNull(routeStepId, "routeStepId must not be null");
        Objects.requireNonNull(delayStatus, "delayStatus must not be null");
        Objects.requireNonNull(calculatedAt, "calculatedAt must not be null");
    }
}
