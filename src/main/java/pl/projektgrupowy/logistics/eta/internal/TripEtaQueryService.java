package pl.projektgrupowy.logistics.eta.internal;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.projektgrupowy.logistics.planning.RoutePlanDirectory;
import pl.projektgrupowy.logistics.planning.RouteStepSummary;
import pl.projektgrupowy.logistics.tracking.TripEtaLookup;
import pl.projektgrupowy.logistics.tracking.TripId;
import pl.projektgrupowy.logistics.tracking.TripStepEtaSummary;
import pl.projektgrupowy.logistics.tracking.TripTrackingDirectory;
import pl.projektgrupowy.logistics.tracking.TripTrackingSnapshot;

@Service
class TripEtaQueryService {

    private final TripTrackingDirectory tripTrackingDirectory;
    private final RoutePlanDirectory routePlanDirectory;
    private final TripEtaLookup tripEtaLookup;

    TripEtaQueryService(
            TripTrackingDirectory tripTrackingDirectory,
            RoutePlanDirectory routePlanDirectory,
            TripEtaLookup tripEtaLookup) {
        this.tripTrackingDirectory = tripTrackingDirectory;
        this.routePlanDirectory = routePlanDirectory;
        this.tripEtaLookup = tripEtaLookup;
    }

    @Transactional(readOnly = true)
    List<TripStepEtaSummary> getTripEta(UUID tripId) {
        TripTrackingSnapshot snapshot = tripTrackingDirectory
                .findSnapshotByTripId(new TripId(tripId))
                .orElseThrow(() -> new EtaTripNotFoundException(tripId));
        List<TripStepEtaSummary> etas = tripEtaLookup.findByTripId(tripId);
        if (etas.isEmpty()) {
            return List.of();
        }
        List<RouteStepSummary> orderedSteps = routePlanDirectory.findStepsByRouteId(snapshot.routeId());
        if (orderedSteps.isEmpty()) {
            return etas;
        }
        Map<UUID, Integer> sequenceByStepId = new HashMap<>(orderedSteps.size());
        for (RouteStepSummary step : orderedSteps) {
            sequenceByStepId.put(step.stepId(), step.sequenceNo());
        }
        return etas.stream()
                .sorted(Comparator.<TripStepEtaSummary>comparingInt(
                                eta -> sequenceByStepId.getOrDefault(eta.routeStepId(), Integer.MAX_VALUE))
                        .thenComparing(TripStepEtaSummary::routeStepId))
                .toList();
    }
}
