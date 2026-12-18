package pl.projektgrupowy.logistics.planning;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record RoutePlanSummary(
        UUID id,
        String name,
        String status,
        Instant plannedStartAt,
        String startPointName,
        String endPointName,
        Instant plannedEndAt,
        Instant createdAt,
        Instant updatedAt,
        List<RoutePointSummary> points) {

    public RoutePlanSummary {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(name, "name must not be null");
        Objects.requireNonNull(status, "status must not be null");
        Objects.requireNonNull(startPointName, "startPointName must not be null");
        Objects.requireNonNull(endPointName, "endPointName must not be null");
        Objects.requireNonNull(createdAt, "createdAt must not be null");
        Objects.requireNonNull(updatedAt, "updatedAt must not be null");
        points = List.copyOf(Objects.requireNonNull(points, "points must not be null"));
    }
}
