package pl.projektgrupowy.logistics.planning;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import pl.projektgrupowy.logistics.access.ParticipantId;

public record RouteAssignmentSummary(
        UUID assignmentId, RouteId routeId, ParticipantId driverId, Instant assignedAt, Instant revokedAt) {

    public RouteAssignmentSummary {
        Objects.requireNonNull(assignmentId, "assignmentId must not be null");
        Objects.requireNonNull(routeId, "routeId must not be null");
        Objects.requireNonNull(driverId, "driverId must not be null");
        Objects.requireNonNull(assignedAt, "assignedAt must not be null");
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }
}
