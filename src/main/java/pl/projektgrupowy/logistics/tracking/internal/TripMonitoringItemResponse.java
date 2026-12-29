package pl.projektgrupowy.logistics.tracking.internal;

import java.time.Instant;
import java.util.UUID;
import pl.projektgrupowy.logistics.tracking.TripStepEtaSummary;

record TripMonitoringItemResponse(
        UUID id,
        UUID assignmentId,
        UUID routePlanId,
        TripExecutionStatus status,
        Instant startedAt,
        Instant completedAt,
        LocationSampleResponse lastPosition,
        TripStepEtaSummary eta,
        TripDriverResponse driver,
        TripRouteSummaryResponse route) {}
