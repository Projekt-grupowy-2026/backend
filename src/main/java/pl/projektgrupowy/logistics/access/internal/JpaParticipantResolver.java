package pl.projektgrupowy.logistics.access.internal;

import java.time.Clock;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.access.ParticipantResolver;
import pl.projektgrupowy.logistics.access.ParticipantRole;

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
    public ParticipantId resolveOrCreate(String keycloakSubject, String displayName, ParticipantRole role) {
        Objects.requireNonNull(keycloakSubject, "keycloakSubject must not be null");
        if (keycloakSubject.isBlank()) {
            throw new IllegalArgumentException("keycloakSubject must not be blank");
        }
        String effectiveDisplayName =
                (displayName == null || displayName.isBlank()) ? keycloakSubject : displayName.trim();

        Optional<ParticipantEntity> existing = participantRepository.findByKeycloakSubject(keycloakSubject);
        if (existing.isPresent()) {
            ParticipantEntity current = existing.get();
            boolean roleMatches = role == null || current.getRole() == role;
            boolean displayNameNeedsUpdate = !effectiveDisplayName.equals(current.getDisplayName())
                    && !effectiveDisplayName.equals(keycloakSubject);
            if (roleMatches && !displayNameNeedsUpdate) {
                return new ParticipantId(current.getId());
            }
            String nextDisplayName = displayNameNeedsUpdate ? effectiveDisplayName : current.getDisplayName();
            return upsertAndFind(keycloakSubject, nextDisplayName, role);
        }
        return upsertAndFind(keycloakSubject, effectiveDisplayName, role);
    }

    private ParticipantId upsertAndFind(String keycloakSubject, String displayName, ParticipantRole role) {
        participantRepository.insertIfAbsent(
                UUID.randomUUID(), keycloakSubject, displayName, role != null ? role.name() : null, clock.instant());
        return participantRepository
                .findByKeycloakSubject(keycloakSubject)
                .map(entity -> new ParticipantId(entity.getId()))
                .orElseThrow(() -> new IllegalStateException("Failed to resolve participant: " + keycloakSubject));
    }
}
