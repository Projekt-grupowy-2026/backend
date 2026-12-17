package pl.projektgrupowy.logistics.planning.internal;

import java.util.UUID;

class RoutePlanNotFoundException extends RuntimeException {

    RoutePlanNotFoundException(UUID routeId) {
        super("Route plan not found: " + routeId);
    }
}
