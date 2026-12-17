package pl.projektgrupowy.logistics.planning.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.locationtech.jts.geom.LineString;

@Entity
@Table(name = "route_segment")
class RouteSegmentEntity {

    @Id
    @Column(name = "step_id", nullable = false, updatable = false)
    private UUID stepId;

    @Column(name = "step_type", nullable = false, updatable = false, columnDefinition = "text")
    private String stepType;

    @Column(name = "path", nullable = false, columnDefinition = "geography(LineString,4326)")
    private LineString path;

    @Column(name = "planned_distance_m", nullable = false, precision = 12, scale = 2)
    private BigDecimal plannedDistanceM;

    @Column(name = "planned_duration_seconds", nullable = false)
    private int plannedDurationSeconds;

    @Column(name = "planned_arrival_at")
    private Instant plannedArrivalAt;

    protected RouteSegmentEntity() {}

    RouteSegmentEntity(
            UUID stepId,
            LineString path,
            BigDecimal plannedDistanceM,
            int plannedDurationSeconds,
            Instant plannedArrivalAt) {
        this.stepId = stepId;
        this.stepType = RouteStepType.SEGMENT.name();
        this.path = path;
        this.plannedDistanceM = plannedDistanceM;
        this.plannedDurationSeconds = plannedDurationSeconds;
        this.plannedArrivalAt = plannedArrivalAt;
    }

    UUID getStepId() {
        return stepId;
    }

    LineString getPath() {
        return path;
    }

    BigDecimal getPlannedDistanceM() {
        return plannedDistanceM;
    }

    int getPlannedDurationSeconds() {
        return plannedDurationSeconds;
    }

    Instant getPlannedArrivalAt() {
        return plannedArrivalAt;
    }
}
