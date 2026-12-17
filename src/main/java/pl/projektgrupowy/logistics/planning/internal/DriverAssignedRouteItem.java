package pl.projektgrupowy.logistics.planning.internal;

import java.util.UUID;

record DriverAssignedRouteItem(UUID tripId, UUID assignmentId, RoutePlanResponse route) {}
