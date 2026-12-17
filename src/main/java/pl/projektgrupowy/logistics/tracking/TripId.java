package pl.projektgrupowy.logistics.tracking;

import java.util.Objects;
import java.util.UUID;

public record TripId(UUID value) {

    public TripId {
        Objects.requireNonNull(value, "TripId value must not be null");
    }
}
