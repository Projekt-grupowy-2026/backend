package pl.projektgrupowy.logistics.planning.internal;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.projektgrupowy.logistics.access.CurrentParticipant;
import pl.projektgrupowy.logistics.access.ParticipantDirectory;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.access.ParticipantResolver;
import pl.projektgrupowy.logistics.access.ParticipantRole;
import pl.projektgrupowy.logistics.planning.internal.RoutePlanValidator.PlannedSegment;
import pl.projektgrupowy.logistics.planning.internal.RoutePlanValidator.PlannedStop;
import pl.projektgrupowy.logistics.planning.internal.RoutePlanValidator.ValidatedRoutePlan;

@Service
class RoutePlanService {

    private static final Sort DEFAULT_LIST_SORT = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final RoutePlanRepository routePlanRepository;
    private final RouteStepRepository routeStepRepository;
    private final RouteSegmentRepository routeSegmentRepository;
    private final RouteStopRepository routeStopRepository;
    private final RouteAssignmentRepository routeAssignmentRepository;
    private final CurrentParticipant currentParticipant;
    private final ParticipantResolver participantResolver;
    private final ParticipantDirectory participantDirectory;
    private final RoutePlanningProperties routePlanningProperties;
    private final Clock clock;

    RoutePlanService(
            RoutePlanRepository routePlanRepository,
            RouteStepRepository routeStepRepository,
            RouteSegmentRepository routeSegmentRepository,
            RouteStopRepository routeStopRepository,
            RouteAssignmentRepository routeAssignmentRepository,
            CurrentParticipant currentParticipant,
            ParticipantResolver participantResolver,
            ParticipantDirectory participantDirectory,
            RoutePlanningProperties routePlanningProperties,
            Clock clock) {
        this.routePlanRepository = routePlanRepository;
        this.routeStepRepository = routeStepRepository;
        this.routeSegmentRepository = routeSegmentRepository;
        this.routeStopRepository = routeStopRepository;
        this.routeAssignmentRepository = routeAssignmentRepository;
        this.currentParticipant = currentParticipant;
        this.participantResolver = participantResolver;
        this.participantDirectory = participantDirectory;
        this.routePlanningProperties = routePlanningProperties;
        this.clock = clock;
    }

    @Transactional
    RoutePlanResponse create(RoutePlanRequest request) {
        ValidatedRoutePlan validated =
                RoutePlanValidator.validateAndBuild(request, routePlanningProperties.defaultAverageSpeedKmh());

        var caller = currentParticipant.get();
        ParticipantId participantId =
                participantResolver.resolveOrCreate(caller.subject(), caller.displayName(), ParticipantRole.DISPATCHER);

        return createValidated(validated, participantId);
    }

    @Transactional
    RoutePlanResponse createForParticipant(RoutePlanRequest request, ParticipantId createdByParticipantId) {
        ValidatedRoutePlan validated =
                RoutePlanValidator.validateAndBuild(request, routePlanningProperties.defaultAverageSpeedKmh());
        return createValidated(validated, createdByParticipantId);
    }

    private RoutePlanResponse createValidated(ValidatedRoutePlan validated, ParticipantId participantId) {
        Instant now = clock.instant();
        UUID routePlanId = UUID.randomUUID();

        RoutePlanEntity entity = new RoutePlanEntity(
                routePlanId,
                validated.name(),
                RoutePlanStatus.DRAFT,
                validated.plannedStartAt(),
                validated.startPointName(),
                validated.startPoint(),
                validated.plannedEndAt(),
                validated.endPointName(),
                validated.endPoint(),
                participantId.value(),
                now,
                now);
        routePlanRepository.save(entity);

        List<RouteStopEntity> persistedStops = persistSteps(routePlanId, validated);
        return RoutePlanResponseMapper.toResponse(entity, persistedStops, null);
    }

    @Transactional(readOnly = true)
    RoutePlanPageResponse list(int page, int size) {
        var pageable = PageRequest.of(page, size, DEFAULT_LIST_SORT);
        var planPage = routePlanRepository.findAll(pageable);
        List<RoutePlanEntity> plans = planPage.getContent();

        if (plans.isEmpty()) {
            return new RoutePlanPageResponse(List.of(), page, size, planPage.getTotalElements());
        }

        List<UUID> planIds = plans.stream().map(RoutePlanEntity::getId).toList();
        Map<UUID, List<RouteStopEntity>> orderedStopsByPlanId =
                RoutePlanResponseMapper.loadOrderedStopsByPlanId(planIds, routeStepRepository, routeStopRepository);

        Map<UUID, RouteDriverResponse> driversByPlanId =
                RoutePlanResponseMapper.loadDriversByPlanId(planIds, routeAssignmentRepository, participantDirectory);

        List<RoutePlanResponse> items = plans.stream()
                .map(plan -> RoutePlanResponseMapper.toResponse(
                        plan,
                        orderedStopsByPlanId.getOrDefault(plan.getId(), List.of()),
                        driversByPlanId.get(plan.getId())))
                .toList();

        return new RoutePlanPageResponse(items, page, size, planPage.getTotalElements());
    }

