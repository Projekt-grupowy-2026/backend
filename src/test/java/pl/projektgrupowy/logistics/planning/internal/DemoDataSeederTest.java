package pl.projektgrupowy.logistics.planning.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.access.ParticipantResolver;
import pl.projektgrupowy.logistics.access.ParticipantRole;

@ExtendWith(MockitoExtension.class)
class DemoDataSeederTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-10T08:15:42Z"), ZoneOffset.UTC);

    @Mock
    private ParticipantResolver participantResolver;

    @Mock
    private RoutePlanRepository routePlanRepository;

    @Mock
    private RoutePlanService routePlanService;

    @Mock
    private RouteAssignmentService routeAssignmentService;

    private DemoDataSeeder seeder;

    @BeforeEach
    void setUp() {
        seeder = new DemoDataSeeder(
                participantResolver, routePlanRepository, routePlanService, routeAssignmentService, FIXED_CLOCK);
    }

    @Test
    void shouldSeedBothScenariosAndAssignDrivers_whenDemoRoutesDoNotExist() {
        // given
        ParticipantId dispatcherId = new ParticipantId(UUID.fromString("11111111-1111-4111-8111-111111111111"));
        ParticipantId driver1Id = new ParticipantId(UUID.fromString("22222222-2222-4222-8222-222222222222"));
        ParticipantId driver2Id = new ParticipantId(UUID.fromString("33333333-3333-4333-8333-333333333333"));
        UUID routeAId = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");
        UUID routeBId = UUID.fromString("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb");

        when(participantResolver.resolveOrCreate(
                        DemoDataSeeder.DEMO_DISPATCHER_SUBJECT, "Anna Kowalska", ParticipantRole.DISPATCHER))
                .thenReturn(dispatcherId);
        when(participantResolver.resolveOrCreate(
                        DemoDataSeeder.DEMO_DRIVER_1_SUBJECT, "Jan Nowak", ParticipantRole.DRIVER))
                .thenReturn(driver1Id);
        when(participantResolver.resolveOrCreate(
                        DemoDataSeeder.DEMO_DRIVER_2_SUBJECT, "Piotr Zielinski", ParticipantRole.DRIVER))
                .thenReturn(driver2Id);
        when(routePlanRepository.existsByName(DemoDataSeeder.SCENARIO_A_NAME)).thenReturn(false);
        when(routePlanRepository.existsByName(DemoDataSeeder.SCENARIO_B_NAME)).thenReturn(false);
        when(routePlanService.createForParticipant(any(RoutePlanRequest.class), eq(dispatcherId)))
                .thenAnswer(inv -> {
                    RoutePlanRequest req = inv.getArgument(0);
                    UUID id = DemoDataSeeder.SCENARIO_A_NAME.equals(req.name()) ? routeAId : routeBId;
                    return stubResponse(id, req);
                });

        // when
        seeder.run(new DefaultApplicationArguments());

        // then
        ArgumentCaptor<RoutePlanRequest> requestCaptor = ArgumentCaptor.forClass(RoutePlanRequest.class);
        verify(routePlanService, org.mockito.Mockito.times(2))
                .createForParticipant(requestCaptor.capture(), eq(dispatcherId));
        List<RoutePlanRequest> capturedRequests = requestCaptor.getAllValues();

        RoutePlanRequest scenarioA = capturedRequests.get(0);
        assertThat(scenarioA.name()).isEqualTo(DemoDataSeeder.SCENARIO_A_NAME);
        assertThat(scenarioA.plannedStartAt()).isEqualTo(Instant.parse("2026-12-10T08:30:00Z"));
        assertThat(scenarioA.points())
                .extracting(
                        RoutePointInput::pointType,
                        RoutePointInput::name,
                        RoutePointInput::stopType,
                        RoutePointInput::plannedDurationSeconds)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(RoutePointType.START, "Port Gdansk (A)", null, null),
                        org.assertj.core.groups.Tuple.tuple(
                                RoutePointType.STOP, "Warehouse B", StopType.UNLOADING, 1800),
                        org.assertj.core.groups.Tuple.tuple(
                                RoutePointType.STOP, "Warehouse C", StopType.UNLOADING, 1200),
                        org.assertj.core.groups.Tuple.tuple(RoutePointType.END, "Port Gdansk (A)", null, null));

        RoutePlanRequest scenarioB = capturedRequests.get(1);
        assertThat(scenarioB.name()).isEqualTo(DemoDataSeeder.SCENARIO_B_NAME);
        assertThat(scenarioB.plannedStartAt()).isEqualTo(Instant.parse("2026-12-10T08:45:00Z"));
        assertThat(scenarioB.points())
                .extracting(
                        RoutePointInput::pointType,
                        RoutePointInput::name,
                        RoutePointInput::stopType,
                        RoutePointInput::plannedDurationSeconds)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(RoutePointType.START, "Gdansk Glowny", null, null),
                        org.assertj.core.groups.Tuple.tuple(RoutePointType.STOP, "Sopot Centrum", StopType.OTHER, 300),
                        org.assertj.core.groups.Tuple.tuple(RoutePointType.STOP, "Gdynia Redlowo", StopType.OTHER, 180),
                        org.assertj.core.groups.Tuple.tuple(RoutePointType.END, "Gdynia Glowna", null, null));

        verify(routeAssignmentService).assignDriver(routeAId, new AssignDriverRequest(driver1Id.value()));
        verify(routeAssignmentService).assignDriver(routeBId, new AssignDriverRequest(driver2Id.value()));
    }

    @Test
    void shouldSkipCreatingAndAssigningRoutes_whenDemoRoutesAlreadyExist() {
        // given
        when(participantResolver.resolveOrCreate(
                        DemoDataSeeder.DEMO_DISPATCHER_SUBJECT, "Anna Kowalska", ParticipantRole.DISPATCHER))
                .thenReturn(new ParticipantId(UUID.randomUUID()));
        when(participantResolver.resolveOrCreate(
                        DemoDataSeeder.DEMO_DRIVER_1_SUBJECT, "Jan Nowak", ParticipantRole.DRIVER))
                .thenReturn(new ParticipantId(UUID.randomUUID()));
        when(participantResolver.resolveOrCreate(
                        DemoDataSeeder.DEMO_DRIVER_2_SUBJECT, "Piotr Zielinski", ParticipantRole.DRIVER))
                .thenReturn(new ParticipantId(UUID.randomUUID()));
        when(routePlanRepository.existsByName(DemoDataSeeder.SCENARIO_A_NAME)).thenReturn(true);
        when(routePlanRepository.existsByName(DemoDataSeeder.SCENARIO_B_NAME)).thenReturn(true);

        // when
        seeder.run(new DefaultApplicationArguments());

        // then
        verifyNoInteractions(routePlanService, routeAssignmentService);
    }

    private static RoutePlanResponse stubResponse(UUID id, RoutePlanRequest req) {
        return new RoutePlanResponse(
                id,
                req.name(),
                RoutePlanStatus.DRAFT,
                req.plannedStartAt(),
                req.points().getFirst().name(),
                req.points().getLast().name(),
                req.plannedStartAt().plusSeconds(3600),
                Instant.parse("2026-12-10T08:15:42Z"),
                Instant.parse("2026-12-10T08:15:42Z"),
                List.of(),
                null);
    }
}
