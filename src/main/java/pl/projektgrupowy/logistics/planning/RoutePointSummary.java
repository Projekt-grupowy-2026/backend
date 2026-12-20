package pl.projektgrupowy.logistics.planning;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record RoutePointSummary(
        UUID id,
        int sequence,
        String pointType,
        String name,
        double latitude,
        double longitude,
        String stopType,
        Integer plannedDurationSeconds,
        Instant plannedArrivalAt) {

    public RoutePointSummary {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(pointType, "pointType must not be null");
        Objects.requireNonNull(name, "name must not be null");
    }
}
