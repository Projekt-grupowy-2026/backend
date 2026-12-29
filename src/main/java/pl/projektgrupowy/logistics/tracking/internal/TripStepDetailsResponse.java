package pl.projektgrupowy.logistics.tracking.internal;

import java.time.Instant;
import pl.projektgrupowy.logistics.tracking.TripStepEtaSummary;

record TripStepDetailsResponse(
        int sequence,
        String stepType,
        TripRoutePointResponse point,
        TripStepExecutionResponse execution,
        Instant plannedStartAt,
        Instant plannedEndAt,
        TripStepEtaSummary eta) {}
