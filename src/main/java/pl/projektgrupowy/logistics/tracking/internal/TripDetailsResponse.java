package pl.projektgrupowy.logistics.tracking.internal;

import java.util.List;

record TripDetailsResponse(
        TripExecutionResponse trip, TripRoutePlanResponse route, List<TripStepDetailsResponse> steps) {}
