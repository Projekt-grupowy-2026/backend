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
@Table(name = "trip_execution")
class TripExecutionEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "route_assignment_id", nullable = false, updatable = false)
    private UUID routeAssignmentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private TripExecutionStatus status;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected TripExecutionEntity() {}

    TripExecutionEntity(
            UUID id,
            UUID routeAssignmentId,
            TripExecutionStatus status,
            Instant startedAt,
            Instant completedAt,
            Instant createdAt) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.routeAssignmentId = Objects.requireNonNull(routeAssignmentId, "routeAssignmentId must not be null");
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.startedAt = startedAt;
        this.completedAt = completedAt;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
    }

    UUID getId() {
        return id;
    }

    UUID getRouteAssignmentId() {
        return routeAssignmentId;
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

    Instant getCreatedAt() {
        return createdAt;
    }

    void start(Instant now) {
        if (this.status != TripExecutionStatus.PLANNED) {
            throw new TripExecutionConflictException("Trip " + id + " cannot be started from status " + this.status);
        }
        this.status = TripExecutionStatus.IN_PROGRESS;
        this.startedAt = Objects.requireNonNull(now, "now must not be null");
    }

    void finish(Instant now) {
        if (this.status != TripExecutionStatus.IN_PROGRESS) {
            throw new TripExecutionConflictException("Trip " + id + " cannot be completed from status " + this.status);
        }
        this.status = TripExecutionStatus.COMPLETED;
        this.completedAt = Objects.requireNonNull(now, "now must not be null");
    }
}
