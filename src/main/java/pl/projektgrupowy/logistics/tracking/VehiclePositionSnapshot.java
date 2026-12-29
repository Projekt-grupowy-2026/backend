package pl.projektgrupowy.logistics.tracking;

import java.time.Instant;
import java.util.Objects;

public record VehiclePositionSnapshot(
        double latitude, double longitude, double speedKmh, Instant recordedAt, String sharingState) {

    public VehiclePositionSnapshot {
        Objects.requireNonNull(recordedAt, "recordedAt must not be null");
        Objects.requireNonNull(sharingState, "sharingState must not be null");
    }
}
