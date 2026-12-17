package pl.projektgrupowy.logistics.planning.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "route_step")
class RouteStepEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "route_plan_id", nullable = false, updatable = false)
    private UUID routePlanId;

    @Column(name = "sequence_no", nullable = false)
    private int sequenceNo;

    @Enumerated(EnumType.STRING)
    @Column(name = "step_type", nullable = false, columnDefinition = "text")
    private RouteStepType stepType;

    protected RouteStepEntity() {}

    RouteStepEntity(UUID id, UUID routePlanId, int sequenceNo, RouteStepType stepType) {
        this.id = id;
        this.routePlanId = routePlanId;
        this.sequenceNo = sequenceNo;
        this.stepType = stepType;
    }

    UUID getId() {
        return id;
    }

    UUID getRoutePlanId() {
        return routePlanId;
    }

    int getSequenceNo() {
        return sequenceNo;
    }

    RouteStepType getStepType() {
        return stepType;
    }
}
