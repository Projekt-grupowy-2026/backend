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
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.projektgrupowy.logistics.access.CurrentParticipant;
import pl.projektgrupowy.logistics.access.ParticipantDirectory;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.planning.AssignedTripLookup;
import pl.projektgrupowy.logistics.planning.AssignedTripSummary;
import pl.projektgrupowy.logistics.planning.RouteAssigned;
import pl.projektgrupowy.logistics.planning.RouteId;

@Service
class RouteAssignmentService {

    private final RoutePlanRepository routePlanRepository;
    private final RouteStepRepository routeStepRepository;
    private final RouteStopRepository routeStopRepository;
    private final RouteAssignmentRepository routeAssignmentRepository;
    private final CurrentParticipant currentParticipant;
    private final ParticipantDirectory participantDirectory;
    private final ApplicationEventPublisher eventPublisher;
    private final Optional<AssignedTripLookup> assignedTripLookup;
    private final Clock clock;

    RouteAssignmentService(
            RoutePlanRepository routePlanRepository,
            RouteStepRepository routeStepRepository,
            RouteStopRepository routeStopRepository,
            RouteAssignmentRepository routeAssignmentRepository,
            CurrentParticipant currentParticipant,
            ParticipantDirectory participantDirectory,
            ApplicationEventPublisher eventPublisher,
            Optional<AssignedTripLookup> assignedTripLookup,
            Clock clock) {
        this.routePlanRepository = routePlanRepository;
        this.routeStepRepository = routeStepRepository;
        this.routeStopRepository = routeStopRepository;
        this.routeAssignmentRepository = routeAssignmentRepository;
        this.currentParticipant = currentParticipant;
        this.participantDirectory = participantDirectory;
        this.eventPublisher = eventPublisher;
        this.assignedTripLookup = assignedTripLookup;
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

        eventPublisher.publishEvent(new RouteAssigned(
                assignment.getId(), new RouteId(routeId), new ParticipantId(driverParticipantId), now));

        UUID tripId = assignedTripLookup
                .flatMap(lookup -> lookup.findTripIdByAssignmentId(assignment.getId()))
                .orElse(null);
        return new RouteAssignmentResponse(assignment.getId(), routeId, driverParticipantId, tripId, now);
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
        List<UUID> assignmentIds =
                assignments.stream().map(RouteAssignmentEntity::getId).toList();
        Map<UUID, RoutePlanEntity> plansById = routePlanRepository.findAllById(routePlanIds).stream()
                .collect(Collectors.toMap(RoutePlanEntity::getId, Function.identity()));
        Map<UUID, List<RouteStopEntity>> orderedStopsByPlanId = RoutePlanResponseMapper.loadOrderedStopsByPlanId(
                routePlanIds, routeStepRepository, routeStopRepository);
        Map<UUID, AssignedTripSummary> tripsByAssignmentId = assignedTripLookup
                .map(lookup -> lookup.findTripsByAssignmentIds(assignmentIds))
                .orElse(Map.of());

        RouteDriverResponse driver = Optional.ofNullable(
                        participantDirectory.findByIds(List.of(driverId.get())).get(driverId.get()))
                .map(RoutePlanResponseMapper::toDriver)
                .orElse(null);

        List<DriverAssignedRouteItem> items = new ArrayList<>(assignments.size());
        for (RouteAssignmentEntity assignment : assignments) {
            RoutePlanEntity plan = plansById.get(assignment.getRoutePlanId());
            if (plan != null) {
                RoutePlanResponse routeResponse = RoutePlanResponseMapper.toResponse(
                        plan, orderedStopsByPlanId.getOrDefault(plan.getId(), List.of()), driver);
                AssignedTripSummary trip = tripsByAssignmentId.get(assignment.getId());
                UUID tripId = trip != null ? trip.tripId() : null;
                String tripStatus = trip != null ? trip.status() : null;
                items.add(new DriverAssignedRouteItem(tripId, assignment.getId(), tripStatus, routeResponse));
            }
        }
        return new DriverAssignedRoutesResponse(List.copyOf(items));
    }
}
