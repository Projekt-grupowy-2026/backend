package pl.projektgrupowy.logistics.access.internal;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.projektgrupowy.logistics.access.AuthenticatedParticipant;
import pl.projektgrupowy.logistics.access.CurrentParticipant;

@RestController
@PreAuthorize("denyAll()")
class CurrentParticipantController {

    private final CurrentParticipant currentParticipant;

    CurrentParticipantController(CurrentParticipant currentParticipant) {
        this.currentParticipant = currentParticipant;
    }

    @GetMapping("/api/v1/me")
    @PreAuthorize("isAuthenticated()")
    AuthenticatedParticipant currentParticipant() {
        return currentParticipant.get();
    }
}
