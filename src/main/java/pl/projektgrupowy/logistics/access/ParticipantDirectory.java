package pl.projektgrupowy.logistics.access;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Read-only directory of persisted participants for cross-module lookup and driver listing. */
public interface ParticipantDirectory {

    List<ParticipantSummary> findAllDrivers();

    /** Unknown IDs are absent from the result. */
    Map<ParticipantId, ParticipantSummary> findByIds(Collection<ParticipantId> participantIds);

    boolean existsDriverById(ParticipantId participantId);

    Optional<ParticipantId> findIdByKeycloakSubject(String keycloakSubject);
}
