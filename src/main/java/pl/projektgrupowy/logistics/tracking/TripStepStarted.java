package pl.projektgrupowy.logistics.tracking;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import pl.projektgrupowy.logistics.access.ParticipantId;

public record TripStepStarted(TripId tripId, UUID stepId, String stepType, ParticipantId driverId, Instant startedAt) {

    public TripStepStarted {
        Objects.requireNonNull(tripId, "tripId must not be null");
        Objects.requireNonNull(stepId, "stepId must not be null");
        Objects.requireNonNull(stepType, "stepType must not be null");
        Objects.requireNonNull(driverId, "driverId must not be null");
        Objects.requireNonNull(startedAt, "startedAt must not be null");
    }
}
