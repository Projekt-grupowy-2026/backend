package pl.projektgrupowy.logistics.eta.internal;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "trip_step_eta")
class TripStepEtaEntity {

    @EmbeddedId
    private TripStepEtaId id;

    @Column(name = "estimated_arrival_at")
    private Instant estimatedArrivalAt;

    @Column(name = "delay_minutes")
    private Integer delayMinutes;

    @Enumerated(EnumType.STRING)
    @Column(name = "delay_status", nullable = false, columnDefinition = "text")
    private DelayStatus delayStatus;

    @Column(name = "calculated_at", nullable = false)
    private Instant calculatedAt;

    protected TripStepEtaEntity() {}

    TripStepEtaEntity(
            TripStepEtaId id,
            Instant estimatedArrivalAt,
            Integer delayMinutes,
            DelayStatus delayStatus,
            Instant calculatedAt) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.estimatedArrivalAt = estimatedArrivalAt;
        this.delayMinutes = delayMinutes;
        this.delayStatus = Objects.requireNonNull(delayStatus, "delayStatus must not be null");
        this.calculatedAt = Objects.requireNonNull(calculatedAt, "calculatedAt must not be null");
    }

    TripStepEtaId getId() {
        return id;
    }

    Instant getEstimatedArrivalAt() {
        return estimatedArrivalAt;
    }

    Integer getDelayMinutes() {
        return delayMinutes;
    }

    DelayStatus getDelayStatus() {
        return delayStatus;
    }

    Instant getCalculatedAt() {
        return calculatedAt;
    }

    void update(Instant estimatedArrivalAt, Integer delayMinutes, DelayStatus delayStatus, Instant calculatedAt) {
        this.estimatedArrivalAt = estimatedArrivalAt;
        this.delayMinutes = delayMinutes;
        this.delayStatus = Objects.requireNonNull(delayStatus, "delayStatus must not be null");
        this.calculatedAt = Objects.requireNonNull(calculatedAt, "calculatedAt must not be null");
    }
}
