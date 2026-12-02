package pl.projektgrupowy.logistics.access;

import java.util.Objects;
import java.util.UUID;

/**
 * Internal surrogate identifier for an application participant, owned and resolved by {@code access}
 * from the opaque OIDC {@code sub} claim. Other modules must not parse JWT subjects directly.
 */
public record ParticipantId(UUID value) {

    public ParticipantId {
        Objects.requireNonNull(value, "ParticipantId value must not be null");
    }
}
