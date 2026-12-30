package pl.projektgrupowy.logistics.planning.internal;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.Point;
import pl.projektgrupowy.logistics.planning.internal.InvalidRoutePlanException.FieldValidationError;

final class RoutePlanValidator {

    private static final int MAX_NAME_LENGTH = 200;

    private RoutePlanValidator() {}

    static ValidatedRoutePlan validateAndBuild(RoutePlanRequest request, double defaultAverageSpeedKmh) {
        List<FieldValidationError> errors = new ArrayList<>();
        if (request == null) {
            errors.add(new FieldValidationError("request", "Route plan request must not be null"));
            throw new InvalidRoutePlanException("Invalid route plan", errors);
        }

        String trimmedName = request.name() == null ? null : request.name().trim();
        if (trimmedName == null || trimmedName.isEmpty()) {
            errors.add(new FieldValidationError("name", "Route name must not be blank"));
        } else if (trimmedName.length() > MAX_NAME_LENGTH) {
            errors.add(new FieldValidationError("name", "Route name must be at most " + MAX_NAME_LENGTH + " chars"));
        }

        List<RoutePointInput> points = request.points();
        if (points == null || points.size() < 2) {
            errors.add(new FieldValidationError("points", "Route plan must contain at least START and END points"));
            throw new InvalidRoutePlanException("Invalid route plan", errors);
        }

        for (int i = 0; i < points.size(); i++) {
            validatePoint(points.get(i), i, points.size(), errors);
        }

        if (!errors.isEmpty()) {
            throw new InvalidRoutePlanException("Invalid route plan", errors);
        }

        RoutePointInput start = points.getFirst();
        RoutePointInput end = points.getLast();

        List<PlannedSegment> segments = new ArrayList<>();
        List<PlannedStop> stops = new ArrayList<>();

        Instant cursor = request.plannedStartAt();
        int sequenceNo = 1;

        for (int i = 0; i < points.size() - 1; i++) {
            RoutePointInput from = points.get(i);
            RoutePointInput to = points.get(i + 1);

            BigDecimal distanceMeters = RouteGeometry.haversineDistanceMeters(from.location(), to.location());
            if (distanceMeters.compareTo(BigDecimal.ZERO) <= 0) {
                errors.add(new FieldValidationError(
                        "points[" + (i + 1) + "].location",
                        "Consecutive route points must have distinct coordinates with positive distance"));
                continue;
            }

            int durationSeconds = RouteGeometry.estimateDurationSeconds(distanceMeters, defaultAverageSpeedKmh);
            Instant plannedArrivalAt = cursor != null ? cursor.plusSeconds(durationSeconds) : null;
            cursor = plannedArrivalAt;

            LineString path = RouteGeometry.createLineString(List.of(from.location(), to.location()));
            segments.add(new PlannedSegment(sequenceNo++, path, distanceMeters, durationSeconds, plannedArrivalAt));

            if (to.pointType() == RoutePointType.STOP) {
                Instant stopPlannedStartAt = cursor;
                int stopDurationSeconds = to.plannedDurationSeconds();
                if (cursor != null) {
                    cursor = cursor.plusSeconds(stopDurationSeconds);
                }
                Point stopLocation = RouteGeometry.createPoint(
                        to.location().latitude(), to.location().longitude());
                stops.add(new PlannedStop(
                        sequenceNo++,
                        to.name().trim(),
                        stopLocation,
                        to.stopType(),
                        stopPlannedStartAt,
                        stopDurationSeconds));
            }
        }

        if (!errors.isEmpty()) {
            throw new InvalidRoutePlanException("Invalid route plan", errors);
        }

        Point startPoint = RouteGeometry.createPoint(
                start.location().latitude(), start.location().longitude());
        Point endPoint = RouteGeometry.createPoint(
                end.location().latitude(), end.location().longitude());

        return new ValidatedRoutePlan(
                trimmedName,
                request.plannedStartAt(),
                cursor,
                start.name().trim(),
                startPoint,
                end.name().trim(),
                endPoint,
                List.copyOf(segments),
                List.copyOf(stops));
    }

    private static void validatePoint(
            RoutePointInput point, int index, int totalCount, List<FieldValidationError> errors) {
        String prefix = "points[" + index + "]";
        if (point == null) {
            errors.add(new FieldValidationError(prefix, "Route point must not be null"));
            return;
        }

        if (point.pointType() == null) {
            errors.add(new FieldValidationError(prefix + ".pointType", "Point type must not be null"));
        } else {
            if (index == 0 && point.pointType() != RoutePointType.START) {
                errors.add(new FieldValidationError(prefix + ".pointType", "First route point must have type START"));
            } else if (index == totalCount - 1 && point.pointType() != RoutePointType.END) {
                errors.add(new FieldValidationError(prefix + ".pointType", "Last route point must have type END"));
            } else if (index > 0 && index < totalCount - 1 && point.pointType() != RoutePointType.STOP) {
                errors.add(new FieldValidationError(
                        prefix + ".pointType", "Intermediate route points must have type STOP"));
            }
        }

        if (point.name() == null || point.name().isBlank()) {
            errors.add(new FieldValidationError(prefix + ".name", "Point name must not be blank"));
        } else if (point.name().trim().length() > MAX_NAME_LENGTH) {
            errors.add(new FieldValidationError(
                    prefix + ".name", "Point name must be at most " + MAX_NAME_LENGTH + " chars"));
        }

        if (point.location() == null) {
            errors.add(new FieldValidationError(prefix + ".location", "Point location must not be null"));
        } else {
            if (!RouteGeometry.isValidLatitude(point.location().latitude())) {
                errors.add(
                        new FieldValidationError(prefix + ".location.latitude", "Latitude must be between -90 and 90"));
            }
            if (!RouteGeometry.isValidLongitude(point.location().longitude())) {
                errors.add(new FieldValidationError(
                        prefix + ".location.longitude", "Longitude must be between -180 and 180"));
            }
        }

        if (point.pointType() == RoutePointType.STOP) {
            if (point.stopType() == null) {
                errors.add(new FieldValidationError(prefix + ".stopType", "STOP point requires stopType"));
            }
            if (point.plannedDurationSeconds() == null) {
                errors.add(new FieldValidationError(
                        prefix + ".plannedDurationSeconds", "STOP point requires plannedDurationSeconds"));
            } else if (point.plannedDurationSeconds() < 0) {
                errors.add(new FieldValidationError(
                        prefix + ".plannedDurationSeconds", "plannedDurationSeconds must be >= 0"));
            }
        } else if (point.pointType() == RoutePointType.START || point.pointType() == RoutePointType.END) {
            if (point.stopType() != null) {
                errors.add(new FieldValidationError(
                        prefix + ".stopType", point.pointType() + " point must not specify stopType"));
            }
            if (point.plannedDurationSeconds() != null) {
                errors.add(new FieldValidationError(
                        prefix + ".plannedDurationSeconds",
                        point.pointType() + " point must not specify plannedDurationSeconds"));
            }
        }
    }

    record ValidatedRoutePlan(
            String name,
            Instant plannedStartAt,
            Instant plannedEndAt,
            String startPointName,
            Point startPoint,
            String endPointName,
            Point endPoint,
            List<PlannedSegment> segments,
            List<PlannedStop> stops) {}

    record PlannedSegment(
            int sequenceNo,
            LineString path,
            BigDecimal plannedDistanceM,
            int plannedDurationSeconds,
            Instant plannedArrivalAt) {}

    record PlannedStop(
            int sequenceNo,
            String name,
            Point location,
            StopType stopType,
            Instant plannedStartAt,
            int plannedDurationSeconds) {}
}
