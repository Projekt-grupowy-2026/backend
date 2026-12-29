package pl.projektgrupowy.logistics.tracking.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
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
import pl.projektgrupowy.logistics.tracking.TripCompleted;
import pl.projektgrupowy.logistics.tracking.TripId;
import pl.projektgrupowy.logistics.tracking.TripStarted;

@ExtendWith(MockitoExtension.class)
class TripExecutionServiceTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-10T08:15:00Z");
    private static final Instant STARTED_AT = Instant.parse("2026-12-10T08:30:00Z");
    private static final Instant FIXED_NOW = Instant.parse("2026-12-10T14:25:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

    @Mock
    private TripExecutionRepository tripExecutionRepository;

    @Mock
    private TripStepExecutionRepository tripStepExecutionRepository;

    @Mock
    private RouteAssignmentDirectory routeAssignmentDirectory;

    @Mock
    private CurrentParticipant currentParticipant;

    @Mock
    private ParticipantDirectory participantDirectory;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private TripExecutionService service;

    @BeforeEach
    void setUp() {
        service = new TripExecutionService(
                tripExecutionRepository,
                tripStepExecutionRepository,
                routeAssignmentDirectory,
                currentParticipant,
                participantDirectory,
                eventPublisher,
                FIXED_CLOCK);
    }

    @Nested
    class StartTrip {

        @Test
        void shouldTransitionToInProgressAndPublishTripStarted_whenTripIsPlannedAndOwnedByDriver() {
            // given
            UUID tripId = UUID.randomUUID();
            UUID assignmentId = UUID.randomUUID();
            UUID routeId = UUID.randomUUID();
            UUID driverId = UUID.randomUUID();

            TripExecutionEntity trip =
                    new TripExecutionEntity(tripId, assignmentId, TripExecutionStatus.PLANNED, null, null, CREATED_AT);
            RouteAssignmentSummary assignment = activeAssignment(assignmentId, routeId, driverId);

            stubTripAndOwner(trip, assignment, "driver-1", driverId);
            when(tripExecutionRepository.save(any(TripExecutionEntity.class))).thenAnswer(inv -> inv.getArgument(0));

            // when
            TripExecutionResponse response = service.startTrip(tripId);

            // then
            assertThat(response.id()).isEqualTo(tripId);
            assertThat(response.assignmentId()).isEqualTo(assignmentId);
            assertThat(response.routePlanId()).isEqualTo(routeId);
            assertThat(response.status()).isEqualTo(TripExecutionStatus.IN_PROGRESS);
            assertThat(response.startedAt()).isEqualTo(FIXED_NOW);
            assertThat(response.completedAt()).isNull();
            verify(eventPublisher)
                    .publishEvent(new TripStarted(
                            new TripId(tripId), new RouteId(routeId), new ParticipantId(driverId), FIXED_NOW));
        }

        @ParameterizedTest(name = "cannot start from {0}")
        @EnumSource(
                value = TripExecutionStatus.class,
                names = {"IN_PROGRESS", "COMPLETED"})
        void shouldThrowConflict_whenStartingTripNotInPlannedStatus(TripExecutionStatus status) {
            // given
            UUID tripId = UUID.randomUUID();
            UUID assignmentId = UUID.randomUUID();
            UUID routeId = UUID.randomUUID();
            UUID driverId = UUID.randomUUID();

            Instant completedAt = status == TripExecutionStatus.COMPLETED ? FIXED_NOW : null;
            TripExecutionEntity trip =
                    new TripExecutionEntity(tripId, assignmentId, status, STARTED_AT, completedAt, CREATED_AT);
            stubTripAndOwner(trip, activeAssignment(assignmentId, routeId, driverId), "driver-1", driverId);

            // when & then
            assertThatThrownBy(() -> service.startTrip(tripId)).isInstanceOf(TripExecutionConflictException.class);
            verifyNoInteractions(eventPublisher);
        }

        @Test
        void shouldThrowConflict_whenStartingTripForRevokedAssignment() {
            // given
            UUID tripId = UUID.randomUUID();
            UUID assignmentId = UUID.randomUUID();
            UUID routeId = UUID.randomUUID();
            UUID driverId = UUID.randomUUID();

            TripExecutionEntity trip =
                    new TripExecutionEntity(tripId, assignmentId, TripExecutionStatus.PLANNED, null, null, CREATED_AT);
            RouteAssignmentSummary revokedAssignment = new RouteAssignmentSummary(
                    assignmentId,
                    new RouteId(routeId),
                    new ParticipantId(driverId),
                    CREATED_AT,
                    Instant.parse("2026-12-10T08:20:00Z"));
            stubTripAndOwner(trip, revokedAssignment, "driver-1", driverId);

            // when & then
            assertThatThrownBy(() -> service.startTrip(tripId)).isInstanceOf(TripExecutionConflictException.class);
            verifyNoInteractions(eventPublisher);
        }

        @Test
        void shouldThrowAccessDenied_whenDifferentDriverAttemptsToStartTrip() {
            // given
            UUID tripId = UUID.randomUUID();
            UUID assignmentId = UUID.randomUUID();
            UUID routeId = UUID.randomUUID();
            UUID assignedDriverId = UUID.randomUUID();
            UUID otherDriverId = UUID.randomUUID();

            TripExecutionEntity trip =
                    new TripExecutionEntity(tripId, assignmentId, TripExecutionStatus.PLANNED, null, null, CREATED_AT);
            stubTripAndOwner(
                    trip, activeAssignment(assignmentId, routeId, assignedDriverId), "driver-2", otherDriverId);

            // when & then
            assertThatThrownBy(() -> service.startTrip(tripId)).isInstanceOf(TripExecutionAccessDeniedException.class);
            verifyNoInteractions(eventPublisher);
        }

        @Test
        void shouldThrowAccessDenied_whenCallerHasNoParticipantRecord() {
            // given
            UUID tripId = UUID.randomUUID();
            UUID assignmentId = UUID.randomUUID();
            UUID routeId = UUID.randomUUID();
            UUID assignedDriverId = UUID.randomUUID();

            TripExecutionEntity trip =
                    new TripExecutionEntity(tripId, assignmentId, TripExecutionStatus.PLANNED, null, null, CREATED_AT);
            when(tripExecutionRepository.findByIdForUpdate(tripId)).thenReturn(Optional.of(trip));
            when(routeAssignmentDirectory.findById(assignmentId))
                    .thenReturn(Optional.of(activeAssignment(assignmentId, routeId, assignedDriverId)));
            when(currentParticipant.get())
                    .thenReturn(new AuthenticatedParticipant("unknown-driver", Set.of(ParticipantRole.DRIVER)));
            when(participantDirectory.findIdByKeycloakSubject("unknown-driver")).thenReturn(Optional.empty());

            // when & then
            assertThatThrownBy(() -> service.startTrip(tripId)).isInstanceOf(TripExecutionAccessDeniedException.class);
            verifyNoInteractions(eventPublisher);
        }

        @Test
        void shouldThrowNotFound_whenStartingUnknownTrip() {
            // given
            UUID tripId = UUID.randomUUID();
            when(tripExecutionRepository.findByIdForUpdate(tripId)).thenReturn(Optional.empty());

            // when & then
            assertThatThrownBy(() -> service.startTrip(tripId)).isInstanceOf(TripExecutionNotFoundException.class);
            verifyNoInteractions(eventPublisher);
        }
    }

    @Nested
    class FinishTrip {

        @Test
        void shouldTransitionToCompletedAndPublishTripCompleted_whenTripIsInProgressAndOwnedByDriver() {
            // given
            UUID tripId = UUID.randomUUID();
            UUID assignmentId = UUID.randomUUID();
            UUID routeId = UUID.randomUUID();
            UUID driverId = UUID.randomUUID();

            TripExecutionEntity trip = new TripExecutionEntity(
                    tripId, assignmentId, TripExecutionStatus.IN_PROGRESS, STARTED_AT, null, CREATED_AT);
            stubTripAndOwner(trip, activeAssignment(assignmentId, routeId, driverId), "driver-1", driverId);
            when(tripStepExecutionRepository.existsByTripExecutionIdAndStatusNot(tripId, TripExecutionStatus.COMPLETED))
                    .thenReturn(false);
            when(tripExecutionRepository.save(any(TripExecutionEntity.class))).thenAnswer(inv -> inv.getArgument(0));

            // when
            TripExecutionResponse response = service.finishTrip(tripId);

            // then
            assertThat(response.id()).isEqualTo(tripId);
            assertThat(response.assignmentId()).isEqualTo(assignmentId);
            assertThat(response.routePlanId()).isEqualTo(routeId);
            assertThat(response.status()).isEqualTo(TripExecutionStatus.COMPLETED);
            assertThat(response.startedAt()).isEqualTo(STARTED_AT);
            assertThat(response.completedAt()).isEqualTo(FIXED_NOW);
            verify(eventPublisher)
                    .publishEvent(new TripCompleted(
                            new TripId(tripId), new RouteId(routeId), new ParticipantId(driverId), FIXED_NOW));
        }

        @Test
        void shouldAllowFinishingInProgressTrip_whenAssignmentWasRevokedAfterStart() {
            // given
            UUID tripId = UUID.randomUUID();
            UUID assignmentId = UUID.randomUUID();
            UUID routeId = UUID.randomUUID();
            UUID driverId = UUID.randomUUID();

            TripExecutionEntity trip = new TripExecutionEntity(
                    tripId, assignmentId, TripExecutionStatus.IN_PROGRESS, STARTED_AT, null, CREATED_AT);
            RouteAssignmentSummary revokedAssignment = new RouteAssignmentSummary(
                    assignmentId,
                    new RouteId(routeId),
                    new ParticipantId(driverId),
                    CREATED_AT,
                    Instant.parse("2026-12-10T09:00:00Z"));
            stubTripAndOwner(trip, revokedAssignment, "driver-1", driverId);
            when(tripStepExecutionRepository.existsByTripExecutionIdAndStatusNot(tripId, TripExecutionStatus.COMPLETED))
                    .thenReturn(false);
            when(tripExecutionRepository.save(any(TripExecutionEntity.class))).thenAnswer(inv -> inv.getArgument(0));

            // when
            TripExecutionResponse response = service.finishTrip(tripId);

            // then
            assertThat(response.status()).isEqualTo(TripExecutionStatus.COMPLETED);
            assertThat(response.completedAt()).isEqualTo(FIXED_NOW);
            verify(eventPublisher)
                    .publishEvent(new TripCompleted(
                            new TripId(tripId), new RouteId(routeId), new ParticipantId(driverId), FIXED_NOW));
        }

        @ParameterizedTest(name = "cannot finish from {0}")
        @EnumSource(
                value = TripExecutionStatus.class,
                names = {"PLANNED", "COMPLETED"})
        void shouldThrowConflict_whenFinishingTripNotInProgress(TripExecutionStatus status) {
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

            // when & then
            assertThatThrownBy(() -> service.finishTrip(tripId)).isInstanceOf(TripExecutionConflictException.class);
            verifyNoInteractions(eventPublisher);
        }

        @Test
        void shouldThrowConflict_whenFinishingTripWithIncompleteSteps() {
            // given
            UUID tripId = UUID.randomUUID();
            UUID assignmentId = UUID.randomUUID();
            UUID routeId = UUID.randomUUID();
            UUID driverId = UUID.randomUUID();

            TripExecutionEntity trip = new TripExecutionEntity(
                    tripId, assignmentId, TripExecutionStatus.IN_PROGRESS, STARTED_AT, null, CREATED_AT);
            stubTripAndOwner(trip, activeAssignment(assignmentId, routeId, driverId), "driver-1", driverId);
            when(tripStepExecutionRepository.existsByTripExecutionIdAndStatusNot(tripId, TripExecutionStatus.COMPLETED))
                    .thenReturn(true);

            // when & then
            assertThatThrownBy(() -> service.finishTrip(tripId)).isInstanceOf(TripExecutionConflictException.class);
            verifyNoInteractions(eventPublisher);
        }

        @Test
        void shouldThrowAccessDenied_whenDifferentDriverAttemptsToFinishTrip() {
            // given
            UUID tripId = UUID.randomUUID();
            UUID assignmentId = UUID.randomUUID();
            UUID routeId = UUID.randomUUID();
            UUID assignedDriverId = UUID.randomUUID();
            UUID otherDriverId = UUID.randomUUID();

            TripExecutionEntity trip = new TripExecutionEntity(
                    tripId, assignmentId, TripExecutionStatus.IN_PROGRESS, STARTED_AT, null, CREATED_AT);
            stubTripAndOwner(
                    trip, activeAssignment(assignmentId, routeId, assignedDriverId), "driver-2", otherDriverId);

            // when & then
            assertThatThrownBy(() -> service.finishTrip(tripId)).isInstanceOf(TripExecutionAccessDeniedException.class);
            verifyNoInteractions(eventPublisher);
        }

        @Test
        void shouldThrowNotFound_whenFinishingUnknownTrip() {
            // given
            UUID tripId = UUID.randomUUID();
            when(tripExecutionRepository.findByIdForUpdate(tripId)).thenReturn(Optional.empty());

            // when & then
            assertThatThrownBy(() -> service.finishTrip(tripId)).isInstanceOf(TripExecutionNotFoundException.class);
            verifyNoInteractions(eventPublisher);
        }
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
}
