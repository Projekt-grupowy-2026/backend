package pl.projektgrupowy.logistics.eta.internal;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import pl.projektgrupowy.logistics.planning.RouteStepSummary;
import pl.projektgrupowy.logistics.tracking.TripStepTrackingSnapshot;
import pl.projektgrupowy.logistics.tracking.TripTrackingSnapshot;
import pl.projektgrupowy.logistics.tracking.VehiclePositionSnapshot;

class EtaCalculator {

    private final DistanceCalculator distanceCalculator;
    private final EtaProperties properties;

    EtaCalculator(DistanceCalculator distanceCalculator, EtaProperties properties) {
        this.distanceCalculator = Objects.requireNonNull(distanceCalculator, "distanceCalculator must not be null");
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
    }

    List<CalculatedStepEta> calculate(TripTrackingSnapshot trip, List<RouteStepSummary> orderedSteps, Instant now) {
        Objects.requireNonNull(trip, "trip must not be null");
        Objects.requireNonNull(orderedSteps, "orderedSteps must not be null");
        Objects.requireNonNull(now, "now must not be null");

        if (orderedSteps.isEmpty()) {
            return List.of();
        }

        List<RouteStepSummary> sortedSteps = orderedSteps.stream()
                .sorted(Comparator.comparingInt(RouteStepSummary::sequenceNo))
                .toList();
        UUID tripId = trip.tripId().value();

        if ("COMPLETED".equals(trip.status())) {
            return sortedSteps.stream()
                    .map(step -> emptyEta(tripId, step.stepId(), DelayStatus.NOT_APPLICABLE, now))
                    .toList();
        }
        if ("PLANNED".equals(trip.status())) {
            return sortedSteps.stream()
                    .map(step -> emptyEta(tripId, step.stepId(), DelayStatus.UNKNOWN, now))
                    .toList();
        }

        Map<UUID, TripStepTrackingSnapshot> executionsByStepId = trip.steps().stream()
                .collect(Collectors.toMap(TripStepTrackingSnapshot::routeStepId, Function.identity()));
        VehiclePositionSnapshot latestPosition = trip.latestPosition();
        Double freshSpeedKmh = resolveFreshMeasuredSpeedKmh(latestPosition, now);

        double cumulativeSeconds = 0.0;
        boolean anchored = false;
        boolean downstreamUnknown = false;

        List<CalculatedStepEta> results = new ArrayList<>(sortedSteps.size());
        for (RouteStepSummary step : sortedSteps) {
            TripStepTrackingSnapshot stepExec = executionsByStepId.get(step.stepId());
            String stepStatus = stepExec != null ? stepExec.status() : "PLANNED";

            if ("COMPLETED".equals(stepStatus)) {
                results.add(emptyEta(tripId, step.stepId(), DelayStatus.NOT_APPLICABLE, now));
                continue;
            }
            if (downstreamUnknown) {
                results.add(emptyEta(tripId, step.stepId(), DelayStatus.UNKNOWN, now));
                continue;
            }

            boolean isFirstNonCompletedStep = !anchored;
            anchored = true;

            if ("SEGMENT".equals(step.stepType())) {
                Double effectiveSpeedKmh = resolveEffectiveSpeedKmh(step, freshSpeedKmh);
                if (effectiveSpeedKmh == null) {
                    downstreamUnknown = true;
                    results.add(emptyEta(tripId, step.stepId(), DelayStatus.UNKNOWN, now));
                    continue;
                }

                Double remainingDistanceMeters =
                        resolveRemainingDistanceMeters(step, isFirstNonCompletedStep, latestPosition);
                if (remainingDistanceMeters == null) {
                    downstreamUnknown = true;
                    results.add(emptyEta(tripId, step.stepId(), DelayStatus.UNKNOWN, now));
                    continue;
                }

                double remainingDrivingSeconds = remainingDistanceMeters / (effectiveSpeedKmh / 3.6);
                if (!Double.isFinite(remainingDrivingSeconds)) {
                    downstreamUnknown = true;
                    results.add(emptyEta(tripId, step.stepId(), DelayStatus.UNKNOWN, now));
                    continue;
                }
                cumulativeSeconds += remainingDrivingSeconds;
                Instant etaInstant = roundToWholeSecond(now, cumulativeSeconds);
                results.add(evaluateEta(tripId, step.stepId(), etaInstant, step.plannedArrivalAt(), now));
            } else if ("STOP".equals(step.stepType())) {
                double plannedStopSeconds = step.plannedDurationSeconds() != null
                        ? Math.max(0.0, step.plannedDurationSeconds().doubleValue())
                        : 0.0;
                if ("IN_PROGRESS".equals(stepStatus)) {
                    double elapsedSeconds = stepExec.startedAt() != null
                            ? Math.max(
                                    0.0,
                                    Duration.between(stepExec.startedAt(), now).toMillis() / 1000.0)
                            : 0.0;
                    cumulativeSeconds += Math.max(0.0, plannedStopSeconds - elapsedSeconds);
                    results.add(emptyEta(tripId, step.stepId(), DelayStatus.NOT_APPLICABLE, now));
                } else {
                    Instant etaInstant;
                    if (isFirstNonCompletedStep && latestPosition != null) {
                        boolean atStop = distanceCalculator.distanceMeters(
                                        latestPosition.latitude(),
                                        latestPosition.longitude(),
                                        step.startLatitude(),
                                        step.startLongitude())
                                <= properties.stopArrivalRadiusMeters();
                        etaInstant = atStop ? roundToWholeSecond(now, 0.0) : roundToWholeSecond(now, cumulativeSeconds);
                        if (atStop) {
                            cumulativeSeconds += plannedStopSeconds;
                        }
                    } else {
                        etaInstant = roundToWholeSecond(now, cumulativeSeconds);
                        cumulativeSeconds += plannedStopSeconds;
                    }
                    results.add(evaluateEta(tripId, step.stepId(), etaInstant, step.plannedArrivalAt(), now));
                }
            } else {
                downstreamUnknown = true;
                results.add(emptyEta(tripId, step.stepId(), DelayStatus.UNKNOWN, now));
            }
        }
        return List.copyOf(results);
    }

