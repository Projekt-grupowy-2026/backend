package pl.projektgrupowy.logistics.planning.internal;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

record RoutePlanResponse(
        UUID id,
        String name,
        RoutePlanStatus status,
        Instant plannedStartAt,
        String startPointName,
        String endPointName,
        Instant plannedEndAt,
        Instant createdAt,
        Instant updatedAt,
        List<RoutePointResponse> points,
        RouteDriverResponse driver) {}
