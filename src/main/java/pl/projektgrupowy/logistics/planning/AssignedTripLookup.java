package pl.projektgrupowy.logistics.planning;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** SPI implemented by tracking to expose trip execution summaries for route assignments without reversing module dependencies. */
public interface AssignedTripLookup {

    Optional<UUID> findTripIdByAssignmentId(UUID assignmentId);

    Map<UUID, AssignedTripSummary> findTripsByAssignmentIds(Collection<UUID> assignmentIds);
}