    private Double resolveFreshMeasuredSpeedKmh(VehiclePositionSnapshot latestPosition, Instant now) {
        if (latestPosition == null || !"ENABLED".equals(latestPosition.sharingState())) {
            return null;
        }
        Instant recordedAt = latestPosition.recordedAt();
        if (recordedAt.isAfter(now.plus(properties.futureTimestampTolerance()))) {
            return null;
        }
        Duration age = Duration.between(recordedAt, now);
        if (age.compareTo(properties.gpsFreshnessThreshold()) > 0) {
            return null;
        }
        double speedKmh = latestPosition.speedKmh();
        if (!Double.isFinite(speedKmh) || speedKmh <= properties.minimumMeasuredSpeedKmh()) {
            return null;
        }
        return speedKmh;
    }

    private static Double resolveEffectiveSpeedKmh(RouteStepSummary step, Double freshSpeedKmh) {
        if (freshSpeedKmh != null) {
            return freshSpeedKmh;
        }
        if (step.plannedDistanceMeters() == null
                || step.plannedDurationSeconds() == null
                || step.plannedDurationSeconds() <= 0) {
            return null;
        }
        double plannedDistanceMeters = step.plannedDistanceMeters().doubleValue();
        if (!Double.isFinite(plannedDistanceMeters) || plannedDistanceMeters <= 0.0) {
            return null;
        }
        double plannedSpeedKmh = (plannedDistanceMeters / step.plannedDurationSeconds()) * 3.6;
        return Double.isFinite(plannedSpeedKmh) && plannedSpeedKmh > 0.0 ? plannedSpeedKmh : null;
    }

    private Double resolveRemainingDistanceMeters(
            RouteStepSummary step, boolean isFirstNonCompletedStep, VehiclePositionSnapshot latestPosition) {
        if (isFirstNonCompletedStep && latestPosition != null) {
            double remaining = distanceCalculator.remainingSegmentDistanceMeters(
                    latestPosition.latitude(),
                    latestPosition.longitude(),
                    step.startLatitude(),
                    step.startLongitude(),
                    step.endLatitude(),
                    step.endLongitude());
            return Double.isFinite(remaining) ? Math.max(0.0, remaining) : null;
        }
        if (step.plannedDistanceMeters() == null) {
            return null;
        }
        double plannedDistanceMeters = step.plannedDistanceMeters().doubleValue();
        return Double.isFinite(plannedDistanceMeters) && plannedDistanceMeters >= 0.0 ? plannedDistanceMeters : null;
    }

    private CalculatedStepEta evaluateEta(
            UUID tripId, UUID routeStepId, Instant estimatedArrivalAt, Instant plannedArrivalAt, Instant calculatedAt) {
        // DB invariant requires UNKNOWN to carry null estimatedArrivalAt and delayMinutes.
        if (plannedArrivalAt == null) {
            return emptyEta(tripId, routeStepId, DelayStatus.UNKNOWN, calculatedAt);
        }
        if (estimatedArrivalAt.isAfter(plannedArrivalAt.plus(properties.delayTolerance()))) {
            long delayMinutes = Math.max(
                    1L, Duration.between(plannedArrivalAt, estimatedArrivalAt).toMinutes());
            return new CalculatedStepEta(
                    tripId,
                    routeStepId,
                    estimatedArrivalAt,
                    Math.toIntExact(delayMinutes),
                    DelayStatus.DELAYED,
                    calculatedAt);
        }
        return new CalculatedStepEta(tripId, routeStepId, estimatedArrivalAt, 0, DelayStatus.ON_TIME, calculatedAt);
    }

    private static CalculatedStepEta emptyEta(UUID tripId, UUID routeStepId, DelayStatus status, Instant calculatedAt) {
        return new CalculatedStepEta(tripId, routeStepId, null, null, status, calculatedAt);
    }

    private static Instant roundToWholeSecond(Instant base, double addedSeconds) {
        double safeAddedSeconds = Math.max(0.0, addedSeconds);
        long addedWhole = (long) Math.floor(safeAddedSeconds);
        long fractionalNanos = Math.round((safeAddedSeconds - addedWhole) * 1_000_000_000.0);
        long totalNanos = base.getNano() + fractionalNanos;
        long carrySeconds = Math.floorDiv(totalNanos, 1_000_000_000L);
        long remainingNanos = Math.floorMod(totalNanos, 1_000_000_000L);
        long roundingSecond = remainingNanos >= 500_000_000L ? 1L : 0L;
        return Instant.ofEpochSecond(base.getEpochSecond() + addedWhole + carrySeconds + roundingSecond);
    }
}
