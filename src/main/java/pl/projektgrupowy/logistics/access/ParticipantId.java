package pl.projektgrupowy.logistics.access;

import java.util.Objects;
import java.util.UUID;

public record ParticipantId(UUID value) {

    public ParticipantId {
        Objects.requireNonNull(value, "ParticipantId value must not be null");
    }
}
