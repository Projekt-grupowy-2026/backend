package pl.projektgrupowy.logistics.tracking.internal;

import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/trips")
@PreAuthorize("denyAll()")
class TripLifecycleController {

    private final TripExecutionService tripExecutionService;

    TripLifecycleController(TripExecutionService tripExecutionService) {
        this.tripExecutionService = tripExecutionService;
    }

    @PostMapping("/{tripId}/start")
    @PreAuthorize("hasRole('DRIVER')")
    TripExecutionResponse startTrip(@PathVariable UUID tripId) {
        return tripExecutionService.startTrip(tripId);
    }

    @PostMapping("/{tripId}/finish")
    @PreAuthorize("hasRole('DRIVER')")
    TripExecutionResponse finishTrip(@PathVariable UUID tripId) {
        return tripExecutionService.finishTrip(tripId);
    }
}
