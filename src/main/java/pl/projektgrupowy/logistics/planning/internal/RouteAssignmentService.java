package pl.projektgrupowy.logistics.planning.internal;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.projektgrupowy.logistics.access.CurrentParticipant;
import pl.projektgrupowy.logistics.access.ParticipantDirectory;
import pl.projektgrupowy.logistics.access.ParticipantId;

@Service
class RouteAssignmentService {

    private final RoutePlanRepository routePlanRepository;
    private final RouteStepRepository routeStepRepository;
    private final RouteStopRepository routeStopRepository;
    private final RouteAssignmentRepository routeAssignmentRepository;
    private final CurrentParticipant currentParticipant;
    private final ParticipantDirectory participantDirectory;
    private final Clock clock;

    RouteAssignmentService(
            RoutePlanRepository routePlanRepository,
            RouteStepRepository routeStepRepository,
            RouteStopRepository routeStopRepository,
            RouteAssignmentRepository routeAssignmentRepository,
            CurrentParticipant currentParticipant,
            ParticipantDirectory participantDirectory,
            Clock clock) {
        this.routePlanRepository = routePlanRepository;
        this.routeStepRepository = routeStepRepository;
        this.routeStopRepository = routeStopRepository;
        this.routeAssignmentRepository = routeAssignmentRepository;
        this.currentParticipant = currentParticipant;
        this.participantDirectory = participantDirectory;
        this.clock = clock;
    }

    @Transactional
    RouteAssignmentResponse assignDriver(UUID routeId, AssignDriverRequest request) {
        RoutePlanEntity routePlan = routePlanRepository
                .findByIdForUpdate(routeId)
                .orElseThrow(() -> new RoutePlanNotFoundException(routeId));

        if (routePlan.getStatus() != RoutePlanStatus.DRAFT
                || routeAssignmentRepository.existsByRoutePlanIdAndRevokedAtIsNull(routeId)) {
            throw new RoutePlanConflictException("Route plan already has an active assignment: " + routeId);
        }

        UUID driverParticipantId = request.driverParticipantId();
        if (!participantDirectory.existsDriverById(new ParticipantId(driverParticipantId))) {
            throw new DriverNotFoundException(driverParticipantId);
        }

        Instant now = clock.instant();
        routePlan.markAssigned(now);
        routePlanRepository.save(routePlan);

        RouteAssignmentEntity assignment =
                new RouteAssignmentEntity(UUID.randomUUID(), routeId, driverParticipantId, now, null);
        routeAssignmentRepository.save(assignment);

        // TODO(#12): populate tripId once tracking creates planned trip executions on assignment.
        return new RouteAssignmentResponse(assignment.getId(), routeId, driverParticipantId, null, now);
    }

    @Transactional(readOnly = true)
    DriverAssignedRoutesResponse listForCurrentDriver() {
        var caller = currentParticipant.get();
        Optional<ParticipantId> driverId = participantDirectory.findIdByKeycloakSubject(caller.subject());
        if (driverId.isEmpty()) {
            return new DriverAssignedRoutesResponse(List.of());
        }

        List<RouteAssignmentEntity> assignments =
                routeAssignmentRepository.findByDriverParticipantIdAndRevokedAtIsNullOrderByAssignedAtDescIdDesc(
                        driverId.get().value());
        if (assignments.isEmpty()) {
            return new DriverAssignedRoutesResponse(List.of());
        }

        List<UUID> routePlanIds = assignments.stream()
                .map(RouteAssignmentEntity::getRoutePlanId)
                .distinct()
                .toList();
        Map<UUID, RoutePlanEntity> plansById = routePlanRepository.findAllById(routePlanIds).stream()
                .collect(Collectors.toMap(RoutePlanEntity::getId, Function.identity()));
        Map<UUID, List<RouteStopEntity>> orderedStopsByPlanId = RoutePlanResponseMapper.loadOrderedStopsByPlanId(
                routePlanIds, routeStepRepository, routeStopRepository);

        List<DriverAssignedRouteItem> items = new ArrayList<>(assignments.size());
        for (RouteAssignmentEntity assignment : assignments) {
            RoutePlanEntity plan = plansById.get(assignment.getRoutePlanId());
            if (plan != null) {
                RoutePlanResponse routeResponse = RoutePlanResponseMapper.toResponse(
                        plan, orderedStopsByPlanId.getOrDefault(plan.getId(), List.of()));
                // TODO(#12): populate tripId once tracking creates planned trip executions on assignment.
                items.add(new DriverAssignedRouteItem(null, assignment.getId(), routeResponse));
            }
        }
        return new DriverAssignedRoutesResponse(List.copyOf(items));
    }
}
