package pl.projektgrupowy.logistics.eta.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import pl.projektgrupowy.logistics.planning.RouteId;
import pl.projektgrupowy.logistics.planning.RouteStepSummary;
import pl.projektgrupowy.logistics.tracking.TripId;
import pl.projektgrupowy.logistics.tracking.TripStepTrackingSnapshot;
import pl.projektgrupowy.logistics.tracking.TripTrackingSnapshot;
import pl.projektgrupowy.logistics.tracking.VehiclePositionSnapshot;

class EtaCalculatorTest {

    private static final Instant NOW = Instant.parse("2026-12-10T09:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final UUID TRIP_ID = UUID.fromString("6d5f7c11-22e3-44a5-8899-aabbccddeeff");
    private static final UUID ROUTE_ID = UUID.fromString("8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11");
    private static final UUID SEG_1_ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID STOP_ID = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID SEG_2_ID = UUID.fromString("33333333-3333-4333-8333-333333333333");

    private StubDistanceCalculator distanceCalculator;
    private EtaCalculator calculator;

    @BeforeEach
    void setUp() {
        distanceCalculator = new StubDistanceCalculator(5000.0, 500.0);
        calculator = new EtaCalculator(distanceCalculator, EtaProperties.defaults());
    }

    @Nested
    class SpeedAndFreshness {

        @Test
        void shouldUseMeasuredSpeed_whenGpsSampleIsFreshAndAboveMinimumSpeed() {
            // given: 72 km/h = 20 m/s over 5000 m remaining -> 250 s
            RouteStepSummary seg = segmentStep(SEG_1_ID, 1, "10000.00", 720, NOW.plusSeconds(300));
            TripTrackingSnapshot trip = inProgressTrip(
                    List.of(stepSnapshot(SEG_1_ID, "IN_PROGRESS", NOW.minusSeconds(60))),
                    position(72.0, NOW.minusSeconds(10), "ENABLED"));

            // when
            List<CalculatedStepEta> results = calculator.calculate(trip, List.of(seg), FIXED_CLOCK.instant());

            // then
            assertThat(results)
                    .containsExactly(new CalculatedStepEta(
                            TRIP_ID, SEG_1_ID, NOW.plusSeconds(250), 0, DelayStatus.ON_TIME, NOW));
        }

        @Test
        void shouldUsePlannedSpeed_whenMeasuredSpeedEqualsMinimumThreshold() {
            // given: 5.0 km/h is not strictly > 5.0; planned speed = 10000 / 720 * 3.6 = 50 km/h -> 5000 m in 360 s
            RouteStepSummary seg = segmentStep(SEG_1_ID, 1, "10000.00", 720, NOW.plusSeconds(400));
            TripTrackingSnapshot trip = inProgressTrip(
                    List.of(stepSnapshot(SEG_1_ID, "IN_PROGRESS", NOW.minusSeconds(60))),
                    position(5.0, NOW.minusSeconds(5), "ENABLED"));

            // when
            List<CalculatedStepEta> results = calculator.calculate(trip, List.of(seg), FIXED_CLOCK.instant());

            // then
            assertThat(results)
                    .containsExactly(new CalculatedStepEta(
                            TRIP_ID, SEG_1_ID, NOW.plusSeconds(360), 0, DelayStatus.ON_TIME, NOW));
        }

        @Test
        void shouldUsePlannedSpeedWithLastKnownPosition_whenGpsSampleIsStale() {
            // given: age = 31s > 30s freshness threshold, remaining distance still anchored at 5000 m
            RouteStepSummary seg = segmentStep(SEG_1_ID, 1, "10000.00", 720, NOW.plusSeconds(400));
            TripTrackingSnapshot trip = inProgressTrip(
                    List.of(stepSnapshot(SEG_1_ID, "IN_PROGRESS", NOW.minusSeconds(120))),
                    position(100.0, NOW.minusSeconds(31), "ENABLED"));

            // when
            List<CalculatedStepEta> results = calculator.calculate(trip, List.of(seg), FIXED_CLOCK.instant());

            // then
            assertThat(results)
                    .containsExactly(new CalculatedStepEta(
                            TRIP_ID, SEG_1_ID, NOW.plusSeconds(360), 0, DelayStatus.ON_TIME, NOW));
        }

        @Test
        void shouldUsePlannedSpeedWithLastKnownPosition_whenSharingIsDisabled() {
            // given
            RouteStepSummary seg = segmentStep(SEG_1_ID, 1, "10000.00", 720, NOW.plusSeconds(400));
            TripTrackingSnapshot trip = inProgressTrip(
                    List.of(stepSnapshot(SEG_1_ID, "IN_PROGRESS", NOW.minusSeconds(60))),
                    position(100.0, NOW.minusSeconds(5), "DISABLED"));

            // when
            List<CalculatedStepEta> results = calculator.calculate(trip, List.of(seg), FIXED_CLOCK.instant());

            // then
            assertThat(results)
                    .containsExactly(new CalculatedStepEta(
                            TRIP_ID, SEG_1_ID, NOW.plusSeconds(360), 0, DelayStatus.ON_TIME, NOW));
        }

        @Test
        void shouldUseMeasuredSpeed_whenGpsAgeEqualsFreshnessThreshold() {
            // given: age = 30s == 30s freshness threshold -> still fresh, uses 72 km/h (20 m/s -> 250 s)
            RouteStepSummary seg = segmentStep(SEG_1_ID, 1, "10000.00", 720, NOW.plusSeconds(300));
            TripTrackingSnapshot trip = inProgressTrip(
                    List.of(stepSnapshot(SEG_1_ID, "IN_PROGRESS", NOW.minusSeconds(60))),
                    position(72.0, NOW.minusSeconds(30), "ENABLED"));

            // when
            List<CalculatedStepEta> results = calculator.calculate(trip, List.of(seg), FIXED_CLOCK.instant());

            // then
            assertThat(results)
                    .containsExactly(new CalculatedStepEta(
                            TRIP_ID, SEG_1_ID, NOW.plusSeconds(250), 0, DelayStatus.ON_TIME, NOW));
        }

        @Test
        void shouldUseMeasuredSpeed_whenRecordedAtEqualsFutureTimestampTolerance() {
            // given: recordedAt is +5s == +5s tolerance -> still fresh, uses 72 km/h (20 m/s -> 250 s)
            RouteStepSummary seg = segmentStep(SEG_1_ID, 1, "10000.00", 720, NOW.plusSeconds(300));
            TripTrackingSnapshot trip = inProgressTrip(
                    List.of(stepSnapshot(SEG_1_ID, "IN_PROGRESS", NOW.minusSeconds(60))),
                    position(72.0, NOW.plusSeconds(5), "ENABLED"));

            // when
            List<CalculatedStepEta> results = calculator.calculate(trip, List.of(seg), FIXED_CLOCK.instant());

            // then
            assertThat(results)
                    .containsExactly(new CalculatedStepEta(
                            TRIP_ID, SEG_1_ID, NOW.plusSeconds(250), 0, DelayStatus.ON_TIME, NOW));
        }

        @Test
        void shouldUsePlannedSpeed_whenRecordedAtIsBeyondFutureTimestampTolerance() {
            // given: recordedAt is +6s > +5s tolerance
            RouteStepSummary seg = segmentStep(SEG_1_ID, 1, "10000.00", 720, NOW.plusSeconds(400));
            TripTrackingSnapshot trip = inProgressTrip(
                    List.of(stepSnapshot(SEG_1_ID, "IN_PROGRESS", NOW.minusSeconds(60))),
                    position(120.0, NOW.plusSeconds(6), "ENABLED"));

            // when
            List<CalculatedStepEta> results = calculator.calculate(trip, List.of(seg), FIXED_CLOCK.instant());

            // then
            assertThat(results)
                    .containsExactly(new CalculatedStepEta(
                            TRIP_ID, SEG_1_ID, NOW.plusSeconds(360), 0, DelayStatus.ON_TIME, NOW));
        }

        @Test
        void shouldUseFullPlannedDistanceAndPlannedSpeed_whenNoGpsPositionExists() {
            // given: full 10000 m at planned 50 km/h -> 720 s
            RouteStepSummary seg = segmentStep(SEG_1_ID, 1, "10000.00", 720, NOW.plusSeconds(720));
            TripTrackingSnapshot trip =
                    inProgressTrip(List.of(stepSnapshot(SEG_1_ID, "IN_PROGRESS", NOW.minusSeconds(10))), null);

            // when
            List<CalculatedStepEta> results = calculator.calculate(trip, List.of(seg), FIXED_CLOCK.instant());

            // then
            assertThat(results)
                    .containsExactly(new CalculatedStepEta(
                            TRIP_ID, SEG_1_ID, NOW.plusSeconds(720), 0, DelayStatus.ON_TIME, NOW));
        }
    }

    @Nested
    class StopsAndRounding {

        @Test
        void shouldAddFullStopDurationImmediately_whenPlannedStopIsWithinArrivalRadius() {
            // given: vehicle is 80 m from stop (<= 100 m radius); stop duration 1800 s; seg2 = 10000 m in 720 s
            distanceCalculator = new StubDistanceCalculator(0.0, 80.0);
            calculator = new EtaCalculator(distanceCalculator, EtaProperties.defaults());

            RouteStepSummary seg1 = segmentStep(SEG_1_ID, 1, "10000.00", 720, NOW.minusSeconds(600));
            RouteStepSummary stop = stopStep(STOP_ID, 2, 1800, NOW);
            RouteStepSummary seg2 = segmentStep(SEG_2_ID, 3, "10000.00", 720, NOW.plusSeconds(2520));
            TripTrackingSnapshot trip = inProgressTrip(
                    List.of(
                            stepSnapshot(SEG_1_ID, "COMPLETED", NOW.minusSeconds(1200)),
                            stepSnapshot(STOP_ID, "PLANNED", null),
                            stepSnapshot(SEG_2_ID, "PLANNED", null)),
                    position(0.0, NOW.minusSeconds(5), "ENABLED"));

            // when
            List<CalculatedStepEta> results =
                    calculator.calculate(trip, List.of(seg1, stop, seg2), FIXED_CLOCK.instant());

            // then
            assertThat(results)
                    .containsExactly(
                            new CalculatedStepEta(TRIP_ID, SEG_1_ID, null, null, DelayStatus.NOT_APPLICABLE, NOW),
                            new CalculatedStepEta(TRIP_ID, STOP_ID, NOW, 0, DelayStatus.ON_TIME, NOW),
                            new CalculatedStepEta(
                                    TRIP_ID, SEG_2_ID, NOW.plusSeconds(2520), 0, DelayStatus.ON_TIME, NOW));
        }

        @Test
        void shouldNotAddStopDuration_whenPlannedStopIsFirstAndVehicleIsOutsideArrivalRadius() {
            // given: vehicle is 250 m from stop (> 100 m radius); stop duration 1800 s must not be added yet
            distanceCalculator = new StubDistanceCalculator(0.0, 250.0);
            calculator = new EtaCalculator(distanceCalculator, EtaProperties.defaults());

            RouteStepSummary seg1 = segmentStep(SEG_1_ID, 1, "10000.00", 720, NOW.minusSeconds(600));
            RouteStepSummary stop = stopStep(STOP_ID, 2, 1800, NOW);
            RouteStepSummary seg2 = segmentStep(SEG_2_ID, 3, "10000.00", 720, NOW.plusSeconds(720));
            TripTrackingSnapshot trip = inProgressTrip(
                    List.of(
                            stepSnapshot(SEG_1_ID, "COMPLETED", NOW.minusSeconds(1200)),
                            stepSnapshot(STOP_ID, "PLANNED", null),
                            stepSnapshot(SEG_2_ID, "PLANNED", null)),
                    position(0.0, NOW.minusSeconds(5), "ENABLED"));

            // when
            List<CalculatedStepEta> results =
                    calculator.calculate(trip, List.of(seg1, stop, seg2), FIXED_CLOCK.instant());

            // then
            assertThat(results)
                    .containsExactly(
                            new CalculatedStepEta(TRIP_ID, SEG_1_ID, null, null, DelayStatus.NOT_APPLICABLE, NOW),
                            new CalculatedStepEta(TRIP_ID, STOP_ID, NOW, 0, DelayStatus.ON_TIME, NOW),
                            new CalculatedStepEta(
                                    TRIP_ID, SEG_2_ID, NOW.plusSeconds(720), 0, DelayStatus.ON_TIME, NOW));
        }

        @Test
        void shouldAddOnlyRemainingStopDuration_whenStopIsInProgress() {
            // given: stop started 600 s ago with 1800 s planned -> 1200 s remaining; seg2 = 720 s -> total 1920 s
            RouteStepSummary seg1 = segmentStep(SEG_1_ID, 1, "10000.00", 720, NOW.minusSeconds(1200));
            RouteStepSummary stop = stopStep(STOP_ID, 2, 1800, NOW.minusSeconds(600));
            RouteStepSummary seg2 = segmentStep(SEG_2_ID, 3, "10000.00", 720, NOW.plusSeconds(1920));
            TripTrackingSnapshot trip = inProgressTrip(
                    List.of(
                            stepSnapshot(SEG_1_ID, "COMPLETED", NOW.minusSeconds(1800)),
                            stepSnapshot(STOP_ID, "IN_PROGRESS", NOW.minusSeconds(600)),
                            stepSnapshot(SEG_2_ID, "PLANNED", null)),
                    null);

            // when
            List<CalculatedStepEta> results =
                    calculator.calculate(trip, List.of(seg1, stop, seg2), FIXED_CLOCK.instant());

            // then
            assertThat(results)
                    .containsExactly(
                            new CalculatedStepEta(TRIP_ID, SEG_1_ID, null, null, DelayStatus.NOT_APPLICABLE, NOW),
                            new CalculatedStepEta(TRIP_ID, STOP_ID, null, null, DelayStatus.NOT_APPLICABLE, NOW),
                            new CalculatedStepEta(
                                    TRIP_ID, SEG_2_ID, NOW.plusSeconds(1920), 0, DelayStatus.ON_TIME, NOW));
        }

        @Test
        void shouldClampRemainingStopDurationToZero_whenInProgressStopExceededPlannedDuration() {
            // given
            RouteStepSummary stop = stopStep(STOP_ID, 1, 600, NOW.minusSeconds(900));
            RouteStepSummary seg2 = segmentStep(SEG_2_ID, 2, "10000.00", 720, NOW.plusSeconds(720));
            TripTrackingSnapshot trip = inProgressTrip(
                    List.of(
                            stepSnapshot(STOP_ID, "IN_PROGRESS", NOW.minusSeconds(900)),
                            stepSnapshot(SEG_2_ID, "PLANNED", null)),
                    null);

            // when
            List<CalculatedStepEta> results = calculator.calculate(trip, List.of(stop, seg2), FIXED_CLOCK.instant());

            // then
            assertThat(results.get(1).estimatedArrivalAt()).isEqualTo(NOW.plusSeconds(720));
        }

        @Test
        void shouldRoundToWholeSecondsOnlyAtEachStep_whenAccumulatingFractionalDrivingTimes() {
            // given: two segments of 14 m remaining at 36 km/h (10 m/s) -> 1.4 s each.
            // Rounding early would give 1 + 1 = 2 s; accumulating as double gives 2.8 s -> 3 s.
            distanceCalculator = new StubDistanceCalculator(14.0, 500.0);
            calculator = new EtaCalculator(distanceCalculator, EtaProperties.defaults());

            RouteStepSummary seg1 = segmentStep(SEG_1_ID, 1, "14.00", 2, NOW.plusSeconds(10));
            RouteStepSummary seg2 = segmentStep(SEG_2_ID, 2, "14.00", 2, NOW.plusSeconds(10));
            TripTrackingSnapshot trip = inProgressTrip(
                    List.of(stepSnapshot(SEG_1_ID, "IN_PROGRESS", NOW), stepSnapshot(SEG_2_ID, "PLANNED", null)),
                    position(36.0, NOW.minusSeconds(1), "ENABLED"));

            // when
            List<CalculatedStepEta> results = calculator.calculate(trip, List.of(seg1, seg2), FIXED_CLOCK.instant());

            // then
            assertThat(results.get(0).estimatedArrivalAt()).isEqualTo(NOW.plusSeconds(1));
            assertThat(results.get(1).estimatedArrivalAt()).isEqualTo(NOW.plusSeconds(3));
        }
    }

    @Nested
    class StatusAndDelayBoundaries {

        @ParameterizedTest(name = "{0}")
        @CsvSource({
            "exactly at +5m tolerance, 300, ON_TIME, 0",
            "1 second beyond +5m tolerance, 301, DELAYED, 5",
            "6 minutes late, 360, DELAYED, 6"
        })
        void shouldClassifyDelayToleranceBoundary(
                String description, long offsetSeconds, DelayStatus expectedStatus, int expectedMinutes) {
            // given: planned arrival offset so calculated ETA (now + 720s) is offsetSeconds after plannedArrivalAt
            Instant plannedArrival = NOW.plusSeconds(720 - offsetSeconds);
            RouteStepSummary seg = segmentStep(SEG_1_ID, 1, "10000.00", 720, plannedArrival);
            TripTrackingSnapshot trip = inProgressTrip(List.of(stepSnapshot(SEG_1_ID, "PLANNED", null)), null);

            // when
            List<CalculatedStepEta> results = calculator.calculate(trip, List.of(seg), FIXED_CLOCK.instant());

            // then
            assertThat(results)
                    .containsExactly(new CalculatedStepEta(
                            TRIP_ID, SEG_1_ID, NOW.plusSeconds(720), expectedMinutes, expectedStatus, NOW));
        }

        @Test
        void shouldReturnNotApplicableWithNullsForAllSteps_whenTripIsCompleted() {
            // given
            RouteStepSummary seg1 = segmentStep(SEG_1_ID, 1, "10000.00", 720, NOW);
            RouteStepSummary stop = stopStep(STOP_ID, 2, 1800, NOW);
            TripTrackingSnapshot trip = new TripTrackingSnapshot(
                    new TripId(TRIP_ID),
                    new RouteId(ROUTE_ID),
                    "COMPLETED",
                    NOW.minusSeconds(3600),
                    NOW,
                    List.of(),
                    null);

            // when
            List<CalculatedStepEta> results = calculator.calculate(trip, List.of(seg1, stop), FIXED_CLOCK.instant());

            // then
            assertThat(results)
                    .containsExactly(
                            new CalculatedStepEta(TRIP_ID, SEG_1_ID, null, null, DelayStatus.NOT_APPLICABLE, NOW),
                            new CalculatedStepEta(TRIP_ID, STOP_ID, null, null, DelayStatus.NOT_APPLICABLE, NOW));
        }

        @Test
        void shouldReturnUnknownWithNullsForAllSteps_whenTripIsPlanned() {
            // given
            RouteStepSummary seg1 = segmentStep(SEG_1_ID, 1, "10000.00", 720, NOW.plusSeconds(720));
            RouteStepSummary stop = stopStep(STOP_ID, 2, 1800, NOW.plusSeconds(720));
            TripTrackingSnapshot trip = new TripTrackingSnapshot(
                    new TripId(TRIP_ID), new RouteId(ROUTE_ID), "PLANNED", null, null, List.of(), null);

            // when
            List<CalculatedStepEta> results = calculator.calculate(trip, List.of(seg1, stop), FIXED_CLOCK.instant());

            // then
            assertThat(results)
                    .containsExactly(
                            new CalculatedStepEta(TRIP_ID, SEG_1_ID, null, null, DelayStatus.UNKNOWN, NOW),
                            new CalculatedStepEta(TRIP_ID, STOP_ID, null, null, DelayStatus.UNKNOWN, NOW));
        }

        @Test
        void shouldReturnUnknownWithNulls_whenPlannedArrivalAtIsMissing() {
            // given
            RouteStepSummary seg = segmentStep(SEG_1_ID, 1, "10000.00", 720, null);
            TripTrackingSnapshot trip = inProgressTrip(List.of(stepSnapshot(SEG_1_ID, "IN_PROGRESS", NOW)), null);

            // when
            List<CalculatedStepEta> results = calculator.calculate(trip, List.of(seg), FIXED_CLOCK.instant());

            // then
            assertThat(results)
                    .containsExactly(new CalculatedStepEta(TRIP_ID, SEG_1_ID, null, null, DelayStatus.UNKNOWN, NOW));
        }

        @Test
        void shouldMarkCurrentAndDownstreamStepsUnknown_whenPlannedSpeedCannotBeDerived() {
            // given
            RouteStepSummary seg1 = segmentStep(SEG_1_ID, 1, "10000.00", 0, NOW.plusSeconds(720));
            RouteStepSummary seg2 = segmentStep(SEG_2_ID, 2, "10000.00", 720, NOW.plusSeconds(1440));
            TripTrackingSnapshot trip = inProgressTrip(
                    List.of(stepSnapshot(SEG_1_ID, "IN_PROGRESS", NOW), stepSnapshot(SEG_2_ID, "PLANNED", null)), null);

            // when
            List<CalculatedStepEta> results = calculator.calculate(trip, List.of(seg1, seg2), FIXED_CLOCK.instant());

            // then
            assertThat(results)
                    .containsExactly(
                            new CalculatedStepEta(TRIP_ID, SEG_1_ID, null, null, DelayStatus.UNKNOWN, NOW),
                            new CalculatedStepEta(TRIP_ID, SEG_2_ID, null, null, DelayStatus.UNKNOWN, NOW));
        }
    }

    private static TripTrackingSnapshot inProgressTrip(
            List<TripStepTrackingSnapshot> steps, VehiclePositionSnapshot latestPosition) {
        return new TripTrackingSnapshot(
                new TripId(TRIP_ID),
                new RouteId(ROUTE_ID),
                "IN_PROGRESS",
                NOW.minusSeconds(600),
                null,
                steps,
                latestPosition);
    }

    private static TripStepTrackingSnapshot stepSnapshot(UUID stepId, String status, Instant startedAt) {
        return new TripStepTrackingSnapshot(stepId, status, startedAt, null);
    }

    private static VehiclePositionSnapshot position(double speedKmh, Instant recordedAt, String sharingState) {
        return new VehiclePositionSnapshot(54.352, 18.6466, speedKmh, recordedAt, sharingState);
    }

    private static RouteStepSummary segmentStep(
            UUID stepId, int sequenceNo, String distanceMeters, int durationSeconds, Instant plannedArrivalAt) {
        return new RouteStepSummary(
                stepId,
                sequenceNo,
                "SEGMENT",
                new BigDecimal(distanceMeters),
                durationSeconds,
                plannedArrivalAt != null ? plannedArrivalAt.minusSeconds(durationSeconds) : null,
                plannedArrivalAt,
                null,
                null,
                54.352,
                18.6466,
                52.2297,
                21.0122);
    }

    private static RouteStepSummary stopStep(
            UUID stepId, int sequenceNo, int durationSeconds, Instant plannedArrivalAt) {
        return new RouteStepSummary(
                stepId,
                sequenceNo,
                "STOP",
                null,
                durationSeconds,
                plannedArrivalAt,
                plannedArrivalAt,
                "Lodz warehouse",
                "UNLOADING",
                51.7592,
                19.455,
                51.7592,
                19.455);
    }

    private record StubDistanceCalculator(double remainingMeters, double pointDistanceMeters)
            implements DistanceCalculator {

        @Override
        public double remainingSegmentDistanceMeters(
                double vehicleLat,
                double vehicleLon,
                double segStartLat,
                double segStartLon,
                double segEndLat,
                double segEndLon) {
            return remainingMeters;
        }

        @Override
        public double distanceMeters(double lat1, double lon1, double lat2, double lon2) {
            return pointDistanceMeters;
        }
    }
}
