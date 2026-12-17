package pl.projektgrupowy.logistics.access.internal;

import java.time.Clock;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.access.ParticipantResolver;

@Service
class JpaParticipantResolver implements ParticipantResolver {

    private final ParticipantRepository participantRepository;
    private final Clock clock;

    JpaParticipantResolver(ParticipantRepository participantRepository, Clock clock) {
        this.participantRepository = participantRepository;
        this.clock = clock;
    }

    @Override
    @Transactional
    public ParticipantId resolveOrCreate(String keycloakSubject, String displayName) {
        Objects.requireNonNull(keycloakSubject, "keycloakSubject must not be null");
        if (keycloakSubject.isBlank()) {
            throw new IllegalArgumentException("keycloakSubject must not be blank");
        }
        String effectiveDisplayName =
                (displayName == null || displayName.isBlank()) ? keycloakSubject : displayName.trim();

        return participantRepository
                .findByKeycloakSubject(keycloakSubject)
                .map(entity -> new ParticipantId(entity.getId()))
                .orElseGet(() -> insertAndFind(keycloakSubject, effectiveDisplayName));
    }

    private ParticipantId insertAndFind(String keycloakSubject, String displayName) {
        participantRepository.insertIfAbsent(UUID.randomUUID(), keycloakSubject, displayName, clock.instant());
        return participantRepository
                .findByKeycloakSubject(keycloakSubject)
                .map(entity -> new ParticipantId(entity.getId()))
                .orElseThrow(() -> new IllegalStateException("Failed to resolve participant: " + keycloakSubject));
    }
}
