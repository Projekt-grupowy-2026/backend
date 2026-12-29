package pl.projektgrupowy.logistics.tracking.internal;

import java.time.Instant;
import java.util.UUID;

record TripStepExecutionResponse(
        UUID id, UUID tripId, UUID stepId, TripExecutionStatus status, Instant startedAt, Instant completedAt) {

    static TripStepExecutionResponse from(TripStepExecutionEntity entity) {
        return new TripStepExecutionResponse(
                entity.getId(),
                entity.getTripExecutionId(),
                entity.getRouteStepId(),
                entity.getStatus(),
                entity.getStartedAt(),
                entity.getCompletedAt());
    }
}
