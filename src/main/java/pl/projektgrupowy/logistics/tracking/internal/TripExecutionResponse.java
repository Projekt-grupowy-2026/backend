package pl.projektgrupowy.logistics.tracking.internal;

import java.time.Instant;
import java.util.UUID;

record TripExecutionResponse(
        UUID id,
        UUID assignmentId,
        UUID routePlanId,
        TripExecutionStatus status,
        Instant startedAt,
        Instant completedAt) {}
