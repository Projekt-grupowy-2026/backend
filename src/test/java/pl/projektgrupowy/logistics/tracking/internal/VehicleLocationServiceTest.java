package pl.projektgrupowy.logistics.tracking.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.PrecisionModel;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import pl.projektgrupowy.logistics.access.AuthenticatedParticipant;
import pl.projektgrupowy.logistics.access.CurrentParticipant;
import pl.projektgrupowy.logistics.access.ParticipantDirectory;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.access.ParticipantRole;
import pl.projektgrupowy.logistics.planning.RouteAssignmentDirectory;
import pl.projektgrupowy.logistics.planning.RouteAssignmentSummary;
import pl.projektgrupowy.logistics.planning.RouteId;
import pl.projektgrupowy.logistics.tracking.TripId;
import pl.projektgrupowy.logistics.tracking.VehiclePositionRecorded;
import pl.projektgrupowy.logistics.tracking.internal.InvalidLocationException.FieldValidationError;

@ExtendWith(MockitoExtension.class)
class VehicleLocationServiceTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-10T08:15:00Z");
    private static final Instant STARTED_AT = Instant.parse("2026-12-10T08:30:00Z");
    private static final Instant RECORDED_AT = Instant.parse("2026-12-10T09:05:12Z");
    private static final Instant FIXED_NOW = Instant.parse("2026-12-10T09:05:13Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

    @Mock
    private TripExecutionRepository tripExecutionRepository;

    @Mock
    private VehiclePositionRepository vehiclePositionRepository;

    @Mock
    private RouteAssignmentDirectory routeAssignmentDirectory;

    @Mock
    private CurrentParticipant currentParticipant;

    @Mock
    private ParticipantDirectory participantDirectory;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private VehicleLocationService service;

    @BeforeEach
    void setUp() {
        service = new VehicleLocationService(
                tripExecutionRepository,
                vehiclePositionRepository,
                routeAssignmentDirectory,
                currentParticipant,
                participantDirectory,
                eventPublisher,
                FIXED_CLOCK,
                TrackingProperties.defaults());
    }

    @Test
    void shouldPersistPositionAndPublishEvent_whenTripIsInProgressAndOwnedByDriver() {
        // given
        UUID tripId = UUID.randomUUID();
        UUID assignmentId = UUID.randomUUID();
        UUID routeId = UUID.randomUUID();
        UUID driverId = UUID.randomUUID();

        TripExecutionEntity trip = new TripExecutionEntity(
                tripId, assignmentId, TripExecutionStatus.IN_PROGRESS, STARTED_AT, null, CREATED_AT);
        stubTripAndOwner(trip, activeAssignment(assignmentId, routeId, driverId), "driver-1", driverId);
        when(vehiclePositionRepository.save(any(VehiclePositionEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        LocationIngestionRequest request = new LocationIngestionRequest(
                RECORDED_AT, new GeoPointRequest(54.352, 18.6466), new BigDecimal("63.5"), SharingState.ENABLED);

        // when
        LocationSampleResponse response = service.recordLocation(tripId, request);

        // then
        assertThat(response.recordedAt()).isEqualTo(RECORDED_AT);
        assertThat(response.receivedAt()).isEqualTo(FIXED_NOW);
        assertThat(response.position()).isEqualTo(new TripGeoPointResponse(54.352, 18.6466));
        assertThat(response.speedKmh()).isEqualByComparingTo("63.50");
        assertThat(response.sharingState()).isEqualTo(SharingState.ENABLED);

        ArgumentCaptor<VehiclePositionEntity> entityCaptor = ArgumentCaptor.forClass(VehiclePositionEntity.class);
        verify(vehiclePositionRepository).save(entityCaptor.capture());
        VehiclePositionEntity saved = entityCaptor.getValue();
        assertThat(saved.getTripExecutionId()).isEqualTo(tripId);
        assertThat(saved.getPosition().getSRID()).isEqualTo(4326);
        assertThat(saved.getPosition().getY()).isEqualTo(54.352);
        assertThat(saved.getPosition().getX()).isEqualTo(18.6466);
        assertThat(saved.getSpeedKmh()).isEqualByComparingTo("63.50");
        assertThat(saved.getSharingState()).isEqualTo(SharingState.ENABLED);
        assertThat(saved.getRecordedAt()).isEqualTo(RECORDED_AT);
        assertThat(saved.getReceivedAt()).isEqualTo(FIXED_NOW);

        verify(eventPublisher)
                .publishEvent(new VehiclePositionRecorded(
                        new TripId(tripId), new ParticipantId(driverId), RECORDED_AT, 54.352, 18.6466, 63.5));
    }

    @Test
    void shouldRoundSpeedKmhHalfUpAndPublishRoundedValue_whenSpeedHasMoreThanTwoDecimals() {
        // given
        UUID tripId = UUID.randomUUID();
        UUID assignmentId = UUID.randomUUID();
        UUID routeId = UUID.randomUUID();
        UUID driverId = UUID.randomUUID();

        TripExecutionEntity trip = new TripExecutionEntity(
                tripId, assignmentId, TripExecutionStatus.IN_PROGRESS, STARTED_AT, null, CREATED_AT);
        stubTripAndOwner(trip, activeAssignment(assignmentId, routeId, driverId), "driver-1", driverId);
        when(vehiclePositionRepository.save(any(VehiclePositionEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        LocationIngestionRequest request = new LocationIngestionRequest(
                RECORDED_AT, new GeoPointRequest(54.352, 18.6466), new BigDecimal("63.555"), SharingState.ENABLED);

        // when
        LocationSampleResponse response = service.recordLocation(tripId, request);

        // then
        assertThat(response.speedKmh()).isEqualByComparingTo("63.56");
        verify(eventPublisher)
                .publishEvent(new VehiclePositionRecorded(
                        new TripId(tripId), new ParticipantId(driverId), RECORDED_AT, 54.352, 18.6466, 63.56));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("inclusiveBoundaryInputs")
    void shouldAcceptBoundaryCoordinatesAndMaxSpeed_whenWithinInclusiveLimits(
            String description, double latitude, double longitude, BigDecimal speedKmh) {
        // given
        UUID tripId = UUID.randomUUID();
        UUID assignmentId = UUID.randomUUID();
        UUID routeId = UUID.randomUUID();
        UUID driverId = UUID.randomUUID();

        TripExecutionEntity trip = new TripExecutionEntity(
                tripId, assignmentId, TripExecutionStatus.IN_PROGRESS, STARTED_AT, null, CREATED_AT);
        stubTripAndOwner(trip, activeAssignment(assignmentId, routeId, driverId), "driver-1", driverId);
        when(vehiclePositionRepository.save(any(VehiclePositionEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        LocationIngestionRequest request = new LocationIngestionRequest(
                RECORDED_AT, new GeoPointRequest(latitude, longitude), speedKmh, SharingState.ENABLED);

        // when
        LocationSampleResponse response = service.recordLocation(tripId, request);

        // then
        assertThat(response.position()).isEqualTo(new TripGeoPointResponse(latitude, longitude));
        assertThat(response.speedKmh()).isEqualByComparingTo(speedKmh);
        verify(eventPublisher)
                .publishEvent(new VehiclePositionRecorded(
                        new TripId(tripId),
                        new ParticipantId(driverId),
                        RECORDED_AT,
                        latitude,
                        longitude,
                        speedKmh.doubleValue()));
    }

    @Test
    void shouldPersistDisabledSharingState_whenDriverDisablesLocationSharing() {
        // given
        UUID tripId = UUID.randomUUID();
        UUID assignmentId = UUID.randomUUID();
        UUID routeId = UUID.randomUUID();
        UUID driverId = UUID.randomUUID();

        TripExecutionEntity trip = new TripExecutionEntity(
                tripId, assignmentId, TripExecutionStatus.IN_PROGRESS, STARTED_AT, null, CREATED_AT);
        stubTripAndOwner(trip, activeAssignment(assignmentId, routeId, driverId), "driver-1", driverId);
        when(vehiclePositionRepository.save(any(VehiclePositionEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        LocationIngestionRequest request = new LocationIngestionRequest(
                RECORDED_AT, new GeoPointRequest(52.2297, 21.0122), BigDecimal.ZERO, SharingState.DISABLED);

        // when
        LocationSampleResponse response = service.recordLocation(tripId, request);

        // then
        assertThat(response.sharingState()).isEqualTo(SharingState.DISABLED);
        assertThat(response.speedKmh()).isEqualByComparingTo("0.00");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(
            value = TripExecutionStatus.class,
            names = {"PLANNED", "COMPLETED"})
    void shouldThrowConflict_whenTripIsNotInProgress(TripExecutionStatus status) {
        // given
        UUID tripId = UUID.randomUUID();
        UUID assignmentId = UUID.randomUUID();
        UUID routeId = UUID.randomUUID();
        UUID driverId = UUID.randomUUID();

        Instant startedAt = status == TripExecutionStatus.COMPLETED ? STARTED_AT : null;
        Instant completedAt = status == TripExecutionStatus.COMPLETED ? FIXED_NOW : null;
        TripExecutionEntity trip =
                new TripExecutionEntity(tripId, assignmentId, status, startedAt, completedAt, CREATED_AT);
        stubTripAndOwner(trip, activeAssignment(assignmentId, routeId, driverId), "driver-1", driverId);

        LocationIngestionRequest request = validRequest();

        // when & then
        assertThatThrownBy(() -> service.recordLocation(tripId, request))
                .isInstanceOf(TripExecutionConflictException.class);
        verifyNoInteractions(vehiclePositionRepository, eventPublisher);
    }

    @Test
    void shouldThrowAccessDenied_whenDifferentDriverSubmitsLocation() {
        // given
        UUID tripId = UUID.randomUUID();
        UUID assignmentId = UUID.randomUUID();
        UUID routeId = UUID.randomUUID();
        UUID assignedDriverId = UUID.randomUUID();
        UUID otherDriverId = UUID.randomUUID();

        TripExecutionEntity trip = new TripExecutionEntity(
                tripId, assignmentId, TripExecutionStatus.IN_PROGRESS, STARTED_AT, null, CREATED_AT);
        stubTripAndOwner(trip, activeAssignment(assignmentId, routeId, assignedDriverId), "driver-2", otherDriverId);

        LocationIngestionRequest request = validRequest();

        // when & then
        assertThatThrownBy(() -> service.recordLocation(tripId, request))
                .isInstanceOf(TripExecutionAccessDeniedException.class);
        verifyNoInteractions(vehiclePositionRepository, eventPublisher);
    }

    @Test
    void shouldThrowAccessDenied_whenCallerHasNoParticipantRecord() {
        // given
        UUID tripId = UUID.randomUUID();
        UUID assignmentId = UUID.randomUUID();
        UUID routeId = UUID.randomUUID();
        UUID assignedDriverId = UUID.randomUUID();

        TripExecutionEntity trip = new TripExecutionEntity(
                tripId, assignmentId, TripExecutionStatus.IN_PROGRESS, STARTED_AT, null, CREATED_AT);
        when(tripExecutionRepository.findByIdForUpdate(tripId)).thenReturn(Optional.of(trip));
        when(routeAssignmentDirectory.findById(assignmentId))
                .thenReturn(Optional.of(activeAssignment(assignmentId, routeId, assignedDriverId)));
        when(currentParticipant.get())
                .thenReturn(new AuthenticatedParticipant("unknown-driver", Set.of(ParticipantRole.DRIVER)));
        when(participantDirectory.findIdByKeycloakSubject("unknown-driver")).thenReturn(Optional.empty());

        LocationIngestionRequest request = validRequest();

        // when & then
        assertThatThrownBy(() -> service.recordLocation(tripId, request))
                .isInstanceOf(TripExecutionAccessDeniedException.class);
        verifyNoInteractions(vehiclePositionRepository, eventPublisher);
    }

    @Test
    void shouldThrowNotFound_whenTripDoesNotExist() {
        // given
        UUID tripId = UUID.randomUUID();
        when(tripExecutionRepository.findByIdForUpdate(tripId)).thenReturn(Optional.empty());

        LocationIngestionRequest request = validRequest();

        // when & then
        assertThatThrownBy(() -> service.recordLocation(tripId, request))
                .isInstanceOf(TripExecutionNotFoundException.class);
        verifyNoInteractions(vehiclePositionRepository, eventPublisher);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidLocationInputs")
    void shouldThrowInvalidLocation_whenCoordinatesAreNonFiniteOrOutOfBoundsOrSpeedInvalid(
            String description, Double latitude, Double longitude, BigDecimal speedKmh) {
        // given
        UUID tripId = UUID.randomUUID();
        LocationIngestionRequest request = new LocationIngestionRequest(
                RECORDED_AT, new GeoPointRequest(latitude, longitude), speedKmh, SharingState.ENABLED);

        // when & then
        assertThatThrownBy(() -> service.recordLocation(tripId, request)).isInstanceOf(InvalidLocationException.class);
        verifyNoInteractions(tripExecutionRepository, vehiclePositionRepository, eventPublisher);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("nullRequiredRequests")
    void shouldThrowInvalidLocation_whenRequestOrRequiredFieldsAreNull(
            String description, LocationIngestionRequest request) {
        // given
        UUID tripId = UUID.randomUUID();

        // when & then
        assertThatThrownBy(() -> service.recordLocation(tripId, request)).isInstanceOf(InvalidLocationException.class);
        verifyNoInteractions(tripExecutionRepository, vehiclePositionRepository, eventPublisher);
    }

    @Test
    void shouldAcceptLocation_whenRecordedAtIsAtExactFutureToleranceBoundary() {
        // given
        UUID tripId = UUID.randomUUID();
        UUID assignmentId = UUID.randomUUID();
        UUID routeId = UUID.randomUUID();
        UUID driverId = UUID.randomUUID();
        Instant boundaryRecordedAt = FIXED_NOW.plusSeconds(5);

        TripExecutionEntity trip = new TripExecutionEntity(
                tripId, assignmentId, TripExecutionStatus.IN_PROGRESS, STARTED_AT, null, CREATED_AT);
        stubTripAndOwner(trip, activeAssignment(assignmentId, routeId, driverId), "driver-1", driverId);
        when(vehiclePositionRepository.save(any(VehiclePositionEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        LocationIngestionRequest request = new LocationIngestionRequest(
                boundaryRecordedAt, new GeoPointRequest(54.352, 18.6466), new BigDecimal("63.5"), SharingState.ENABLED);

        // when
        LocationSampleResponse response = service.recordLocation(tripId, request);

        // then
        assertThat(response.recordedAt()).isEqualTo(boundaryRecordedAt);
        assertThat(response.receivedAt()).isEqualTo(FIXED_NOW);
    }

    @Test
    void shouldThrowInvalidLocation_whenRecordedAtExceedsFutureTolerance() {
        // given
        UUID tripId = UUID.randomUUID();
        LocationIngestionRequest request = new LocationIngestionRequest(
                FIXED_NOW.plusSeconds(6),
                new GeoPointRequest(54.352, 18.6466),
                new BigDecimal("63.5"),
                SharingState.ENABLED);

        // when & then
        assertThatThrownBy(() -> service.recordLocation(tripId, request))
                .isInstanceOf(InvalidLocationException.class)
                .satisfies(ex -> assertThat(((InvalidLocationException) ex).getErrors())
                        .containsExactly(
                                new FieldValidationError("recordedAt", "must not be more than PT5S in the future")));
        verifyNoInteractions(tripExecutionRepository, vehiclePositionRepository, eventPublisher);
    }

    @Test
    void shouldFormatSubSecondToleranceUniformly_whenRecordedAtExceedsSubSecondFutureTolerance() {
        // given
        VehicleLocationService subSecondService = new VehicleLocationService(
                tripExecutionRepository,
                vehiclePositionRepository,
                routeAssignmentDirectory,
                currentParticipant,
                participantDirectory,
                eventPublisher,
                FIXED_CLOCK,
                new TrackingProperties(Duration.ofMillis(500)));
        UUID tripId = UUID.randomUUID();
        LocationIngestionRequest request = new LocationIngestionRequest(
                FIXED_NOW.plusMillis(501),
                new GeoPointRequest(54.352, 18.6466),
                new BigDecimal("63.5"),
                SharingState.ENABLED);

        // when & then
        assertThatThrownBy(() -> subSecondService.recordLocation(tripId, request))
                .isInstanceOf(InvalidLocationException.class)
                .satisfies(ex -> assertThat(((InvalidLocationException) ex).getErrors())
                        .containsExactly(
                                new FieldValidationError("recordedAt", "must not be more than PT0.5S in the future")));
        verifyNoInteractions(tripExecutionRepository, vehiclePositionRepository, eventPublisher);
    }

    @Test
    void shouldReturnLatestLocation_whenTripAndPositionExist() {
        // given
        UUID tripId = UUID.randomUUID();
        var geometryFactory = new GeometryFactory(new PrecisionModel(), 4326);
        VehiclePositionEntity entity = new VehiclePositionEntity(
                UUID.randomUUID(),
                tripId,
                geometryFactory.createPoint(new Coordinate(18.6466, 54.352)),
                new BigDecimal("63.50"),
                SharingState.DISABLED,
                RECORDED_AT,
                FIXED_NOW);
        when(vehiclePositionRepository.findFirstByTripExecutionIdOrderByRecordedAtDescReceivedAtDescIdDesc(tripId))
                .thenReturn(Optional.of(entity));

        // when
        LocationSampleResponse response = service.getLatestLocation(tripId);

        // then
        assertThat(response)
                .isEqualTo(new LocationSampleResponse(
                        RECORDED_AT,
                        FIXED_NOW,
                        new TripGeoPointResponse(54.352, 18.6466),
                        new BigDecimal("63.50"),
                        SharingState.DISABLED));
        verifyNoInteractions(tripExecutionRepository);
    }

    @Test
    void shouldThrowTripNotFound_whenGettingLatestLocationForMissingTrip() {
        // given
        UUID tripId = UUID.randomUUID();
        when(vehiclePositionRepository.findFirstByTripExecutionIdOrderByRecordedAtDescReceivedAtDescIdDesc(tripId))
                .thenReturn(Optional.empty());
        when(tripExecutionRepository.existsById(tripId)).thenReturn(false);

        // when & then
        assertThatThrownBy(() -> service.getLatestLocation(tripId)).isInstanceOf(TripExecutionNotFoundException.class);
    }

    @Test
    void shouldThrowLocationNotFound_whenGettingLatestLocationForTripWithNoSamples() {
        // given
        UUID tripId = UUID.randomUUID();
        when(vehiclePositionRepository.findFirstByTripExecutionIdOrderByRecordedAtDescReceivedAtDescIdDesc(tripId))
                .thenReturn(Optional.empty());
        when(tripExecutionRepository.existsById(tripId)).thenReturn(true);

        // when & then
        assertThatThrownBy(() -> service.getLatestLocation(tripId))
                .isInstanceOf(VehicleLocationNotFoundException.class);
    }

    static Stream<Arguments> inclusiveBoundaryInputs() {
        return Stream.of(
                Arguments.of("minimum bounds", -90.0, -180.0, BigDecimal.ZERO),
                Arguments.of("maximum bounds", 90.0, 180.0, new BigDecimal("999999.99")));
    }

    static Stream<Arguments> invalidLocationInputs() {
        return Stream.of(
                Arguments.of("NaN latitude", Double.NaN, 18.6466, new BigDecimal("63.5")),
                Arguments.of("positive infinity latitude", Double.POSITIVE_INFINITY, 18.6466, new BigDecimal("63.5")),
                Arguments.of("negative infinity latitude", Double.NEGATIVE_INFINITY, 18.6466, new BigDecimal("63.5")),
                Arguments.of("NaN longitude", 54.352, Double.NaN, new BigDecimal("63.5")),
                Arguments.of("positive infinity longitude", 54.352, Double.POSITIVE_INFINITY, new BigDecimal("63.5")),
                Arguments.of("negative infinity longitude", 54.352, Double.NEGATIVE_INFINITY, new BigDecimal("63.5")),
                Arguments.of("null latitude", null, 18.6466, new BigDecimal("63.5")),
                Arguments.of("null longitude", 54.352, null, new BigDecimal("63.5")),
                Arguments.of("latitude above 90", 90.0001, 18.6466, new BigDecimal("63.5")),
                Arguments.of("latitude below -90", -90.0001, 18.6466, new BigDecimal("63.5")),
                Arguments.of("longitude above 180", 54.352, 180.0001, new BigDecimal("63.5")),
                Arguments.of("longitude below -180", 54.352, -180.0001, new BigDecimal("63.5")),
                Arguments.of("null speed", 54.352, 18.6466, null),
                Arguments.of("negative speed", 54.352, 18.6466, new BigDecimal("-0.01")),
                Arguments.of("unscaled speed exceeding 999999.99", 54.352, 18.6466, new BigDecimal("999999.994")),
                Arguments.of("speed exceeding numeric(8,2)", 54.352, 18.6466, new BigDecimal("1000000.00")));
    }

    static Stream<Arguments> nullRequiredRequests() {
        return Stream.of(
                Arguments.of("null request", null),
                Arguments.of(
                        "null recordedAt",
                        new LocationIngestionRequest(
                                null,
                                new GeoPointRequest(54.352, 18.6466),
                                new BigDecimal("63.5"),
                                SharingState.ENABLED)),
                Arguments.of(
                        "null position",
                        new LocationIngestionRequest(RECORDED_AT, null, new BigDecimal("63.5"), SharingState.ENABLED)),
                Arguments.of(
                        "null sharingState",
                        new LocationIngestionRequest(
                                RECORDED_AT, new GeoPointRequest(54.352, 18.6466), new BigDecimal("63.5"), null)));
    }

    private void stubTripAndOwner(
            TripExecutionEntity trip, RouteAssignmentSummary assignment, String subject, UUID callerParticipantId) {
        when(tripExecutionRepository.findByIdForUpdate(trip.getId())).thenReturn(Optional.of(trip));
        when(routeAssignmentDirectory.findById(trip.getRouteAssignmentId())).thenReturn(Optional.of(assignment));
        when(currentParticipant.get())
                .thenReturn(new AuthenticatedParticipant(subject, Set.of(ParticipantRole.DRIVER)));
        when(participantDirectory.findIdByKeycloakSubject(subject))
                .thenReturn(Optional.of(new ParticipantId(callerParticipantId)));
    }

    private static RouteAssignmentSummary activeAssignment(UUID assignmentId, UUID routeId, UUID driverId) {
        return new RouteAssignmentSummary(
                assignmentId, new RouteId(routeId), new ParticipantId(driverId), CREATED_AT, null);
    }

    private static LocationIngestionRequest validRequest() {
        return new LocationIngestionRequest(
                RECORDED_AT, new GeoPointRequest(54.352, 18.6466), new BigDecimal("63.5"), SharingState.ENABLED);
    }
}
