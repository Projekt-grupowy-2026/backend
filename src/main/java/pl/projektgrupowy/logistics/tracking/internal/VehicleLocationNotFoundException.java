package pl.projektgrupowy.logistics.tracking.internal;

import java.util.UUID;

class VehicleLocationNotFoundException extends RuntimeException {

    VehicleLocationNotFoundException(UUID tripId) {
        super("No location recorded for trip " + tripId);
    }
}
