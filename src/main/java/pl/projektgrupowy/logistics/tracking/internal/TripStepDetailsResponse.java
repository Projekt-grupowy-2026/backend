package pl.projektgrupowy.logistics.tracking.internal;

import java.time.Instant;

record TripStepDetailsResponse(
        int sequence,
        String stepType,
        TripRoutePointResponse point,
        TripStepExecutionResponse execution,
        Instant plannedStartAt,
        Instant plannedEndAt,
        Object eta) {}
