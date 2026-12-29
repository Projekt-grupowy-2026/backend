package pl.projektgrupowy.logistics.tracking.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.PrecisionModel;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pl.projektgrupowy.logistics.access.AuthenticatedParticipant;
import pl.projektgrupowy.logistics.access.CurrentParticipant;
import pl.projektgrupowy.logistics.access.ParticipantDirectory;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.access.ParticipantRole;
import pl.projektgrupowy.logistics.access.ParticipantSummary;
import pl.projektgrupowy.logistics.planning.RouteAssignmentDirectory;
import pl.projektgrupowy.logistics.planning.RouteAssignmentSummary;
import pl.projektgrupowy.logistics.planning.RouteId;
import pl.projektgrupowy.logistics.planning.RoutePlanDirectory;
import pl.projektgrupowy.logistics.planning.RoutePlanSummary;
import pl.projektgrupowy.logistics.planning.RoutePointSummary;
import pl.projektgrupowy.logistics.planning.RouteStepSummary;
import pl.projektgrupowy.logistics.tracking.TripEtaLookup;
import pl.projektgrupowy.logistics.tracking.TripStepEtaSummary;

@ExtendWith(MockitoExtension.class)
class TripQueryServiceTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-10T08:00:00Z");
    private static final Instant STARTED_AT = Instant.parse("2026-12-10T08:30:00Z");
    private static final Instant COMPLETED_AT = Instant.parse("2026-12-10T14:25:00Z");
    private static final UUID SEGMENT_1_STEP_ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID STOP_STEP_ID = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID SEGMENT_2_STEP_ID = UUID.fromString("33333333-3333-4333-8333-333333333333");

    @Mock
    private TripExecutionRepository tripExecutionRepository;

    @Mock
    private TripStepExecutionRepository tripStepExecutionRepository;

    @Mock
    private VehiclePositionRepository vehiclePositionRepository;

    @Mock
    private RouteAssignmentDirectory routeAssignmentDirectory;

    @Mock
    private RoutePlanDirectory routePlanDirectory;

    @Mock
    private CurrentParticipant currentParticipant;

    @Mock
    private ParticipantDirectory participantDirectory;

    @Mock
    private TripEtaLookup tripEtaLookup;

    private TripQueryService service;

    @BeforeEach
    void setUp() {
        service = new TripQueryService(
                tripExecutionRepository,
                tripStepExecutionRepository,
                vehiclePositionRepository,
                routeAssignmentDirectory,
                routePlanDirectory,
                currentParticipant,
                participantDirectory,
                tripEtaLookup);
    }

    @Nested
    class ListTrips {

        @Test
        void shouldReturnAllTripsWithBatchLoadedAssignments_whenStatusFilterIsOmitted() {
            // given
            UUID trip1Id = UUID.randomUUID();
            UUID trip2Id = UUID.randomUUID();
            UUID assignment1Id = UUID.randomUUID();
            UUID assignment2Id = UUID.randomUUID();
            UUID route1Id = UUID.randomUUID();
            UUID route2Id = UUID.randomUUID();
            UUID driverId = UUID.randomUUID();
            Instant recordedAt = Instant.parse("2026-12-10T09:05:12Z");
            Instant receivedAt = Instant.parse("2026-12-10T09:05:13Z");

            TripExecutionEntity trip1 = new TripExecutionEntity(
                    trip1Id, assignment1Id, TripExecutionStatus.IN_PROGRESS, STARTED_AT, null, CREATED_AT);
            TripExecutionEntity trip2 = new TripExecutionEntity(
                    trip2Id, assignment2Id, TripExecutionStatus.PLANNED, null, null, CREATED_AT.minusSeconds(60));
            var geometryFactory = new GeometryFactory(new PrecisionModel(), 4326);
            VehiclePositionEntity trip1Position = new VehiclePositionEntity(
                    UUID.randomUUID(),
                    trip1Id,
                    geometryFactory.createPoint(new Coordinate(18.6466, 54.352)),
                    new BigDecimal("63.50"),
                    SharingState.ENABLED,
                    recordedAt,
                    receivedAt);

            when(tripExecutionRepository.findAllByOrderByCreatedAtDescIdDesc()).thenReturn(List.of(trip1, trip2));
            when(routeAssignmentDirectory.findByIds(List.of(assignment1Id, assignment2Id)))
                    .thenReturn(Map.of(
                            assignment1Id,
                            activeAssignment(assignment1Id, route1Id, driverId),
                            assignment2Id,
                            activeAssignment(assignment2Id, route2Id, driverId)));

            when(routePlanDirectory.findByIds(anyCollection()))
                    .thenReturn(Map.of(
                            new RouteId(route1Id), sampleRoutePlan(route1Id),
                            new RouteId(route2Id), sampleRoutePlan(route2Id)));
            when(participantDirectory.findByIds(List.of(new ParticipantId(driverId))))
                    .thenReturn(Map.of(new ParticipantId(driverId), driver(driverId)));
            when(vehiclePositionRepository.findLatestByTripExecutionIds(List.of(trip1Id, trip2Id)))
                    .thenReturn(List.of(trip1Position));

            // when
            TripListResponse response = service.listTrips(null);

            // then
            assertThat(response.items()).hasSize(2);
            assertThat(response.items().get(0))
                    .isEqualTo(new TripMonitoringItemResponse(
                            trip1Id,
                            assignment1Id,
                            route1Id,
                            TripExecutionStatus.IN_PROGRESS,
                            STARTED_AT,
                            null,
                            new LocationSampleResponse(
                                    recordedAt,
                                    receivedAt,
                                    new TripGeoPointResponse(54.352, 18.6466),
                                    new BigDecimal("63.50"),
                                    SharingState.ENABLED),
                            null,
                            driverResponse(driverId),
                            routeSummary(route1Id)));
            assertThat(response.items().get(1))
                    .isEqualTo(new TripMonitoringItemResponse(
                            trip2Id,
                            assignment2Id,
                            route2Id,
                            TripExecutionStatus.PLANNED,
                            null,
                            null,
                            null,
                            null,
                            driverResponse(driverId),
                            routeSummary(route2Id)));
            verify(routeAssignmentDirectory).findByIds(List.of(assignment1Id, assignment2Id));
            verify(vehiclePositionRepository).findLatestByTripExecutionIds(List.of(trip1Id, trip2Id));
        }

        @Test
        void shouldFilterTripsByStatus_whenStatusFilterIsProvided() {
            // given
            UUID tripId = UUID.randomUUID();
            UUID assignmentId = UUID.randomUUID();
            UUID routeId = UUID.randomUUID();
            UUID driverId = UUID.randomUUID();

            TripExecutionEntity completedTrip = new TripExecutionEntity(
                    tripId, assignmentId, TripExecutionStatus.COMPLETED, STARTED_AT, COMPLETED_AT, CREATED_AT);
            when(tripExecutionRepository.findByStatusOrderByCreatedAtDescIdDesc(TripExecutionStatus.COMPLETED))
                    .thenReturn(List.of(completedTrip));
            when(routeAssignmentDirectory.findByIds(List.of(assignmentId)))
                    .thenReturn(Map.of(assignmentId, activeAssignment(assignmentId, routeId, driverId)));

            when(routePlanDirectory.findByIds(anyCollection()))
                    .thenReturn(Map.of(new RouteId(routeId), sampleRoutePlan(routeId)));
            when(participantDirectory.findByIds(List.of(new ParticipantId(driverId))))
                    .thenReturn(Map.of(new ParticipantId(driverId), driver(driverId)));

            // when
            TripListResponse response = service.listTrips(TripExecutionStatus.COMPLETED);

            // then
            assertThat(response.items())
                    .containsExactly(new TripMonitoringItemResponse(
                            tripId,
                            assignmentId,
                            routeId,
                            TripExecutionStatus.COMPLETED,
                            STARTED_AT,
                            COMPLETED_AT,
                            null,
                            null,
                            driverResponse(driverId),
                            routeSummary(routeId)));
        }

        @Test
        void shouldPopulateEtaForNextNonCompletedStep_whenTripsHavePersistedEtas() {
            // given
            UUID tripId = UUID.randomUUID();
            UUID assignmentId = UUID.randomUUID();
            UUID routeId = UUID.randomUUID();
            UUID driverId = UUID.randomUUID();
            Instant calculatedAt = Instant.parse("2026-12-10T09:05:13Z");
            TripStepEtaSummary completedStepEta =
                    new TripStepEtaSummary(tripId, SEGMENT_1_STEP_ID, null, null, "NOT_APPLICABLE", calculatedAt);
            TripStepEtaSummary activeStopEta = new TripStepEtaSummary(
                    tripId, STOP_STEP_ID, Instant.parse("2026-12-10T11:30:00Z"), 0, "ON_TIME", calculatedAt);
            TripStepEtaSummary nextSegmentEta =
                    new TripStepEtaSummary(tripId, SEGMENT_2_STEP_ID, COMPLETED_AT, 0, "ON_TIME", calculatedAt);

            TripExecutionEntity trip = new TripExecutionEntity(
                    tripId, assignmentId, TripExecutionStatus.IN_PROGRESS, STARTED_AT, null, CREATED_AT);
            when(tripExecutionRepository.findAllByOrderByCreatedAtDescIdDesc()).thenReturn(List.of(trip));
            when(routeAssignmentDirectory.findByIds(List.of(assignmentId)))
                    .thenReturn(Map.of(assignmentId, activeAssignment(assignmentId, routeId, driverId)));
            when(routePlanDirectory.findByIds(anyCollection()))
                    .thenReturn(Map.of(new RouteId(routeId), sampleRoutePlan(routeId)));
            when(routePlanDirectory.findStepsByRouteIds(List.of(new RouteId(routeId))))
                    .thenReturn(Map.of(new RouteId(routeId), sampleSteps()));
            when(participantDirectory.findByIds(List.of(new ParticipantId(driverId))))
                    .thenReturn(Map.of(new ParticipantId(driverId), driver(driverId)));
            when(tripStepExecutionRepository.findByTripExecutionIdIn(List.of(tripId)))
                    .thenReturn(sampleStepExecutions(tripId));
            when(tripEtaLookup.findByTripIds(List.of(tripId)))
                    .thenReturn(Map.of(tripId, List.of(completedStepEta, activeStopEta, nextSegmentEta)));

            // when
            TripListResponse response = service.listTrips(null);

            // then
            assertThat(response.items()).hasSize(1);
            assertThat(response.items().getFirst().eta()).isEqualTo(activeStopEta);
        }

        @Test
        void shouldReturnEmptyListWithoutQueryingAssignments_whenNoTripsExist() {
            // given
            when(tripExecutionRepository.findByStatusOrderByCreatedAtDescIdDesc(TripExecutionStatus.IN_PROGRESS))
                    .thenReturn(List.of());

            // when
            TripListResponse response = service.listTrips(TripExecutionStatus.IN_PROGRESS);

            // then
            assertThat(response.items()).isEmpty();
            verifyNoInteractions(routeAssignmentDirectory, vehiclePositionRepository, tripEtaLookup);
        }
    }

    @Nested
    class GetTrip {

        @Test
        void shouldReturnTripDetailsForAnyTrip_whenCallerIsDispatcher() {
            // given
            UUID tripId = UUID.randomUUID();
            UUID assignmentId = UUID.randomUUID();
            UUID routeId = UUID.randomUUID();
            UUID driverId = UUID.randomUUID();

            TripExecutionEntity trip = new TripExecutionEntity(
                    tripId, assignmentId, TripExecutionStatus.IN_PROGRESS, STARTED_AT, null, CREATED_AT);
            when(tripExecutionRepository.findById(tripId)).thenReturn(Optional.of(trip));
            when(routeAssignmentDirectory.findById(assignmentId))
                    .thenReturn(Optional.of(activeAssignment(assignmentId, routeId, driverId)));
            when(currentParticipant.get())
                    .thenReturn(new AuthenticatedParticipant("dispatcher-1", Set.of(ParticipantRole.DISPATCHER)));
            when(routePlanDirectory.findById(new RouteId(routeId))).thenReturn(Optional.of(sampleRoutePlan(routeId)));
            when(routePlanDirectory.findStepsByRouteId(new RouteId(routeId))).thenReturn(sampleSteps());
            when(tripStepExecutionRepository.findByTripExecutionId(tripId)).thenReturn(sampleStepExecutions(tripId));
            Instant calculatedAt = Instant.parse("2026-12-10T09:05:13Z");
            TripStepEtaSummary stopEta = new TripStepEtaSummary(
                    tripId, STOP_STEP_ID, Instant.parse("2026-12-10T11:30:00Z"), 0, "ON_TIME", calculatedAt);
            TripStepEtaSummary seg2Eta =
                    new TripStepEtaSummary(tripId, SEGMENT_2_STEP_ID, COMPLETED_AT, 0, "ON_TIME", calculatedAt);
            when(tripEtaLookup.findByTripId(tripId)).thenReturn(List.of(stopEta, seg2Eta));

            // when
            TripDetailsResponse response = service.getTrip(tripId);

            // then
            assertThat(response.trip())
                    .isEqualTo(new TripExecutionResponse(
                            tripId, assignmentId, routeId, TripExecutionStatus.IN_PROGRESS, STARTED_AT, null));
            assertThat(response.route().id()).isEqualTo(routeId);
            assertThat(response.route().points()).hasSize(3);
            assertThat(response.steps()).hasSize(3);
            assertThat(response.steps())
                    .extracting(
                            TripStepDetailsResponse::sequence,
                            TripStepDetailsResponse::stepType,
                            step -> step.execution().status(),
                            step -> step.point().pointType(),
                            TripStepDetailsResponse::eta)
                    .containsExactly(
                            tuple(1, "SEGMENT", TripExecutionStatus.COMPLETED, "STOP", null),
                            tuple(2, "STOP", TripExecutionStatus.IN_PROGRESS, "STOP", stopEta),
                            tuple(3, "SEGMENT", TripExecutionStatus.PLANNED, "END", seg2Eta));
        }

        @Test
        void shouldReturnTripDetails_whenCallerIsAssignedDriver() {
            // given
            UUID tripId = UUID.randomUUID();
            UUID assignmentId = UUID.randomUUID();
            UUID routeId = UUID.randomUUID();
            UUID driverId = UUID.randomUUID();

            TripExecutionEntity trip =
                    new TripExecutionEntity(tripId, assignmentId, TripExecutionStatus.PLANNED, null, null, CREATED_AT);
            when(tripExecutionRepository.findById(tripId)).thenReturn(Optional.of(trip));
            when(routeAssignmentDirectory.findById(assignmentId))
                    .thenReturn(Optional.of(activeAssignment(assignmentId, routeId, driverId)));
            when(currentParticipant.get())
                    .thenReturn(new AuthenticatedParticipant("driver-1", Set.of(ParticipantRole.DRIVER)));
            when(participantDirectory.findIdByKeycloakSubject("driver-1"))
                    .thenReturn(Optional.of(new ParticipantId(driverId)));
            when(routePlanDirectory.findById(new RouteId(routeId))).thenReturn(Optional.of(sampleRoutePlan(routeId)));
            when(routePlanDirectory.findStepsByRouteId(new RouteId(routeId))).thenReturn(sampleSteps());
            when(tripStepExecutionRepository.findByTripExecutionId(tripId)).thenReturn(sampleStepExecutions(tripId));

            // when
            TripDetailsResponse response = service.getTrip(tripId);

            // then
            assertThat(response.trip().id()).isEqualTo(tripId);
            assertThat(response.trip().status()).isEqualTo(TripExecutionStatus.PLANNED);
            assertThat(response.route().name()).isEqualTo("Gdansk-Warsaw delivery");
            assertThat(response.steps()).hasSize(3);
            assertThat(response.steps().get(1).plannedStartAt()).isEqualTo(Instant.parse("2026-12-10T11:30:00Z"));
            assertThat(response.steps().get(1).plannedEndAt()).isEqualTo(Instant.parse("2026-12-10T12:00:00Z"));
        }

        @Test
        void shouldThrowAccessDenied_whenDifferentDriverRequestsTripDetails() {
            // given
            UUID tripId = UUID.randomUUID();
            UUID assignmentId = UUID.randomUUID();
            UUID routeId = UUID.randomUUID();
            UUID assignedDriverId = UUID.randomUUID();
            UUID otherDriverId = UUID.randomUUID();

            TripExecutionEntity trip =
                    new TripExecutionEntity(tripId, assignmentId, TripExecutionStatus.PLANNED, null, null, CREATED_AT);
            when(tripExecutionRepository.findById(tripId)).thenReturn(Optional.of(trip));
            when(routeAssignmentDirectory.findById(assignmentId))
                    .thenReturn(Optional.of(activeAssignment(assignmentId, routeId, assignedDriverId)));
            when(currentParticipant.get())
                    .thenReturn(new AuthenticatedParticipant("driver-2", Set.of(ParticipantRole.DRIVER)));
            when(participantDirectory.findIdByKeycloakSubject("driver-2"))
                    .thenReturn(Optional.of(new ParticipantId(otherDriverId)));

            // when & then
            assertThatThrownBy(() -> service.getTrip(tripId)).isInstanceOf(TripExecutionAccessDeniedException.class);
            verifyNoInteractions(routePlanDirectory);
        }

        @Test
        void shouldThrowAccessDenied_whenDriverHasNoParticipantRecord() {
            // given
            UUID tripId = UUID.randomUUID();
            UUID assignmentId = UUID.randomUUID();
            UUID routeId = UUID.randomUUID();
            UUID assignedDriverId = UUID.randomUUID();

            TripExecutionEntity trip =
                    new TripExecutionEntity(tripId, assignmentId, TripExecutionStatus.PLANNED, null, null, CREATED_AT);
            when(tripExecutionRepository.findById(tripId)).thenReturn(Optional.of(trip));
            when(routeAssignmentDirectory.findById(assignmentId))
                    .thenReturn(Optional.of(activeAssignment(assignmentId, routeId, assignedDriverId)));
            when(currentParticipant.get())
                    .thenReturn(new AuthenticatedParticipant("unprovisioned-driver", Set.of(ParticipantRole.DRIVER)));
            when(participantDirectory.findIdByKeycloakSubject("unprovisioned-driver"))
                    .thenReturn(Optional.empty());

            // when & then
            assertThatThrownBy(() -> service.getTrip(tripId)).isInstanceOf(TripExecutionAccessDeniedException.class);
            verifyNoInteractions(routePlanDirectory);
        }

        @Test
        void shouldThrowNotFound_whenTripDoesNotExist() {
            // given
            UUID tripId = UUID.randomUUID();
            when(tripExecutionRepository.findById(tripId)).thenReturn(Optional.empty());

            // when & then
            assertThatThrownBy(() -> service.getTrip(tripId)).isInstanceOf(TripExecutionNotFoundException.class);
            verifyNoInteractions(routeAssignmentDirectory, routePlanDirectory);
        }

        @Test
        void shouldThrowNotFound_whenRoutePlanIsMissing() {
            // given
            UUID tripId = UUID.randomUUID();
            UUID assignmentId = UUID.randomUUID();
            UUID routeId = UUID.randomUUID();
            UUID driverId = UUID.randomUUID();

            TripExecutionEntity trip =
                    new TripExecutionEntity(tripId, assignmentId, TripExecutionStatus.PLANNED, null, null, CREATED_AT);
            when(tripExecutionRepository.findById(tripId)).thenReturn(Optional.of(trip));
            when(routeAssignmentDirectory.findById(assignmentId))
                    .thenReturn(Optional.of(activeAssignment(assignmentId, routeId, driverId)));
            when(currentParticipant.get())
                    .thenReturn(new AuthenticatedParticipant("dispatcher-1", Set.of(ParticipantRole.DISPATCHER)));
            when(routePlanDirectory.findById(new RouteId(routeId))).thenReturn(Optional.empty());

            // when & then
            assertThatThrownBy(() -> service.getTrip(tripId)).isInstanceOf(TripExecutionNotFoundException.class);
        }
    }

    private static ParticipantSummary driver(UUID driverId) {
        return new ParticipantSummary(new ParticipantId(driverId), "Driver A");
    }

    private static TripDriverResponse driverResponse(UUID driverId) {
        return new TripDriverResponse(driverId, "Driver A");
    }

    private static TripRouteSummaryResponse routeSummary(UUID routeId) {
        return new TripRouteSummaryResponse(
                routeId, "Gdansk-Warsaw delivery", "Gdansk depot", "Warsaw warehouse", STARTED_AT);
    }

    private static RouteAssignmentSummary activeAssignment(UUID assignmentId, UUID routeId, UUID driverId) {
        return new RouteAssignmentSummary(
                assignmentId, new RouteId(routeId), new ParticipantId(driverId), CREATED_AT, null);
    }

    private static RoutePlanSummary sampleRoutePlan(UUID routeId) {
        return new RoutePlanSummary(
                routeId,
                "Gdansk-Warsaw delivery",
                "ASSIGNED",
                STARTED_AT,
                "Gdansk depot",
                "Warsaw warehouse",
                COMPLETED_AT,
                CREATED_AT,
                CREATED_AT,
                List.of(
                        new RoutePointSummary(
                                UUID.randomUUID(), 1, "START", "Gdansk depot", 54.352, 18.6466, null, null, null),
                        new RoutePointSummary(
                                STOP_STEP_ID,
                                2,
                                "STOP",
                                "Lodz warehouse",
                                51.7592,
                                19.455,
                                "UNLOADING",
                                1800,
                                Instant.parse("2026-12-10T11:30:00Z")),
                        new RoutePointSummary(
                                UUID.randomUUID(),
                                3,
                                "END",
                                "Warsaw warehouse",
                                52.2297,
                                21.0122,
                                null,
                                null,
                                COMPLETED_AT)));
    }

    private static List<RouteStepSummary> sampleSteps() {
        return List.of(
                new RouteStepSummary(
                        SEGMENT_1_STEP_ID,
                        1,
                        "SEGMENT",
                        new BigDecimal("295000.00"),
                        10800,
                        STARTED_AT,
                        Instant.parse("2026-12-10T11:30:00Z"),
                        null,
                        null,
                        54.352,
                        18.6466,
                        51.7592,
                        19.455),
                new RouteStepSummary(
                        STOP_STEP_ID,
                        2,
                        "STOP",
                        null,
                        1800,
                        Instant.parse("2026-12-10T11:30:00Z"),
                        Instant.parse("2026-12-10T11:30:00Z"),
                        "Lodz warehouse",
                        "UNLOADING",
                        51.7592,
                        19.455,
                        51.7592,
                        19.455),
                new RouteStepSummary(
                        SEGMENT_2_STEP_ID,
                        3,
                        "SEGMENT",
                        new BigDecimal("120000.00"),
                        8700,
                        Instant.parse("2026-12-10T12:00:00Z"),
                        COMPLETED_AT,
                        null,
                        null,
                        51.7592,
                        19.455,
                        52.2297,
                        21.0122));
    }

    private static List<TripStepExecutionEntity> sampleStepExecutions(UUID tripId) {
        return List.of(
                new TripStepExecutionEntity(
                        UUID.randomUUID(),
                        tripId,
                        SEGMENT_1_STEP_ID,
                        TripExecutionStatus.COMPLETED,
                        STARTED_AT,
                        Instant.parse("2026-12-10T11:30:00Z")),
                new TripStepExecutionEntity(
                        UUID.randomUUID(),
                        tripId,
                        STOP_STEP_ID,
                        TripExecutionStatus.IN_PROGRESS,
                        Instant.parse("2026-12-10T11:30:00Z"),
                        null),
                new TripStepExecutionEntity(
                        UUID.randomUUID(), tripId, SEGMENT_2_STEP_ID, TripExecutionStatus.PLANNED, null, null));
    }
}
