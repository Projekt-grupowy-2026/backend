package pl.projektgrupowy.logistics.tracking.internal;

import java.util.Optional;
import java.util.UUID;
import pl.projektgrupowy.logistics.access.CurrentParticipant;
import pl.projektgrupowy.logistics.access.ParticipantDirectory;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.planning.RouteAssignmentSummary;

final class TripAccessSupport {

    private TripAccessSupport() {}

    static void verifyDriverOwnership(
            UUID tripId,
            RouteAssignmentSummary assignment,
            CurrentParticipant currentParticipant,
            ParticipantDirectory participantDirectory) {
        String subject = currentParticipant.get().subject();
        Optional<ParticipantId> callerId = participantDirectory.findIdByKeycloakSubject(subject);
        if (callerId.isEmpty() || !callerId.get().equals(assignment.driverId())) {
            throw new TripExecutionAccessDeniedException(tripId);
        }
    }
}
