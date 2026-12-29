package pl.projektgrupowy.logistics.tracking.internal;

import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/trips/{tripId}/steps")
@PreAuthorize("denyAll()")
class TripStepController {

    private final TripStepExecutionService tripStepExecutionService;

    TripStepController(TripStepExecutionService tripStepExecutionService) {
        this.tripStepExecutionService = tripStepExecutionService;
    }

    @PostMapping("/{stepId}/start")
    @PreAuthorize("hasRole('DRIVER')")
    TripStepExecutionResponse startStep(@PathVariable UUID tripId, @PathVariable UUID stepId) {
        return tripStepExecutionService.startStep(tripId, stepId);
    }

    @PostMapping("/{stepId}/finish")
    @PreAuthorize("hasRole('DRIVER')")
    TripStepExecutionResponse finishStep(@PathVariable UUID tripId, @PathVariable UUID stepId) {
        return tripStepExecutionService.finishStep(tripId, stepId);
    }
}