    @Transactional(readOnly = true)
    RoutePlanResponse getById(UUID routeId) {
        RoutePlanEntity entity =
                routePlanRepository.findById(routeId).orElseThrow(() -> new RoutePlanNotFoundException(routeId));
        return RoutePlanResponseMapper.toResponse(
                entity,
                loadOrderedStops(routeId),
                RoutePlanResponseMapper.loadDriversByPlanId(
                                List.of(routeId), routeAssignmentRepository, participantDirectory)
                        .get(routeId));
    }

    @Transactional
    RoutePlanResponse update(UUID routeId, RoutePlanRequest request) {
        RoutePlanEntity entity = routePlanRepository
                .findByIdForUpdate(routeId)
                .orElseThrow(() -> new RoutePlanNotFoundException(routeId));

        if (entity.getStatus() != RoutePlanStatus.DRAFT
                || routeAssignmentRepository.existsByRoutePlanIdAndRevokedAtIsNull(routeId)) {
            throw new RoutePlanConflictException("Route plan cannot be updated once assigned: " + routeId);
        }

        ValidatedRoutePlan validated =
                RoutePlanValidator.validateAndBuild(request, routePlanningProperties.defaultAverageSpeedKmh());

        routeStepRepository.deleteAllByRoutePlanId(routeId);

        entity.update(
                validated.name(),
                validated.plannedStartAt(),
                validated.startPointName(),
                validated.startPoint(),
                validated.plannedEndAt(),
                validated.endPointName(),
                validated.endPoint(),
                clock.instant());
        routePlanRepository.save(entity);

        List<RouteStopEntity> persistedStops = persistSteps(routeId, validated);
        return RoutePlanResponseMapper.toResponse(entity, persistedStops, null);
    }

    @Transactional
    void delete(UUID routeId) {
        RoutePlanEntity entity = routePlanRepository
                .findByIdForUpdate(routeId)
                .orElseThrow(() -> new RoutePlanNotFoundException(routeId));

        if (entity.getStatus() != RoutePlanStatus.DRAFT || routeAssignmentRepository.existsByRoutePlanId(routeId)) {
            throw new RoutePlanConflictException("Route plan cannot be deleted while it has an assignment: " + routeId);
        }

        routePlanRepository.delete(entity);
    }

    private List<RouteStopEntity> persistSteps(UUID routePlanId, ValidatedRoutePlan validated) {
        List<RouteStepEntity> stepEntities = new ArrayList<>();
        List<RouteSegmentEntity> segmentEntities = new ArrayList<>();
        List<RouteStopEntity> stopEntities = new ArrayList<>();

        for (PlannedSegment segment : validated.segments()) {
            UUID stepId = UUID.randomUUID();
            stepEntities.add(new RouteStepEntity(stepId, routePlanId, segment.sequenceNo(), RouteStepType.SEGMENT));
            segmentEntities.add(new RouteSegmentEntity(
                    stepId,
                    segment.path(),
                    segment.plannedDistanceM(),
                    segment.plannedDurationSeconds(),
                    segment.plannedArrivalAt()));
        }

        for (PlannedStop stop : validated.stops()) {
            UUID stepId = UUID.randomUUID();
            stepEntities.add(new RouteStepEntity(stepId, routePlanId, stop.sequenceNo(), RouteStepType.STOP));
            stopEntities.add(new RouteStopEntity(
                    stepId,
                    stop.name(),
                    stop.location(),
                    stop.stopType(),
                    stop.plannedStartAt(),
                    stop.plannedDurationSeconds()));
        }

        routeStepRepository.saveAll(stepEntities);
        routeStepRepository.flush();

        routeSegmentRepository.saveAll(segmentEntities);
        if (!stopEntities.isEmpty()) {
            routeStopRepository.saveAll(stopEntities);
        }

        return stopEntities;
    }

    private List<RouteStopEntity> loadOrderedStops(UUID routeId) {
        List<RouteStepEntity> steps = routeStepRepository.findByRoutePlanIdOrderBySequenceNoAsc(routeId);
        List<UUID> stopStepIds = steps.stream()
                .filter(s -> s.getStepType() == RouteStepType.STOP)
                .map(RouteStepEntity::getId)
                .toList();
        if (stopStepIds.isEmpty()) {
            return List.of();
        }
        Map<UUID, RouteStopEntity> byId = routeStopRepository.findByStepIdIn(stopStepIds).stream()
                .collect(Collectors.toMap(RouteStopEntity::getStepId, Function.identity()));
        List<RouteStopEntity> ordered = new ArrayList<>(stopStepIds.size());
        for (UUID stepId : stopStepIds) {
            RouteStopEntity stop = byId.get(stepId);
            if (stop != null) {
                ordered.add(stop);
            }
        }
        return ordered;
    }
}
