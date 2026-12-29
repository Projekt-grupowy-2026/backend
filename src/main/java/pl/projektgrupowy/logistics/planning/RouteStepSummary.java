package pl.projektgrupowy.logistics.planning;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record RouteStepSummary(
        UUID stepId,
        int sequenceNo,
        String stepType,
        BigDecimal plannedDistanceMeters,
        Integer plannedDurationSeconds,
        Instant plannedStartAt,
        Instant plannedArrivalAt,
        String name,
        String stopType,
        double startLatitude,
        double startLongitude,
        double endLatitude,
        double endLongitude) {

    public RouteStepSummary {
        Objects.requireNonNull(stepId, "stepId must not be null");
        Objects.requireNonNull(stepType, "stepType must not be null");
    }
}
