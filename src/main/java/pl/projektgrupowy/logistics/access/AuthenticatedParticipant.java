package pl.projektgrupowy.logistics.access;

import java.util.Objects;
import java.util.Set;

public record AuthenticatedParticipant(String subject, Set<ParticipantRole> roles) {

    public AuthenticatedParticipant {
        Objects.requireNonNull(subject, "subject must not be null");
        if (subject.isBlank()) {
            throw new IllegalArgumentException("subject must not be blank");
        }
        roles = Set.copyOf(Objects.requireNonNull(roles, "roles must not be null"));
    }

    public boolean hasRole(ParticipantRole role) {
        return roles.contains(role);
    }
}
