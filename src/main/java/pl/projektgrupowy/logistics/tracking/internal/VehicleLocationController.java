package pl.projektgrupowy.logistics.tracking.internal;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/trips/{tripId}/locations")
@PreAuthorize("denyAll()")
class VehicleLocationController {

    private final VehicleLocationService vehicleLocationService;

    VehicleLocationController(VehicleLocationService vehicleLocationService) {
        this.vehicleLocationService = vehicleLocationService;
    }

    @PostMapping
    @PreAuthorize("hasRole('DRIVER')")
    ResponseEntity<LocationSampleResponse> ingestLocation(
            @PathVariable UUID tripId, @Valid @RequestBody LocationIngestionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(vehicleLocationService.recordLocation(tripId, request));
    }

    @GetMapping("/latest")
    @PreAuthorize("hasRole('DISPATCHER')")
    ResponseEntity<LocationSampleResponse> getLatestLocation(@PathVariable UUID tripId) {
        return ResponseEntity.ok(vehicleLocationService.getLatestLocation(tripId));
    }
}
