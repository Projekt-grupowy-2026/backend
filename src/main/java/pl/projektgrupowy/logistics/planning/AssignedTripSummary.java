package pl.projektgrupowy.logistics.planning;

import java.util.Objects;
import java.util.UUID;

public record AssignedTripSummary(UUID tripId, String status) {

    public AssignedTripSummary {
        Objects.requireNonNull(tripId, "tripId must not be null");
        Objects.requireNonNull(status, "status must not be null");
    }
}
