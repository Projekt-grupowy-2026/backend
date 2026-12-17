package pl.projektgrupowy.logistics.planning.internal;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/routes/{routeId}/assignments")
@PreAuthorize("denyAll()")
class RouteAssignmentController {

    private final RouteAssignmentService routeAssignmentService;

    RouteAssignmentController(RouteAssignmentService routeAssignmentService) {
        this.routeAssignmentService = routeAssignmentService;
    }

    @PostMapping
    @PreAuthorize("hasRole('DISPATCHER')")
    ResponseEntity<RouteAssignmentResponse> assignDriver(
            @PathVariable UUID routeId, @Valid @RequestBody AssignDriverRequest request) {
        RouteAssignmentResponse assigned = routeAssignmentService.assignDriver(routeId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(assigned);
    }
}
