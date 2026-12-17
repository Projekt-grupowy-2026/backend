package pl.projektgrupowy.logistics.planning.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.locationtech.jts.geom.Point;

@Entity
@Table(name = "route_plan")
class RoutePlanEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "name", nullable = false, columnDefinition = "text")
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, columnDefinition = "text")
    private RoutePlanStatus status;

    @Column(name = "planned_start_at")
    private Instant plannedStartAt;

    @Column(name = "start_point_name", nullable = false, columnDefinition = "text")
    private String startPointName;

    @Column(name = "start_point", nullable = false, columnDefinition = "geography(Point,4326)")
    private Point startPoint;

    @Column(name = "planned_end_at")
    private Instant plannedEndAt;

    @Column(name = "end_point_name", nullable = false, columnDefinition = "text")
    private String endPointName;

    @Column(name = "end_point", nullable = false, columnDefinition = "geography(Point,4326)")
    private Point endPoint;

    @Column(name = "created_by_participant_id", nullable = false, updatable = false)
    private UUID createdByParticipantId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected RoutePlanEntity() {}

    RoutePlanEntity(
            UUID id,
            String name,
            RoutePlanStatus status,
            Instant plannedStartAt,
            String startPointName,
            Point startPoint,
            Instant plannedEndAt,
            String endPointName,
            Point endPoint,
            UUID createdByParticipantId,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.name = name;
        this.status = status;
        this.plannedStartAt = plannedStartAt;
        this.startPointName = startPointName;
        this.startPoint = startPoint;
        this.plannedEndAt = plannedEndAt;
        this.endPointName = endPointName;
        this.endPoint = endPoint;
        this.createdByParticipantId = createdByParticipantId;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    void update(
            String name,
            Instant plannedStartAt,
            String startPointName,
            Point startPoint,
            Instant plannedEndAt,
            String endPointName,
            Point endPoint,
            Instant updatedAt) {
        this.name = name;
        this.plannedStartAt = plannedStartAt;
        this.startPointName = startPointName;
        this.startPoint = startPoint;
        this.plannedEndAt = plannedEndAt;
        this.endPointName = endPointName;
        this.endPoint = endPoint;
        this.updatedAt = updatedAt;
    }

    void markAssigned(Instant updatedAt) {
        this.status = RoutePlanStatus.ASSIGNED;
        this.updatedAt = updatedAt;
    }

    UUID getId() {
        return id;
    }

    String getName() {
        return name;
    }

    RoutePlanStatus getStatus() {
        return status;
    }

    Instant getPlannedStartAt() {
        return plannedStartAt;
    }

    String getStartPointName() {
        return startPointName;
    }

    Point getStartPoint() {
        return startPoint;
    }

    Instant getPlannedEndAt() {
        return plannedEndAt;
    }

    String getEndPointName() {
        return endPointName;
    }

    Point getEndPoint() {
        return endPoint;
    }

    UUID getCreatedByParticipantId() {
        return createdByParticipantId;
    }

    Instant getCreatedAt() {
        return createdAt;
    }

    Instant getUpdatedAt() {
        return updatedAt;
    }
}
