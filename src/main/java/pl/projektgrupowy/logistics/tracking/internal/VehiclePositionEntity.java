package pl.projektgrupowy.logistics.tracking.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.locationtech.jts.geom.Point;

@Entity
@Table(name = "vehicle_position")
class VehiclePositionEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "trip_execution_id", nullable = false, updatable = false)
    private UUID tripExecutionId;

    @Column(name = "position", nullable = false, columnDefinition = "geography(Point,4326)")
    private Point position;

    @Column(name = "speed_kmh", nullable = false, precision = 8, scale = 2)
    private BigDecimal speedKmh;

    @Enumerated(EnumType.STRING)
    @Column(name = "sharing_state", nullable = false, columnDefinition = "text")
    private SharingState sharingState;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;

    protected VehiclePositionEntity() {}

    VehiclePositionEntity(
            UUID id,
            UUID tripExecutionId,
            Point position,
            BigDecimal speedKmh,
            SharingState sharingState,
            Instant recordedAt,
            Instant receivedAt) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.tripExecutionId = Objects.requireNonNull(tripExecutionId, "tripExecutionId must not be null");
        this.position = Objects.requireNonNull(position, "position must not be null");
        this.speedKmh = Objects.requireNonNull(speedKmh, "speedKmh must not be null");
        this.sharingState = Objects.requireNonNull(sharingState, "sharingState must not be null");
        this.recordedAt = Objects.requireNonNull(recordedAt, "recordedAt must not be null");
        this.receivedAt = Objects.requireNonNull(receivedAt, "receivedAt must not be null");
    }

    UUID getId() {
        return id;
    }

    UUID getTripExecutionId() {
        return tripExecutionId;
    }

    Point getPosition() {
        return position;
    }

    BigDecimal getSpeedKmh() {
        return speedKmh;
    }

    SharingState getSharingState() {
        return sharingState;
    }

    Instant getRecordedAt() {
        return recordedAt;
    }

    Instant getReceivedAt() {
        return receivedAt;
    }
}
