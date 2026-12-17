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
@Table(name = "route_stop")
class RouteStopEntity {

    @Id
    @Column(name = "step_id", nullable = false, updatable = false)
    private UUID stepId;

    @Column(name = "step_type", nullable = false, updatable = false, columnDefinition = "text")
    private String stepType;

    @Column(name = "name", nullable = false, columnDefinition = "text")
    private String name;

    @Column(name = "location", nullable = false, columnDefinition = "geography(Point,4326)")
    private Point location;

    @Enumerated(EnumType.STRING)
    @Column(name = "stop_type", nullable = false, columnDefinition = "text")
    private StopType stopType;

    @Column(name = "planned_start_at")
    private Instant plannedStartAt;

    @Column(name = "planned_duration_seconds", nullable = false)
    private int plannedDurationSeconds;

    protected RouteStopEntity() {}

    RouteStopEntity(
            UUID stepId,
            String name,
            Point location,
            StopType stopType,
            Instant plannedStartAt,
            int plannedDurationSeconds) {
        this.stepId = stepId;
        this.stepType = RouteStepType.STOP.name();
        this.name = name;
        this.location = location;
        this.stopType = stopType;
        this.plannedStartAt = plannedStartAt;
        this.plannedDurationSeconds = plannedDurationSeconds;
    }

    UUID getStepId() {
        return stepId;
    }

    String getName() {
        return name;
    }

    Point getLocation() {
        return location;
    }

    StopType getStopType() {
        return stopType;
    }

    Instant getPlannedStartAt() {
        return plannedStartAt;
    }

    int getPlannedDurationSeconds() {
        return plannedDurationSeconds;
    }
}
