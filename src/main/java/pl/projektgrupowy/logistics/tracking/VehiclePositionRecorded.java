package pl.projektgrupowy.logistics.tracking;

import java.time.Instant;
import java.util.Objects;
import pl.projektgrupowy.logistics.access.ParticipantId;

public record VehiclePositionRecorded(
        TripId tripId, ParticipantId driverId, Instant recordedAt, double latitude, double longitude, double speedKmh) {

    public VehiclePositionRecorded {
        Objects.requireNonNull(tripId, "tripId must not be null");
        Objects.requireNonNull(driverId, "driverId must not be null");
        Objects.requireNonNull(recordedAt, "recordedAt must not be null");
        if (!Double.isFinite(latitude) || latitude < -90.0 || latitude > 90.0) {
            throw new IllegalArgumentException("latitude must be a finite value in [-90.0, 90.0]");
        }
        if (!Double.isFinite(longitude) || longitude < -180.0 || longitude > 180.0) {
            throw new IllegalArgumentException("longitude must be a finite value in [-180.0, 180.0]");
        }
        if (!Double.isFinite(speedKmh) || speedKmh < 0.0) {
            throw new IllegalArgumentException("speedKmh must be a finite value >= 0.0");
        }
    }
}
