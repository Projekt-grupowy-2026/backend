package pl.projektgrupowy.logistics.tracking.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "trip_step_execution")
class TripStepExecutionEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "trip_execution_id", nullable = false, updatable = false)
    private UUID tripExecutionId;

    @Column(name = "route_step_id", nullable = false, updatable = false)
    private UUID routeStepId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private TripExecutionStatus status;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected TripStepExecutionEntity() {}

    TripStepExecutionEntity(
            UUID id,
            UUID tripExecutionId,
            UUID routeStepId,
            TripExecutionStatus status,
            Instant startedAt,
            Instant completedAt) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.tripExecutionId = Objects.requireNonNull(tripExecutionId, "tripExecutionId must not be null");
        this.routeStepId = Objects.requireNonNull(routeStepId, "routeStepId must not be null");
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.startedAt = startedAt;
        this.completedAt = completedAt;
    }

    UUID getId() {
        return id;
    }

    UUID getTripExecutionId() {
        return tripExecutionId;
    }

    UUID getRouteStepId() {
        return routeStepId;
    }

    TripExecutionStatus getStatus() {
        return status;
    }

    Instant getStartedAt() {
        return startedAt;
    }

    Instant getCompletedAt() {
        return completedAt;
    }

    void start(Instant now) {
        if (this.status != TripExecutionStatus.PLANNED) {
            throw new TripExecutionConflictException(
                    "Trip step " + routeStepId + " cannot be started from status " + this.status);
        }
        this.status = TripExecutionStatus.IN_PROGRESS;
        this.startedAt = Objects.requireNonNull(now, "now must not be null");
    }

    void finish(Instant now) {
        if (this.status != TripExecutionStatus.IN_PROGRESS) {
            throw new TripExecutionConflictException(
                    "Trip step " + routeStepId + " cannot be completed from status " + this.status);
        }
        this.status = TripExecutionStatus.COMPLETED;
        this.completedAt = Objects.requireNonNull(now, "now must not be null");
    }
}
