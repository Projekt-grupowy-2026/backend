package pl.projektgrupowy.logistics.planning;

import java.util.Objects;
import java.util.UUID;

public record RouteId(UUID value) {

    public RouteId {
        Objects.requireNonNull(value, "RouteId value must not be null");
    }
}
