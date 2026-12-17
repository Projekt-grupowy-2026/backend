package pl.projektgrupowy.logistics.access.internal;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.projektgrupowy.logistics.access.ParticipantDirectory;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.access.ParticipantRole;
import pl.projektgrupowy.logistics.access.ParticipantSummary;

@Service
@Transactional(readOnly = true)
class JpaParticipantDirectory implements ParticipantDirectory {

    private final ParticipantRepository participantRepository;

    JpaParticipantDirectory(ParticipantRepository participantRepository) {
        this.participantRepository = participantRepository;
    }

    @Override
    public List<ParticipantSummary> findAllDrivers() {
        return participantRepository.findByRoleOrderByDisplayNameAscIdAsc(ParticipantRole.DRIVER).stream()
                .map(entity -> new ParticipantSummary(new ParticipantId(entity.getId()), entity.getDisplayName()))
                .toList();
    }

    @Override
    public boolean existsDriverById(ParticipantId participantId) {
        Objects.requireNonNull(participantId, "participantId must not be null");
        return participantRepository.existsByIdAndRole(participantId.value(), ParticipantRole.DRIVER);
    }

    @Override
    public Optional<ParticipantId> findIdByKeycloakSubject(String keycloakSubject) {
        Objects.requireNonNull(keycloakSubject, "keycloakSubject must not be null");
        if (keycloakSubject.isBlank()) {
            return Optional.empty();
        }
        return participantRepository
                .findByKeycloakSubject(keycloakSubject)
                .map(entity -> new ParticipantId(entity.getId()));
    }
}
