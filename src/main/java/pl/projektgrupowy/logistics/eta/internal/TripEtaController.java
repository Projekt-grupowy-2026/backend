package pl.projektgrupowy.logistics.eta.internal;

import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.projektgrupowy.logistics.tracking.TripStepEtaSummary;

@RestController
@RequestMapping("/api/v1/trips/{tripId}/eta")
@PreAuthorize("denyAll()")
class TripEtaController {

    private final TripEtaQueryService tripEtaQueryService;

    TripEtaController(TripEtaQueryService tripEtaQueryService) {
        this.tripEtaQueryService = tripEtaQueryService;
    }

    @GetMapping
    @PreAuthorize("hasRole('DISPATCHER')")
    List<TripStepEtaSummary> getTripEta(@PathVariable UUID tripId) {
        return tripEtaQueryService.getTripEta(tripId);
    }
}
