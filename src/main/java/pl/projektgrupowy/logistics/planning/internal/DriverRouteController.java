package pl.projektgrupowy.logistics.planning.internal;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/driver/routes")
@PreAuthorize("denyAll()")
class DriverRouteController {

    private final RouteAssignmentService routeAssignmentService;

    DriverRouteController(RouteAssignmentService routeAssignmentService) {
        this.routeAssignmentService = routeAssignmentService;
    }

    @GetMapping
    @PreAuthorize("hasRole('DRIVER')")
    DriverAssignedRoutesResponse listMyAssignedRoutes() {
        return routeAssignmentService.listForCurrentDriver();
    }
}
