package pl.projektgrupowy.logistics.tracking.internal;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pl.projektgrupowy.logistics.planning.RouteAssignmentDirectory;
import pl.projektgrupowy.logistics.planning.RouteAssignmentSummary;
import pl.projektgrupowy.logistics.tracking.TripId;
import pl.projektgrupowy.logistics.tracking.TripStepTrackingSnapshot;
import pl.projektgrupowy.logistics.tracking.TripTrackingDirectory;
import pl.projektgrupowy.logistics.tracking.TripTrackingSnapshot;
import pl.projektgrupowy.logistics.tracking.VehiclePositionSnapshot;

@Component
class JpaTripTrackingDirectory implements TripTrackingDirectory {

    private final TripExecutionRepository tripExecutionRepository;
    private final TripStepExecutionRepository tripStepExecutionRepository;
    private final VehiclePositionRepository vehiclePositionRepository;
    private final RouteAssignmentDirectory routeAssignmentDirectory;

    JpaTripTrackingDirectory(
            TripExecutionRepository tripExecutionRepository,
            TripStepExecutionRepository tripStepExecutionRepository,
            VehiclePositionRepository vehiclePositionRepository,
            RouteAssignmentDirectory routeAssignmentDirectory) {
        this.tripExecutionRepository = tripExecutionRepository;
        this.tripStepExecutionRepository = tripStepExecutionRepository;
        this.vehiclePositionRepository = vehiclePositionRepository;
        this.routeAssignmentDirectory = routeAssignmentDirectory;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<TripTrackingSnapshot> findSnapshotByTripId(TripId tripId) {
        Objects.requireNonNull(tripId, "tripId must not be null");
        Optional<TripExecutionEntity> tripOpt = tripExecutionRepository.findById(tripId.value());
        if (tripOpt.isEmpty()) {
            return Optional.empty();
        }
        TripExecutionEntity trip = tripOpt.get();
        Optional<RouteAssignmentSummary> assignmentOpt = routeAssignmentDirectory.findById(trip.getRouteAssignmentId());
        if (assignmentOpt.isEmpty()) {
            return Optional.empty();
        }

        List<TripStepTrackingSnapshot> steps = tripStepExecutionRepository.findByTripExecutionId(trip.getId()).stream()
                .map(step -> new TripStepTrackingSnapshot(
                        step.getRouteStepId(), step.getStatus().name(), step.getStartedAt(), step.getCompletedAt()))
                .toList();

        VehiclePositionSnapshot latestPosition = vehiclePositionRepository
                .findFirstByTripExecutionIdOrderByRecordedAtDescReceivedAtDescIdDesc(trip.getId())
                .map(position -> new VehiclePositionSnapshot(
                        position.getPosition().getY(),
                        position.getPosition().getX(),
                        position.getSpeedKmh().doubleValue(),
                        position.getRecordedAt(),
                        position.getSharingState().name()))
                .orElse(null);

        return Optional.of(new TripTrackingSnapshot(
                tripId,
                assignmentOpt.get().routeId(),
                trip.getStatus().name(),
                trip.getStartedAt(),
                trip.getCompletedAt(),
                steps,
                latestPosition));
    }

    @Override
    @Transactional(readOnly = true)
    public List<TripId> findActiveTripIds() {
        return tripExecutionRepository.findByStatusOrderByCreatedAtDescIdDesc(TripExecutionStatus.IN_PROGRESS).stream()
                .map(trip -> new TripId(trip.getId()))
                .toList();
    }
}
