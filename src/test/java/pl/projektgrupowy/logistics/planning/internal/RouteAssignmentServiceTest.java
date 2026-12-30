package pl.projektgrupowy.logistics.planning.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import pl.projektgrupowy.logistics.access.AuthenticatedParticipant;
import pl.projektgrupowy.logistics.access.CurrentParticipant;
import pl.projektgrupowy.logistics.access.ParticipantDirectory;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.access.ParticipantRole;
import pl.projektgrupowy.logistics.planning.AssignedTripLookup;
import pl.projektgrupowy.logistics.planning.AssignedTripSummary;
import pl.projektgrupowy.logistics.planning.RouteAssigned;
import pl.projektgrupowy.logistics.planning.RouteId;

@ExtendWith(MockitoExtension.class)
class RouteAssignmentServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-10T08:15:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

    @Mock
    private RoutePlanRepository routePlanRepository;

    @Mock
    private RouteStepRepository routeStepRepository;

    @Mock
    private RouteStopRepository routeStopRepository;

    @Mock
    private RouteAssignmentRepository routeAssignmentRepository;

    @Mock
    private CurrentParticipant currentParticipant;

    @Mock
    private ParticipantDirectory participantDirectory;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Mock
    private AssignedTripLookup assignedTripLookup;

    private RouteAssignmentService service;

    @BeforeEach
    void setUp() {
        service = new RouteAssignmentService(
                routePlanRepository,
                routeStepRepository,
                routeStopRepository,
                routeAssignmentRepository,
                currentParticipant,
                participantDirectory,
                eventPublisher,
                Optional.of(assignedTripLookup),
                FIXED_CLOCK);
    }

    @Test
    void shouldAssignDriverAndTransitionPlanToAssigned_whenDraftPlanAndDriverExist() {
        // given
        UUID routeId = UUID.randomUUID();
        UUID driverId = UUID.randomUUID();
        UUID tripId = UUID.randomUUID();
        RoutePlanEntity draftPlan = routePlan(routeId, RoutePlanStatus.DRAFT);

        when(routePlanRepository.findByIdForUpdate(routeId)).thenReturn(Optional.of(draftPlan));
        when(routeAssignmentRepository.existsByRoutePlanIdAndRevokedAtIsNull(routeId))
                .thenReturn(false);
        when(participantDirectory.existsDriverById(new ParticipantId(driverId))).thenReturn(true);
        when(routePlanRepository.save(any(RoutePlanEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(routeAssignmentRepository.save(any(RouteAssignmentEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(assignedTripLookup.findTripIdByAssignmentId(any(UUID.class))).thenReturn(Optional.of(tripId));

        // when
        RouteAssignmentResponse response = service.assignDriver(routeId, new AssignDriverRequest(driverId));

        // then
        assertThat(response.id()).isNotNull();
        assertThat(response.routeId()).isEqualTo(routeId);
        assertThat(response.driverParticipantId()).isEqualTo(driverId);
        assertThat(response.tripId()).isEqualTo(tripId);
        assertThat(response.assignedAt()).isEqualTo(FIXED_NOW);
        assertThat(draftPlan.getStatus()).isEqualTo(RoutePlanStatus.ASSIGNED);
        assertThat(draftPlan.getUpdatedAt()).isEqualTo(FIXED_NOW);

        ArgumentCaptor<RouteAssigned> eventCaptor = ArgumentCaptor.forClass(RouteAssigned.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue())
                .isEqualTo(
                        new RouteAssigned(response.id(), new RouteId(routeId), new ParticipantId(driverId), FIXED_NOW));
    }

    @Test
    void shouldThrowNotFound_whenAssigningUnknownRoutePlan() {
        // given
        UUID routeId = UUID.randomUUID();
        when(routePlanRepository.findByIdForUpdate(routeId)).thenReturn(Optional.empty());

        // when & then
        assertThatThrownBy(() -> service.assignDriver(routeId, new AssignDriverRequest(UUID.randomUUID())))
                .isInstanceOf(RoutePlanNotFoundException.class);
    }

    @Test
    void shouldThrowConflict_whenRoutePlanIsAlreadyAssigned() {
        // given
        UUID routeId = UUID.randomUUID();
        RoutePlanEntity assignedPlan = routePlan(routeId, RoutePlanStatus.ASSIGNED);
        when(routePlanRepository.findByIdForUpdate(routeId)).thenReturn(Optional.of(assignedPlan));

        // when & then
        assertThatThrownBy(() -> service.assignDriver(routeId, new AssignDriverRequest(UUID.randomUUID())))
                .isInstanceOf(RoutePlanConflictException.class);
    }

    @Test
    void shouldThrowConflict_whenActiveAssignmentAlreadyExistsForDraftRoutePlan() {
        // given
        UUID routeId = UUID.randomUUID();
        RoutePlanEntity draftPlan = routePlan(routeId, RoutePlanStatus.DRAFT);
        when(routePlanRepository.findByIdForUpdate(routeId)).thenReturn(Optional.of(draftPlan));
        when(routeAssignmentRepository.existsByRoutePlanIdAndRevokedAtIsNull(routeId))
                .thenReturn(true);

        // when & then
        assertThatThrownBy(() -> service.assignDriver(routeId, new AssignDriverRequest(UUID.randomUUID())))
                .isInstanceOf(RoutePlanConflictException.class);
    }

    @Test
    void shouldThrowDriverNotFound_whenDriverParticipantDoesNotExist() {
        // given
        UUID routeId = UUID.randomUUID();
        UUID unknownDriverId = UUID.randomUUID();
        RoutePlanEntity draftPlan = routePlan(routeId, RoutePlanStatus.DRAFT);

        when(routePlanRepository.findByIdForUpdate(routeId)).thenReturn(Optional.of(draftPlan));
        when(routeAssignmentRepository.existsByRoutePlanIdAndRevokedAtIsNull(routeId))
                .thenReturn(false);
        when(participantDirectory.existsDriverById(new ParticipantId(unknownDriverId)))
                .thenReturn(false);

        // when & then
        assertThatThrownBy(() -> service.assignDriver(routeId, new AssignDriverRequest(unknownDriverId)))
                .isInstanceOf(DriverNotFoundException.class);
    }

    @Test
    void shouldReturnEmptyList_whenAuthenticatedDriverHasNoParticipantRecord() {
        // given
        when(currentParticipant.get())
                .thenReturn(new AuthenticatedParticipant("driver-new", Set.of(ParticipantRole.DRIVER)));
        when(participantDirectory.findIdByKeycloakSubject("driver-new")).thenReturn(Optional.empty());

        // when
        DriverAssignedRoutesResponse response = service.listForCurrentDriver();

        // then
        assertThat(response.items()).isEmpty();
    }

    @Test
    void shouldReturnDriverAssignedRoutesWithOrderedStops_whenDriverHasActiveAssignments() {
        // given
        UUID driverId = UUID.randomUUID();
        UUID routeId = UUID.randomUUID();
        UUID assignmentId = UUID.randomUUID();
        UUID tripId = UUID.randomUUID();
        UUID stopStepId = UUID.randomUUID();

        RoutePlanEntity plan = routePlan(routeId, RoutePlanStatus.ASSIGNED);
        RouteAssignmentEntity assignment = new RouteAssignmentEntity(assignmentId, routeId, driverId, FIXED_NOW, null);
        RouteStepEntity segmentStep = new RouteStepEntity(UUID.randomUUID(), routeId, 1, RouteStepType.SEGMENT);
        RouteStepEntity stopStep = new RouteStepEntity(stopStepId, routeId, 2, RouteStepType.STOP);
        RouteStopEntity stop = new RouteStopEntity(
                stopStepId,
                "Lodz warehouse",
                RouteGeometry.createPoint(51.7592, 19.455),
                StopType.UNLOADING,
                Instant.parse("2026-12-10T10:00:00Z"),
                1800);

        when(currentParticipant.get())
                .thenReturn(new AuthenticatedParticipant("driver-1", Set.of(ParticipantRole.DRIVER)));
        when(participantDirectory.findIdByKeycloakSubject("driver-1"))
                .thenReturn(Optional.of(new ParticipantId(driverId)));
        when(routeAssignmentRepository.findByDriverParticipantIdAndRevokedAtIsNullOrderByAssignedAtDescIdDesc(driverId))
                .thenReturn(List.of(assignment));
        when(routePlanRepository.findAllById(List.of(routeId))).thenReturn(List.of(plan));
        when(routeStepRepository.findByRoutePlanIdInOrderByRoutePlanIdAscSequenceNoAsc(List.of(routeId)))
                .thenReturn(List.of(segmentStep, stopStep));
        when(routeStopRepository.findByStepIdIn(List.of(stopStepId))).thenReturn(List.of(stop));
        when(assignedTripLookup.findTripsByAssignmentIds(List.of(assignmentId)))
                .thenReturn(Map.of(assignmentId, new AssignedTripSummary(tripId, "PLANNED")));

        // when
        DriverAssignedRoutesResponse response = service.listForCurrentDriver();

        // then
        assertThat(response.items()).hasSize(1);
        DriverAssignedRouteItem item = response.items().getFirst();
        assertThat(item.assignmentId()).isEqualTo(assignmentId);
        assertThat(item.tripId()).isEqualTo(tripId);
        assertThat(item.tripStatus()).isEqualTo("PLANNED");
        assertThat(item.route().id()).isEqualTo(routeId);
        assertThat(item.route().status()).isEqualTo(RoutePlanStatus.ASSIGNED);
        assertThat(item.route().points())
                .extracting(RoutePointResponse::sequence, RoutePointResponse::pointType, RoutePointResponse::name)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(1, RoutePointType.START, "Gdansk depot"),
                        org.assertj.core.groups.Tuple.tuple(2, RoutePointType.STOP, "Lodz warehouse"),
                        org.assertj.core.groups.Tuple.tuple(3, RoutePointType.END, "Warsaw warehouse"));
    }

    @Test
    void shouldReturnNullTripIdAndTripStatus_whenNoTripSummaryExistsForAssignment() {
        // given
        UUID driverId = UUID.randomUUID();
        UUID routeId = UUID.randomUUID();
        UUID assignmentId = UUID.randomUUID();
        RoutePlanEntity plan = routePlan(routeId, RoutePlanStatus.ASSIGNED);
        RouteAssignmentEntity assignment = new RouteAssignmentEntity(assignmentId, routeId, driverId, FIXED_NOW, null);

        when(currentParticipant.get())
                .thenReturn(new AuthenticatedParticipant("driver-1", Set.of(ParticipantRole.DRIVER)));
        when(participantDirectory.findIdByKeycloakSubject("driver-1"))
                .thenReturn(Optional.of(new ParticipantId(driverId)));
        when(routeAssignmentRepository.findByDriverParticipantIdAndRevokedAtIsNullOrderByAssignedAtDescIdDesc(driverId))
                .thenReturn(List.of(assignment));
        when(routePlanRepository.findAllById(List.of(routeId))).thenReturn(List.of(plan));
        when(routeStepRepository.findByRoutePlanIdInOrderByRoutePlanIdAscSequenceNoAsc(List.of(routeId)))
                .thenReturn(List.of());
        when(assignedTripLookup.findTripsByAssignmentIds(List.of(assignmentId))).thenReturn(Map.of());

        // when
        DriverAssignedRoutesResponse response = service.listForCurrentDriver();

        // then
        assertThat(response.items()).hasSize(1);
        DriverAssignedRouteItem item = response.items().getFirst();
        assertThat(item.assignmentId()).isEqualTo(assignmentId);
        assertThat(item.tripId()).isNull();
        assertThat(item.tripStatus()).isNull();
    }

    private static RoutePlanEntity routePlan(UUID id, RoutePlanStatus status) {
        return new RoutePlanEntity(
                id,
                "Gdansk-Warsaw delivery",
                status,
                Instant.parse("2026-12-10T08:30:00Z"),
                "Gdansk depot",
                RouteGeometry.createPoint(54.352, 18.6466),
                Instant.parse("2026-12-10T14:00:00Z"),
                "Warsaw warehouse",
                RouteGeometry.createPoint(52.2297, 21.0122),
                UUID.randomUUID(),
                Instant.parse("2026-12-10T08:00:00Z"),
                Instant.parse("2026-12-10T08:00:00Z"));
    }
}
