package pl.projektgrupowy.logistics.eta.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Embeddable
class TripStepEtaId implements Serializable {

    private static final long serialVersionUID = 1L;

    @Column(name = "trip_execution_id", nullable = false, updatable = false)
    private UUID tripExecutionId;

    @Column(name = "route_step_id", nullable = false, updatable = false)
    private UUID routeStepId;

    protected TripStepEtaId() {}

    TripStepEtaId(UUID tripExecutionId, UUID routeStepId) {
        this.tripExecutionId = Objects.requireNonNull(tripExecutionId, "tripExecutionId must not be null");
        this.routeStepId = Objects.requireNonNull(routeStepId, "routeStepId must not be null");
    }

    UUID getTripExecutionId() {
        return tripExecutionId;
    }

    UUID getRouteStepId() {
        return routeStepId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof TripStepEtaId other)) {
            return false;
        }
        return Objects.equals(tripExecutionId, other.tripExecutionId) && Objects.equals(routeStepId, other.routeStepId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(tripExecutionId, routeStepId);
    }
}
