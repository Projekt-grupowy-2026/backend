package pl.projektgrupowy.logistics.planning;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import pl.projektgrupowy.logistics.access.ParticipantId;

public record RouteAssigned(UUID assignmentId, RouteId routeId, ParticipantId driverId, Instant assignedAt) {

    public RouteAssigned {
        Objects.requireNonNull(assignmentId, "assignmentId must not be null");
        Objects.requireNonNull(routeId, "routeId must not be null");
        Objects.requireNonNull(driverId, "driverId must not be null");
        Objects.requireNonNull(assignedAt, "assignedAt must not be null");
    }
}
