package pl.projektgrupowy.logistics.tracking.internal;

import java.util.UUID;

class TripExecutionNotFoundException extends RuntimeException {

    TripExecutionNotFoundException(UUID tripId) {
        super("Trip execution not found: " + tripId);
    }
}
