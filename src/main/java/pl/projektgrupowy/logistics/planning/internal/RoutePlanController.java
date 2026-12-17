package pl.projektgrupowy.logistics.planning.internal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/routes")
@PreAuthorize("denyAll()")
@Validated
class RoutePlanController {

    private final RoutePlanService routePlanService;

    RoutePlanController(RoutePlanService routePlanService) {
        this.routePlanService = routePlanService;
    }

    @GetMapping
    @PreAuthorize("hasRole('DISPATCHER')")
    RoutePlanPageResponse listRoutes(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return routePlanService.list(page, size);
    }

    @PostMapping
    @PreAuthorize("hasRole('DISPATCHER')")
    ResponseEntity<RoutePlanResponse> createRoute(@Valid @RequestBody RoutePlanRequest request) {
        RoutePlanResponse created = routePlanService.create(request);
        return ResponseEntity.created(URI.create("/api/v1/routes/" + created.id()))
                .body(created);
    }

    @GetMapping("/{routeId}")
    @PreAuthorize("hasRole('DISPATCHER')")
    RoutePlanResponse getRoute(@PathVariable UUID routeId) {
        return routePlanService.getById(routeId);
    }

    @PutMapping("/{routeId}")
    @PreAuthorize("hasRole('DISPATCHER')")
    RoutePlanResponse updateRoute(@PathVariable UUID routeId, @Valid @RequestBody RoutePlanRequest request) {
        return routePlanService.update(routeId, request);
    }

    @DeleteMapping("/{routeId}")
    @PreAuthorize("hasRole('DISPATCHER')")
    ResponseEntity<Void> deleteRoute(@PathVariable UUID routeId) {
        routePlanService.delete(routeId);
        return ResponseEntity.noContent().build();
    }
}
