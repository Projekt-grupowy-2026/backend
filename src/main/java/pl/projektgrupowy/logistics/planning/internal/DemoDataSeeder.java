package pl.projektgrupowy.logistics.planning.internal;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.access.ParticipantResolver;
import pl.projektgrupowy.logistics.access.ParticipantRole;

@Component
@Profile("demo")
class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    static final String DEMO_DISPATCHER_SUBJECT = "11111111-1111-4111-8111-000000000001";
    static final String DEMO_DRIVER_1_SUBJECT = "11111111-1111-4111-8111-000000000002";
    static final String DEMO_DRIVER_2_SUBJECT = "11111111-1111-4111-8111-000000000003";

    static final String SCENARIO_A_NAME = "Demo Scenario A: Port A - Warehouse B - Warehouse C - Port A";
    static final String SCENARIO_B_NAME = "Demo Scenario B: Gdansk - Sopot - Gdynia Bus Line";

    private final ParticipantResolver participantResolver;
    private final RoutePlanRepository routePlanRepository;
    private final RoutePlanService routePlanService;
    private final RouteAssignmentService routeAssignmentService;
    private final Clock clock;

    DemoDataSeeder(
            ParticipantResolver participantResolver,
            RoutePlanRepository routePlanRepository,
            RoutePlanService routePlanService,
            RouteAssignmentService routeAssignmentService,
            Clock clock) {
        this.participantResolver = participantResolver;
        this.routePlanRepository = routePlanRepository;
        this.routePlanService = routePlanService;
        this.routeAssignmentService = routeAssignmentService;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        ParticipantId dispatcherId = participantResolver.resolveOrCreate(
                DEMO_DISPATCHER_SUBJECT, "Anna Kowalska", ParticipantRole.DISPATCHER);
        ParticipantId driver1Id =
                participantResolver.resolveOrCreate(DEMO_DRIVER_1_SUBJECT, "Jan Nowak", ParticipantRole.DRIVER);
        ParticipantId driver2Id =
                participantResolver.resolveOrCreate(DEMO_DRIVER_2_SUBJECT, "Piotr Zielinski", ParticipantRole.DRIVER);

        Instant baseTime = clock.instant().truncatedTo(ChronoUnit.MINUTES);
        List<DemoScenario> scenarios = List.of(scenarioA(baseTime, driver1Id), scenarioB(baseTime, driver2Id));

        int seededCount = 0;
        int skippedCount = 0;
        for (DemoScenario scenario : scenarios) {
            if (routePlanRepository.existsByName(scenario.request().name())) {
                skippedCount++;
                continue;
            }
            RoutePlanResponse created = routePlanService.createForParticipant(scenario.request(), dispatcherId);
            routeAssignmentService.assignDriver(
                    created.id(), new AssignDriverRequest(scenario.driverId().value()));
            seededCount++;
        }

        log.info("event=demo_data_seeded seededRoutes={} skippedRoutes={}", seededCount, skippedCount);
    }

    private static DemoScenario scenarioA(Instant baseTime, ParticipantId driverId) {
        RoutePlanRequest request = new RoutePlanRequest(
                SCENARIO_A_NAME,
                List.of(
                        new RoutePointInput(
                                RoutePointType.START, "Port Gdansk (A)", new GeoPointDto(54.3970, 18.6980), null, null),
                        new RoutePointInput(
                                RoutePointType.STOP,
                                "Warehouse B",
                                new GeoPointDto(53.0138, 18.5984),
                                StopType.UNLOADING,
                                1800),
                        new RoutePointInput(
                                RoutePointType.STOP,
                                "Warehouse C",
                                new GeoPointDto(52.2297, 21.0122),
                                StopType.UNLOADING,
                                1200),
                        new RoutePointInput(
                                RoutePointType.END, "Port Gdansk (A)", new GeoPointDto(54.3970, 18.6980), null, null)),
                baseTime.plus(Duration.ofMinutes(15)));
        return new DemoScenario(request, driverId);
    }

    private static DemoScenario scenarioB(Instant baseTime, ParticipantId driverId) {
        RoutePlanRequest request = new RoutePlanRequest(
                SCENARIO_B_NAME,
                List.of(
                        new RoutePointInput(
                                RoutePointType.START, "Gdansk Glowny", new GeoPointDto(54.3552, 18.6454), null, null),
                        new RoutePointInput(
                                RoutePointType.STOP,
                                "Sopot Centrum",
                                new GeoPointDto(54.4416, 18.5601),
                                StopType.OTHER,
                                300),
                        new RoutePointInput(
                                RoutePointType.STOP,
                                "Gdynia Redlowo",
                                new GeoPointDto(54.4961, 18.5382),
                                StopType.OTHER,
                                180),
                        new RoutePointInput(
                                RoutePointType.END, "Gdynia Glowna", new GeoPointDto(54.5210, 18.5300), null, null)),
                baseTime.plus(Duration.ofMinutes(30)));
        return new DemoScenario(request, driverId);
    }

    private record DemoScenario(RoutePlanRequest request, ParticipantId driverId) {}
}
