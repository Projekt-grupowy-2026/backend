package pl.projektgrupowy.logistics.tracking.internal;

import java.time.Instant;
import java.util.UUID;

record TripMonitoringItemResponse(
        UUID id,
        UUID assignmentId,
        UUID routePlanId,
        TripExecutionStatus status,
        Instant startedAt,
        Instant completedAt,
        Object lastPosition,
        Object eta,
        TripDriverResponse driver,
        TripRouteSummaryResponse route) {}
