package pl.projektgrupowy.logistics.eta.internal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import pl.projektgrupowy.logistics.tracking.TripId;
import pl.projektgrupowy.logistics.tracking.TripTrackingDirectory;

@Component
@ConditionalOnProperty(name = "eta.scheduling-enabled", havingValue = "true", matchIfMissing = true)
class EtaRecalculationScheduler {

    private static final Logger log = LoggerFactory.getLogger(EtaRecalculationScheduler.class);

    private final TripTrackingDirectory tripTrackingDirectory;
    private final EtaRecalculationService etaRecalculationService;

    EtaRecalculationScheduler(
            TripTrackingDirectory tripTrackingDirectory, EtaRecalculationService etaRecalculationService) {
        this.tripTrackingDirectory = tripTrackingDirectory;
        this.etaRecalculationService = etaRecalculationService;
    }

    @Scheduled(fixedDelayString = "${eta.recalculation-interval:30s}")
    void recalculateActiveTrips() {
        for (TripId tripId : tripTrackingDirectory.findActiveTripIds()) {
            try {
                // Separate bean call ensures each active trip recalculates in its own transaction.
                etaRecalculationService.recalculate(tripId);
            } catch (RuntimeException ex) {
                log.warn("Scheduled ETA recalculation failed for tripId={}", tripId.value(), ex);
            }
        }
    }
}
