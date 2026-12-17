package pl.projektgrupowy.logistics.planning.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "route_assignment")
class RouteAssignmentEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "route_plan_id", nullable = false, updatable = false)
    private UUID routePlanId;

    @Column(name = "driver_participant_id", nullable = false, updatable = false)
    private UUID driverParticipantId;

    @Column(name = "assigned_at", nullable = false, updatable = false)
    private Instant assignedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    protected RouteAssignmentEntity() {}

    RouteAssignmentEntity(UUID id, UUID routePlanId, UUID driverParticipantId, Instant assignedAt, Instant revokedAt) {
        this.id = id;
        this.routePlanId = routePlanId;
        this.driverParticipantId = driverParticipantId;
        this.assignedAt = assignedAt;
        this.revokedAt = revokedAt;
    }

    UUID getId() {
        return id;
    }

    UUID getRoutePlanId() {
        return routePlanId;
    }

    UUID getDriverParticipantId() {
        return driverParticipantId;
    }

    Instant getAssignedAt() {
        return assignedAt;
    }

    Instant getRevokedAt() {
        return revokedAt;
    }
}
