package pl.projektgrupowy.logistics.eta.internal;

import java.util.UUID;

class EtaTripNotFoundException extends RuntimeException {

    EtaTripNotFoundException(UUID tripId) {
        super("Trip execution not found: " + tripId);
    }
}
