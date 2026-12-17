package pl.projektgrupowy.logistics.access.internal;

import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.projektgrupowy.logistics.access.ParticipantDirectory;

@RestController
@RequestMapping("/api/v1/drivers")
@PreAuthorize("denyAll()")
class DriverController {

    private final ParticipantDirectory participantDirectory;

    DriverController(ParticipantDirectory participantDirectory) {
        this.participantDirectory = participantDirectory;
    }

    @GetMapping
    @PreAuthorize("hasRole('DISPATCHER')")
    List<DriverResponse> listDrivers() {
        return participantDirectory.findAllDrivers().stream()
                .map(participant -> new DriverResponse(participant.id().value(), participant.displayName()))
                .toList();
    }
}
