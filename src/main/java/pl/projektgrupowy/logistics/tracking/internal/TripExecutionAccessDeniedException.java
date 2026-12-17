package pl.projektgrupowy.logistics.tracking.internal;

import java.util.UUID;

class TripExecutionAccessDeniedException extends RuntimeException {

    TripExecutionAccessDeniedException(UUID tripId) {
        super("Driver is not assigned to trip execution: " + tripId);
    }
}
