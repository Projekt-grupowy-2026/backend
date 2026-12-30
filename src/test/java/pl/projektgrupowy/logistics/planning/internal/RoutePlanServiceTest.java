package pl.projektgrupowy.logistics.planning.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pl.projektgrupowy.logistics.access.AuthenticatedParticipant;
import pl.projektgrupowy.logistics.access.CurrentParticipant;
import pl.projektgrupowy.logistics.access.ParticipantDirectory;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.access.ParticipantResolver;
import pl.projektgrupowy.logistics.access.ParticipantRole;

@ExtendWith(MockitoExtension.class)
class RoutePlanServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-10T08:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

    @Mock
    private RoutePlanRepository routePlanRepository;

    @Mock
    private RouteStepRepository routeStepRepository;

    @Mock
    private RouteSegmentRepository routeSegmentRepository;

    @Mock
    private RouteStopRepository routeStopRepository;

    @Mock
    private RouteAssignmentRepository routeAssignmentRepository;

    @Mock
    private CurrentParticipant currentParticipant;

    @Mock
    private ParticipantResolver participantResolver;

    @Mock
    private ParticipantDirectory participantDirectory;

    private RoutePlanService service;

    @BeforeEach
    void setUp() {
        service = createService(RoutePlanningProperties.defaults());
    }

    private RoutePlanService createService(RoutePlanningProperties properties) {
        return new RoutePlanService(
                routePlanRepository,
                routeStepRepository,
                routeSegmentRepository,
                routeStopRepository,
                routeAssignmentRepository,
                currentParticipant,
                participantResolver,
                participantDirectory,
                properties,
                FIXED_CLOCK);
    }

    @Test
    void shouldCreateDraftRoutePlanWithClockTimestamps_whenRequestIsValid() {
        // given
        var participantId = new ParticipantId(UUID.randomUUID());
        when(currentParticipant.get())
                .thenReturn(new AuthenticatedParticipant(
                        "dispatcher-sub", "Anna Nowak", Set.of(ParticipantRole.DISPATCHER)));
        when(participantResolver.resolveOrCreate("dispatcher-sub", "Anna Nowak", ParticipantRole.DISPATCHER))
                .thenReturn(participantId);
        when(routePlanRepository.save(any(RoutePlanEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        var request = new RoutePlanRequest(
                "Gdansk-Warsaw delivery",
                List.of(
                        new RoutePointInput(
                                RoutePointType.START, "Gdansk depot", new GeoPointDto(54.352, 18.6466), null, null),
                        new RoutePointInput(
                                RoutePointType.STOP,
                                "Lodz warehouse",
                                new GeoPointDto(51.7592, 19.455),
                                StopType.UNLOADING,
                                1800),
                        new RoutePointInput(
                                RoutePointType.END, "Warsaw warehouse", new GeoPointDto(52.2297, 21.0122), null, null)),
                Instant.parse("2026-12-10T08:30:00Z"));

        // when
        var response = service.create(request);

        // then
        assertThat(response.id()).isNotNull();
        assertThat(response.status()).isEqualTo(RoutePlanStatus.DRAFT);
        assertThat(response.createdAt()).isEqualTo(FIXED_NOW);
        assertThat(response.updatedAt()).isEqualTo(FIXED_NOW);
        assertThat(response.plannedEndAt()).isAfter(request.plannedStartAt());
        assertThat(response.points()).hasSize(3);
        assertThat(response.points())
                .extracting(RoutePointResponse::sequence, RoutePointResponse::pointType, RoutePointResponse::name)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(1, RoutePointType.START, "Gdansk depot"),
                        org.assertj.core.groups.Tuple.tuple(2, RoutePointType.STOP, "Lodz warehouse"),
                        org.assertj.core.groups.Tuple.tuple(3, RoutePointType.END, "Warsaw warehouse"));
    }

    @Test
    void shouldHalveEstimatedTravelDuration_whenConfiguredSpeedIsHundredKmh() {
        // given
        var participantId = new ParticipantId(UUID.randomUUID());
        when(currentParticipant.get())
                .thenReturn(new AuthenticatedParticipant(
                        "dispatcher-sub", "Anna Nowak", Set.of(ParticipantRole.DISPATCHER)));
        when(participantResolver.resolveOrCreate("dispatcher-sub", "Anna Nowak", ParticipantRole.DISPATCHER))
                .thenReturn(participantId);
        when(routePlanRepository.save(any(RoutePlanEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        Instant plannedStart = Instant.parse("2026-12-10T08:30:00Z");
        var request = new RoutePlanRequest(
                "Direct route",
                List.of(
                        new RoutePointInput(
                                RoutePointType.START, "Gdansk depot", new GeoPointDto(54.352, 18.6466), null, null),
                        new RoutePointInput(
                                RoutePointType.END, "Warsaw warehouse", new GeoPointDto(52.2297, 21.0122), null, null)),
                plannedStart);
        RoutePlanService fasterService = createService(new RoutePlanningProperties(100.0));

        // when
        var defaultSpeedResponse = service.create(request);
        var fasterSpeedResponse = fasterService.create(request);

        // then
        long defaultDuration = java.time.Duration.between(plannedStart, defaultSpeedResponse.plannedEndAt())
                .getSeconds();
        long fasterDuration = java.time.Duration.between(plannedStart, fasterSpeedResponse.plannedEndAt())
                .getSeconds();
        var distance = RouteGeometry.haversineDistanceMeters(
                new GeoPointDto(54.352, 18.6466), new GeoPointDto(52.2297, 21.0122));
        assertThat(defaultDuration).isEqualTo(RouteGeometry.estimateDurationSeconds(distance, 50.0));
        assertThat(fasterDuration).isEqualTo(RouteGeometry.estimateDurationSeconds(distance, 100.0));
        assertThat(fasterDuration).isCloseTo(defaultDuration / 2L, within(1L));
    }

    @Test
    void shouldThrowConflict_whenUpdatingAssignedRoutePlan() {
        // given
        UUID routeId = UUID.randomUUID();
        var assignedPlan = new RoutePlanEntity(
                routeId,
                "Assigned",
                RoutePlanStatus.ASSIGNED,
                null,
                "Start",
                RouteGeometry.createPoint(54.352, 18.6466),
                null,
                "End",
                RouteGeometry.createPoint(52.2297, 21.0122),
                UUID.randomUUID(),
                FIXED_NOW,
                FIXED_NOW);
        when(routePlanRepository.findByIdForUpdate(routeId)).thenReturn(Optional.of(assignedPlan));

        var request = new RoutePlanRequest(
                "Updated",
                List.of(
                        new RoutePointInput(
                                RoutePointType.START, "Start", new GeoPointDto(54.352, 18.6466), null, null),
                        new RoutePointInput(RoutePointType.END, "End", new GeoPointDto(52.2297, 21.0122), null, null)),
                null);

        // when & then
        assertThatThrownBy(() -> service.update(routeId, request)).isInstanceOf(RoutePlanConflictException.class);
    }

    @Test
    void shouldThrowConflict_whenDeletingRoutePlanWithAssignment() {
        // given
        UUID routeId = UUID.randomUUID();
        var draftPlan = new RoutePlanEntity(
                routeId,
                "With assignment",
                RoutePlanStatus.DRAFT,
                null,
                "Start",
                RouteGeometry.createPoint(54.352, 18.6466),
                null,
                "End",
                RouteGeometry.createPoint(52.2297, 21.0122),
                UUID.randomUUID(),
                FIXED_NOW,
                FIXED_NOW);
        when(routePlanRepository.findByIdForUpdate(routeId)).thenReturn(Optional.of(draftPlan));
        when(routeAssignmentRepository.existsByRoutePlanId(routeId)).thenReturn(true);

        // when & then
        assertThatThrownBy(() -> service.delete(routeId)).isInstanceOf(RoutePlanConflictException.class);
    }

    @Test
    void shouldThrowNotFound_whenFetchingUnknownRoutePlan() {
        // given
        UUID routeId = UUID.randomUUID();
        when(routePlanRepository.findById(routeId)).thenReturn(Optional.empty());

        // when & then
        assertThatThrownBy(() -> service.getById(routeId)).isInstanceOf(RoutePlanNotFoundException.class);
    }
}
