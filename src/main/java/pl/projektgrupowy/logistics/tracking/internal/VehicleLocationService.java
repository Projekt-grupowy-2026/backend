package pl.projektgrupowy.logistics.tracking.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.projektgrupowy.logistics.access.CurrentParticipant;
import pl.projektgrupowy.logistics.access.ParticipantDirectory;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.planning.RouteAssignmentDirectory;
import pl.projektgrupowy.logistics.planning.RouteAssignmentSummary;
import pl.projektgrupowy.logistics.tracking.TripId;
import pl.projektgrupowy.logistics.tracking.VehiclePositionRecorded;
import pl.projektgrupowy.logistics.tracking.internal.InvalidLocationException.FieldValidationError;

@Service
class VehicleLocationService {

    private static final int WGS84_SRID = 4326;
    private static final GeometryFactory GEOMETRY_FACTORY = new GeometryFactory(new PrecisionModel(), WGS84_SRID);
    private static final BigDecimal MAX_SPEED_KMH = new BigDecimal("999999.99");

    private final TripExecutionRepository tripExecutionRepository;
    private final VehiclePositionRepository vehiclePositionRepository;
    private final RouteAssignmentDirectory routeAssignmentDirectory;
    private final CurrentParticipant currentParticipant;
    private final ParticipantDirectory participantDirectory;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;
    private final TrackingProperties trackingProperties;

    VehicleLocationService(
            TripExecutionRepository tripExecutionRepository,
            VehiclePositionRepository vehiclePositionRepository,
            RouteAssignmentDirectory routeAssignmentDirectory,
            CurrentParticipant currentParticipant,
            ParticipantDirectory participantDirectory,
            ApplicationEventPublisher eventPublisher,
            Clock clock,
            TrackingProperties trackingProperties) {
        this.tripExecutionRepository = tripExecutionRepository;
        this.vehiclePositionRepository = vehiclePositionRepository;
        this.routeAssignmentDirectory = routeAssignmentDirectory;
        this.currentParticipant = currentParticipant;
        this.participantDirectory = participantDirectory;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
        this.trackingProperties = trackingProperties;
    }

    @Transactional
    LocationSampleResponse recordLocation(UUID tripId, LocationIngestionRequest request) {
        Instant now = clock.instant();
        validateRequest(request, now, trackingProperties.futureTimestampTolerance());

        // Lock trip_execution row so a concurrent finishTrip cannot complete the trip before this sample is saved.
        TripExecutionEntity trip = tripExecutionRepository
                .findByIdForUpdate(tripId)
                .orElseThrow(() -> new TripExecutionNotFoundException(tripId));
        RouteAssignmentSummary assignment = routeAssignmentDirectory
                .findById(trip.getRouteAssignmentId())
                .orElseThrow(() -> new TripExecutionNotFoundException(tripId));

        verifyDriverOwnership(tripId, assignment);

        if (trip.getStatus() != TripExecutionStatus.IN_PROGRESS) {
            throw new TripExecutionConflictException(
                    "Cannot record vehicle position for trip " + tripId + " in status " + trip.getStatus());
        }

        double latitude = request.position().latitude();
        double longitude = request.position().longitude();
        Point point = GEOMETRY_FACTORY.createPoint(new Coordinate(longitude, latitude));
        Instant receivedAt = clock.instant();
        BigDecimal normalizedSpeed = request.speedKmh().setScale(2, RoundingMode.HALF_UP);

        VehiclePositionEntity saved = vehiclePositionRepository.save(new VehiclePositionEntity(
                UUID.randomUUID(),
                trip.getId(),
                point,
                normalizedSpeed,
                request.sharingState(),
                request.recordedAt(),
                receivedAt));

        eventPublisher.publishEvent(new VehiclePositionRecorded(
                new TripId(trip.getId()),
                assignment.driverId(),
                saved.getRecordedAt(),
                latitude,
                longitude,
                saved.getSpeedKmh().doubleValue()));

        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    LocationSampleResponse getLatestLocation(UUID tripId) {
        return vehiclePositionRepository
                .findFirstByTripExecutionIdOrderByRecordedAtDescReceivedAtDescIdDesc(tripId)
                .map(VehicleLocationService::toResponse)
                .orElseThrow(() -> tripExecutionRepository.existsById(tripId)
                        ? new VehicleLocationNotFoundException(tripId)
                        : new TripExecutionNotFoundException(tripId));
    }

    static LocationSampleResponse toResponse(VehiclePositionEntity entity) {
        return new LocationSampleResponse(
                entity.getRecordedAt(),
                entity.getReceivedAt(),
                new TripGeoPointResponse(
                        entity.getPosition().getY(), entity.getPosition().getX()),
                entity.getSpeedKmh(),
                entity.getSharingState());
    }

    private void verifyDriverOwnership(UUID tripId, RouteAssignmentSummary assignment) {
        String subject = currentParticipant.get().subject();
        Optional<ParticipantId> callerId = participantDirectory.findIdByKeycloakSubject(subject);
        if (callerId.isEmpty() || !callerId.get().equals(assignment.driverId())) {
            throw new TripExecutionAccessDeniedException(tripId);
        }
    }

    private static void validateRequest(
            LocationIngestionRequest request, Instant now, Duration futureTimestampTolerance) {
        if (request == null) {
            throw new InvalidLocationException("Location request must not be null", List.of());
        }

        List<FieldValidationError> errors = new ArrayList<>();
        if (request.recordedAt() == null) {
            errors.add(new FieldValidationError("recordedAt", "must not be null"));
        } else if (request.recordedAt().isAfter(now.plus(futureTimestampTolerance))) {
            errors.add(new FieldValidationError(
                    "recordedAt", "must not be more than " + futureTimestampTolerance + " in the future"));
        }
        if (request.position() == null) {
            errors.add(new FieldValidationError("position", "must not be null"));
        } else {
            Double lat = request.position().latitude();
            if (lat == null || !Double.isFinite(lat) || lat < -90.0 || lat > 90.0) {
                errors.add(
                        new FieldValidationError("position.latitude", "must be a finite value between -90.0 and 90.0"));
            }
            Double lon = request.position().longitude();
            if (lon == null || !Double.isFinite(lon) || lon < -180.0 || lon > 180.0) {
                errors.add(new FieldValidationError(
                        "position.longitude", "must be a finite value between -180.0 and 180.0"));
            }
        }
        if (request.speedKmh() == null
                || request.speedKmh().compareTo(BigDecimal.ZERO) < 0
                || request.speedKmh().compareTo(MAX_SPEED_KMH) > 0) {
            errors.add(new FieldValidationError("speedKmh", "must be between 0.0 and 999999.99"));
        }
        if (request.sharingState() == null) {
            errors.add(new FieldValidationError("sharingState", "must not be null"));
        }

        if (!errors.isEmpty()) {
            throw new InvalidLocationException("Location validation failed", errors);
        }
    }
}
