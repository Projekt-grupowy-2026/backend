package pl.projektgrupowy.logistics.planning.internal;

import java.util.UUID;

class DriverNotFoundException extends RuntimeException {

    DriverNotFoundException(UUID driverParticipantId) {
        super("Driver participant not found: " + driverParticipantId);
    }
}
