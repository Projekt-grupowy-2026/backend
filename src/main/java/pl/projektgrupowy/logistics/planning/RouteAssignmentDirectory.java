package pl.projektgrupowy.logistics.planning;

import java.util.Optional;
import java.util.UUID;

/** Read-only lookup of persisted route assignments for downstream modules. */
public interface RouteAssignmentDirectory {

    Optional<RouteAssignmentSummary> findById(UUID assignmentId);
}
