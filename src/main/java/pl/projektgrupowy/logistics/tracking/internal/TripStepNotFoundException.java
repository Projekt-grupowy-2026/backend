package pl.projektgrupowy.logistics.tracking.internal;

import java.util.UUID;

class TripStepNotFoundException extends RuntimeException {

    TripStepNotFoundException(UUID tripId, UUID stepId) {
        super("Trip step execution not found for trip " + tripId + " and step " + stepId);
    }
}
