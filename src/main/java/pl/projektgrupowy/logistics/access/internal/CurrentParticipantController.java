package pl.projektgrupowy.logistics.access.internal;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.projektgrupowy.logistics.access.AuthenticatedParticipant;
import pl.projektgrupowy.logistics.access.CurrentParticipant;

@RestController
class CurrentParticipantController {

    private final CurrentParticipant currentParticipant;

    CurrentParticipantController(CurrentParticipant currentParticipant) {
        this.currentParticipant = currentParticipant;
    }

    @GetMapping("/api/v1/me")
    AuthenticatedParticipant currentParticipant() {
        return currentParticipant.get();
    }
}
