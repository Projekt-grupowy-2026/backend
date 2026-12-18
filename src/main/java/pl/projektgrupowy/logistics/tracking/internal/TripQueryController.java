package pl.projektgrupowy.logistics.tracking.internal;

import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/trips")
@PreAuthorize("denyAll()")
class TripQueryController {

    private final TripQueryService tripQueryService;

    TripQueryController(TripQueryService tripQueryService) {
        this.tripQueryService = tripQueryService;
    }

    @GetMapping
    @PreAuthorize("hasRole('DISPATCHER')")
    TripListResponse listTrips(@RequestParam(required = false) TripExecutionStatus status) {
        return tripQueryService.listTrips(status);
    }

    @GetMapping("/{tripId}")
    @PreAuthorize("hasAnyRole('DISPATCHER', 'DRIVER')")
    TripDetailsResponse getTrip(@PathVariable UUID tripId) {
        return tripQueryService.getTrip(tripId);
    }
}
