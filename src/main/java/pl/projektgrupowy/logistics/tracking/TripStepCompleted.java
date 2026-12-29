package pl.projektgrupowy.logistics.tracking;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import pl.projektgrupowy.logistics.access.ParticipantId;

public record TripStepCompleted(
        TripId tripId, UUID stepId, String stepType, ParticipantId driverId, Instant completedAt) {

    public TripStepCompleted {
        Objects.requireNonNull(tripId, "tripId must not be null");
        Objects.requireNonNull(stepId, "stepId must not be null");
        Objects.requireNonNull(stepType, "stepType must not be null");
        Objects.requireNonNull(driverId, "driverId must not be null");
        Objects.requireNonNull(completedAt, "completedAt must not be null");
    }
}
