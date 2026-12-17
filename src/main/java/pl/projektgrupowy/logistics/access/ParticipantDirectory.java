package pl.projektgrupowy.logistics.access;

import java.util.List;
import java.util.Optional;

/** Read-only directory of persisted participants for cross-module lookup and driver listing. */
public interface ParticipantDirectory {

    List<ParticipantSummary> findAllDrivers();

    boolean existsDriverById(ParticipantId participantId);

    Optional<ParticipantId> findIdByKeycloakSubject(String keycloakSubject);
}
