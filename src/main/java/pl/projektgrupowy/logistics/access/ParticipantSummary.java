package pl.projektgrupowy.logistics.access;

import java.util.Objects;

public record ParticipantSummary(ParticipantId id, String displayName) {

    public ParticipantSummary {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(displayName, "displayName must not be null");
    }
}
