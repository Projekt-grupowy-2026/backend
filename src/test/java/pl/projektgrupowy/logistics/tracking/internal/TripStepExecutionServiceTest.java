package pl.projektgrupowy.logistics.tracking.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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
import pl.projektgrupowy.logistics.planning.RoutePlanDirectory;
import pl.projektgrupowy.logistics.planning.RouteStepSummary;
import pl.projektgrupowy.logistics.tracking.TripId;
import pl.projektgrupowy.logistics.tracking.TripStepCompleted;
import pl.projektgrupowy.logistics.tracking.TripStepStarted;

@ExtendWith(MockitoExtension.class)
class TripStepExecutionServiceTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-10T08:00:00Z");
    private static final Instant TRIP_STARTED_AT = Instant.parse("2026-12-10T08:30:00Z");
    private static final Instant FIXED_NOW = Instant.parse("2026-12-10T09:15:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

    private static final UUID TRIP_ID = UUID.fromString("6d5f7c11-22e3-44a5-8899-aabbccddeeff");
    private static final UUID ASSIGNMENT_ID = UUID.fromString("b6a0a5d4-c3f2-4c2b-9f8a-6c8c0f1a2b3c");
    private static final UUID ROUTE_ID = UUID.fromString("8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11");
    private static final UUID DRIVER_ID = UUID.fromString("7ad5bb8c-55f8-44b2-8a3d-1d3e2e7e5d10");

    private static final UUID STEP_1_SEG_ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID STEP_2_STOP_ID = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID STEP_3_SEG_ID = UUID.fromString("33333333-3333-4333-8333-333333333333");

    @Mock
    private TripExecutionRepository tripExecutionRepository;

    @Mock
    private TripStepExecutionRepository tripStepExecutionRepository;

    @Mock
    private RouteAssignmentDirectory routeAssignmentDirectory;

    @Mock
    private RoutePlanDirectory routePlanDirectory;

    @Mock
    private CurrentParticipant currentParticipant;

    @Mock
    private ParticipantDirectory participantDirectory;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private TripStepExecutionService service;

    @BeforeEach
    void setUp() {
        service = new TripStepExecutionService(
                tripExecutionRepository,
                tripStepExecutionRepository,
                routeAssignmentDirectory,
                routePlanDirectory,
                currentParticipant,
                participantDirectory,
                eventPublisher,
                FIXED_CLOCK);
    }

    @Nested
    class SequentialLifecycle {

        @Test
        void shouldStartAndFinishStepsSequentiallyAndPublishEvents_whenFollowingSegmentStopSegmentOrder() {
            // given
            TripExecutionEntity trip = inProgressTrip();
            TripStepExecutionEntity step1 = plannedStep(STEP_1_SEG_ID);
            TripStepExecutionEntity step2 = plannedStep(STEP_2_STOP_ID);
            TripStepExecutionEntity step3 = plannedStep(STEP_3_SEG_ID);

            stubContext(trip, List.of(step1, step2, step3), "driver-1", DRIVER_ID);
            when(tripStepExecutionRepository.save(any(TripStepExecutionEntity.class)))
                    .thenAnswer(inv -> inv.getArgument(0));

            // when: start & finish step 1 (SEGMENT)
            TripStepExecutionResponse started1 = service.startStep(TRIP_ID, STEP_1_SEG_ID);
            TripStepExecutionResponse finished1 = service.finishStep(TRIP_ID, STEP_1_SEG_ID);

            // then
            assertThat(started1.status()).isEqualTo(TripExecutionStatus.IN_PROGRESS);
            assertThat(started1.startedAt()).isEqualTo(FIXED_NOW);
            assertThat(started1.completedAt()).isNull();
            assertThat(finished1.status()).isEqualTo(TripExecutionStatus.COMPLETED);
            assertThat(finished1.startedAt()).isEqualTo(FIXED_NOW);
            assertThat(finished1.completedAt()).isEqualTo(FIXED_NOW);
            verify(eventPublisher)
                    .publishEvent(new TripStepStarted(
                            new TripId(TRIP_ID), STEP_1_SEG_ID, "SEGMENT", new ParticipantId(DRIVER_ID), FIXED_NOW));
            verify(eventPublisher)
                    .publishEvent(new TripStepCompleted(
                            new TripId(TRIP_ID), STEP_1_SEG_ID, "SEGMENT", new ParticipantId(DRIVER_ID), FIXED_NOW));

            // when: start & finish step 2 (STOP)
            TripStepExecutionResponse started2 = service.startStep(TRIP_ID, STEP_2_STOP_ID);
            TripStepExecutionResponse finished2 = service.finishStep(TRIP_ID, STEP_2_STOP_ID);

            // then
            assertThat(started2.status()).isEqualTo(TripExecutionStatus.IN_PROGRESS);
            assertThat(finished2.status()).isEqualTo(TripExecutionStatus.COMPLETED);
            verify(eventPublisher)
                    .publishEvent(new TripStepStarted(
                            new TripId(TRIP_ID), STEP_2_STOP_ID, "STOP", new ParticipantId(DRIVER_ID), FIXED_NOW));
            verify(eventPublisher)
                    .publishEvent(new TripStepCompleted(
                            new TripId(TRIP_ID), STEP_2_STOP_ID, "STOP", new ParticipantId(DRIVER_ID), FIXED_NOW));

            // when: start & finish step 3 (SEGMENT)
            TripStepExecutionResponse started3 = service.startStep(TRIP_ID, STEP_3_SEG_ID);
            TripStepExecutionResponse finished3 = service.finishStep(TRIP_ID, STEP_3_SEG_ID);

            // then
            assertThat(started3.status()).isEqualTo(TripExecutionStatus.IN_PROGRESS);
            assertThat(finished3.status()).isEqualTo(TripExecutionStatus.COMPLETED);
            verify(eventPublisher)
                    .publishEvent(new TripStepStarted(
                            new TripId(TRIP_ID), STEP_3_SEG_ID, "SEGMENT", new ParticipantId(DRIVER_ID), FIXED_NOW));
            verify(eventPublisher)
                    .publishEvent(new TripStepCompleted(
                            new TripId(TRIP_ID), STEP_3_SEG_ID, "SEGMENT", new ParticipantId(DRIVER_ID), FIXED_NOW));
        }
    }

    @Nested
    class ConflictRules {

        @Test
        void shouldThrowConflict_whenStartingStepOutOfOrderBeforePreviousStepCompleted() {
            // given: step 1 is still PLANNED
            TripExecutionEntity trip = inProgressTrip();
            stubContext(
                    trip,
                    List.of(plannedStep(STEP_1_SEG_ID), plannedStep(STEP_2_STOP_ID), plannedStep(STEP_3_SEG_ID)),
                    "driver-1",
                    DRIVER_ID);

            // when & then
            assertThatThrownBy(() -> service.startStep(TRIP_ID, STEP_2_STOP_ID))
                    .isInstanceOf(TripExecutionConflictException.class);
            verifyNoInteractions(eventPublisher);
        }

        @Test
        void shouldThrowConflict_whenStartingSecondStepWhileAnotherStepIsInProgress() {
            // given: step 1 is IN_PROGRESS
            TripExecutionEntity trip = inProgressTrip();
            TripStepExecutionEntity step1InProgress = new TripStepExecutionEntity(
                    UUID.randomUUID(), TRIP_ID, STEP_1_SEG_ID, TripExecutionStatus.IN_PROGRESS, TRIP_STARTED_AT, null);
            stubContext(
                    trip,
                    List.of(step1InProgress, plannedStep(STEP_2_STOP_ID), plannedStep(STEP_3_SEG_ID)),
                    "driver-1",
                    DRIVER_ID);

            // when & then
            assertThatThrownBy(() -> service.startStep(TRIP_ID, STEP_2_STOP_ID))
                    .isInstanceOf(TripExecutionConflictException.class);
            verifyNoInteractions(eventPublisher);
        }

        @ParameterizedTest(name = "cannot start step in status {0}")
        @EnumSource(
                value = TripExecutionStatus.class,
                names = {"IN_PROGRESS", "COMPLETED"})
        void shouldThrowConflict_whenStartingStepNotInPlannedStatus(TripExecutionStatus status) {
            // given
            TripExecutionEntity trip = inProgressTrip();
            Instant completedAt = status == TripExecutionStatus.COMPLETED ? FIXED_NOW : null;
            TripStepExecutionEntity step1 = new TripStepExecutionEntity(
                    UUID.randomUUID(), TRIP_ID, STEP_1_SEG_ID, status, TRIP_STARTED_AT, completedAt);
            stubContext(
                    trip,
                    List.of(step1, plannedStep(STEP_2_STOP_ID), plannedStep(STEP_3_SEG_ID)),
                    "driver-1",
                    DRIVER_ID);

            // when & then
            assertThatThrownBy(() -> service.startStep(TRIP_ID, STEP_1_SEG_ID))
                    .isInstanceOf(TripExecutionConflictException.class);
            verifyNoInteractions(eventPublisher);
        }

        @ParameterizedTest(name = "cannot finish step in status {0}")
        @EnumSource(
                value = TripExecutionStatus.class,
                names = {"PLANNED", "COMPLETED"})
        void shouldThrowConflict_whenFinishingStepNotInProgress(TripExecutionStatus status) {
            // given
            TripExecutionEntity trip = inProgressTrip();
            Instant startedAt = status == TripExecutionStatus.COMPLETED ? TRIP_STARTED_AT : null;
            Instant completedAt = status == TripExecutionStatus.COMPLETED ? FIXED_NOW : null;
            TripStepExecutionEntity step1 = new TripStepExecutionEntity(
                    UUID.randomUUID(), TRIP_ID, STEP_1_SEG_ID, status, startedAt, completedAt);
            stubContext(
                    trip,
                    List.of(step1, plannedStep(STEP_2_STOP_ID), plannedStep(STEP_3_SEG_ID)),
                    "driver-1",
                    DRIVER_ID);

            // when & then
            assertThatThrownBy(() -> service.finishStep(TRIP_ID, STEP_1_SEG_ID))
                    .isInstanceOf(TripExecutionConflictException.class);
            verifyNoInteractions(eventPublisher);
        }

        @ParameterizedTest(name = "cannot update step when trip status is {0}")
        @EnumSource(
                value = TripExecutionStatus.class,
                names = {"PLANNED", "COMPLETED"})
        void shouldThrowConflict_whenTripIsNotInProgress(TripExecutionStatus tripStatus) {
            // given
            Instant startedAt = tripStatus == TripExecutionStatus.COMPLETED ? TRIP_STARTED_AT : null;
            Instant completedAt = tripStatus == TripExecutionStatus.COMPLETED ? FIXED_NOW : null;
            TripExecutionEntity trip =
                    new TripExecutionEntity(TRIP_ID, ASSIGNMENT_ID, tripStatus, startedAt, completedAt, CREATED_AT);
            when(tripExecutionRepository.findByIdForUpdate(TRIP_ID)).thenReturn(Optional.of(trip));
            when(routeAssignmentDirectory.findById(ASSIGNMENT_ID)).thenReturn(Optional.of(activeAssignment()));
            when(currentParticipant.get())
                    .thenReturn(new AuthenticatedParticipant("driver-1", Set.of(ParticipantRole.DRIVER)));
            when(participantDirectory.findIdByKeycloakSubject("driver-1"))
                    .thenReturn(Optional.of(new ParticipantId(DRIVER_ID)));

            // when & then
            assertThatThrownBy(() -> service.startStep(TRIP_ID, STEP_1_SEG_ID))
                    .isInstanceOf(TripExecutionConflictException.class);
            assertThatThrownBy(() -> service.finishStep(TRIP_ID, STEP_1_SEG_ID))
                    .isInstanceOf(TripExecutionConflictException.class);
            verifyNoInteractions(eventPublisher);
        }
    }

    @Nested
    class OwnershipAndNotFound {

        @Test
        void shouldThrowNotFound_whenTripDoesNotExist() {
            // given
            when(tripExecutionRepository.findByIdForUpdate(TRIP_ID)).thenReturn(Optional.empty());

            // when & then
            assertThatThrownBy(() -> service.startStep(TRIP_ID, STEP_1_SEG_ID))
                    .isInstanceOf(TripExecutionNotFoundException.class);
            verifyNoInteractions(eventPublisher);
        }

        @Test
        void shouldThrowStepNotFound_whenStepDoesNotBelongToTripRoute() {
            // given
            UUID unknownStepId = UUID.randomUUID();
            TripExecutionEntity trip = inProgressTrip();
            stubContext(
                    trip,
                    List.of(plannedStep(STEP_1_SEG_ID), plannedStep(STEP_2_STOP_ID), plannedStep(STEP_3_SEG_ID)),
                    "driver-1",
                    DRIVER_ID);

            // when & then
            assertThatThrownBy(() -> service.startStep(TRIP_ID, unknownStepId))
                    .isInstanceOf(TripStepNotFoundException.class);
            verifyNoInteractions(eventPublisher);
        }

        @Test
        void shouldThrowAccessDenied_whenDifferentDriverAttemptsToStartStep() {
            // given
            TripExecutionEntity trip = inProgressTrip();
            UUID otherDriverId = UUID.randomUUID();
            when(tripExecutionRepository.findByIdForUpdate(TRIP_ID)).thenReturn(Optional.of(trip));
            when(routeAssignmentDirectory.findById(ASSIGNMENT_ID)).thenReturn(Optional.of(activeAssignment()));
            when(currentParticipant.get())
                    .thenReturn(new AuthenticatedParticipant("driver-2", Set.of(ParticipantRole.DRIVER)));
            when(participantDirectory.findIdByKeycloakSubject("driver-2"))
                    .thenReturn(Optional.of(new ParticipantId(otherDriverId)));

            // when & then
            assertThatThrownBy(() -> service.startStep(TRIP_ID, STEP_1_SEG_ID))
                    .isInstanceOf(TripExecutionAccessDeniedException.class);
            verifyNoInteractions(eventPublisher);
        }
    }

    private void stubContext(
            TripExecutionEntity trip,
            List<TripStepExecutionEntity> executions,
            String subject,
            UUID callerParticipantId) {
        when(tripExecutionRepository.findByIdForUpdate(trip.getId())).thenReturn(Optional.of(trip));
        when(routeAssignmentDirectory.findById(trip.getRouteAssignmentId()))
                .thenReturn(Optional.of(activeAssignment()));
        when(currentParticipant.get())
                .thenReturn(new AuthenticatedParticipant(subject, Set.of(ParticipantRole.DRIVER)));
        when(participantDirectory.findIdByKeycloakSubject(subject))
                .thenReturn(Optional.of(new ParticipantId(callerParticipantId)));
        when(routePlanDirectory.findStepsByRouteId(new RouteId(ROUTE_ID))).thenReturn(orderedRouteSteps());
        when(tripStepExecutionRepository.findByTripExecutionId(trip.getId())).thenReturn(executions);
    }

    private static TripExecutionEntity inProgressTrip() {
        return new TripExecutionEntity(
                TRIP_ID, ASSIGNMENT_ID, TripExecutionStatus.IN_PROGRESS, TRIP_STARTED_AT, null, CREATED_AT);
    }

    private static TripStepExecutionEntity plannedStep(UUID routeStepId) {
        return new TripStepExecutionEntity(
                UUID.randomUUID(), TRIP_ID, routeStepId, TripExecutionStatus.PLANNED, null, null);
    }

    private static RouteAssignmentSummary activeAssignment() {
        return new RouteAssignmentSummary(
                ASSIGNMENT_ID, new RouteId(ROUTE_ID), new ParticipantId(DRIVER_ID), CREATED_AT, null);
    }

    private static List<RouteStepSummary> orderedRouteSteps() {
        return List.of(
                new RouteStepSummary(
                        STEP_1_SEG_ID,
                        1,
                        "SEGMENT",
                        new BigDecimal("150000.00"),
                        10800,
                        TRIP_STARTED_AT,
                        Instant.parse("2026-12-10T11:30:00Z"),
                        null,
                        null,
                        54.352,
                        18.6466,
                        51.7592,
                        19.455),
                new RouteStepSummary(
                        STEP_2_STOP_ID,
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
                        STEP_3_SEG_ID,
                        3,
                        "SEGMENT",
                        new BigDecimal("120000.00"),
                        8640,
                        Instant.parse("2026-12-10T12:00:00Z"),
                        Instant.parse("2026-12-10T14:24:00Z"),
                        null,
                        null,
                        51.7592,
                        19.455,
                        52.2297,
                        21.0122));
    }
}
