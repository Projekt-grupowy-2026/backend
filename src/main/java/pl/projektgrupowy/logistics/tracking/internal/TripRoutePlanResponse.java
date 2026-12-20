package pl.projektgrupowy.logistics.tracking.internal;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

record TripRoutePlanResponse(
        UUID id,
        String name,
        String status,
        Instant plannedStartAt,
        String startPointName,
        String endPointName,
        Instant plannedEndAt,
        Instant createdAt,
        Instant updatedAt,
        List<TripRoutePointResponse> points,
        TripDriverResponse driver) {}
