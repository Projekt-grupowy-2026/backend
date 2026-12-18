package pl.projektgrupowy.logistics.access.internal;

import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.projektgrupowy.logistics.access.CurrentParticipant;
import pl.projektgrupowy.logistics.access.ParticipantRole;

@RestController
@PreAuthorize("denyAll()")
class CurrentParticipantController {

    private final CurrentParticipant currentParticipant;

    CurrentParticipantController(CurrentParticipant currentParticipant) {
        this.currentParticipant = currentParticipant;
    }

    @GetMapping("/api/v1/me")
    @PreAuthorize("isAuthenticated()")
    CurrentParticipantResponse currentParticipant() {
        var participant = currentParticipant.get();
        return new CurrentParticipantResponse(participant.subject(), participant.roles());
    }

    record CurrentParticipantResponse(String subject, Set<ParticipantRole> roles) {}
}
