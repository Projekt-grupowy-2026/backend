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
        LocationSampleResponse lastPosition,
        Object eta,
        TripDriverResponse driver,
        TripRouteSummaryResponse route) {}
