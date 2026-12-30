package pl.projektgrupowy.logistics.eta.internal;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import pl.projektgrupowy.logistics.tracking.TripCompleted;
import pl.projektgrupowy.logistics.tracking.TripCreated;
import pl.projektgrupowy.logistics.tracking.TripStarted;
import pl.projektgrupowy.logistics.tracking.TripStepCompleted;
import pl.projektgrupowy.logistics.tracking.TripStepStarted;
import pl.projektgrupowy.logistics.tracking.VehiclePositionRecorded;

@Component
class TrackingEventListener {

    private final EtaRecalculationService etaRecalculationService;

    TrackingEventListener(EtaRecalculationService etaRecalculationService) {
        this.etaRecalculationService = etaRecalculationService;
    }

    @ApplicationModuleListener
    void on(TripCreated event) {
        etaRecalculationService.recalculate(event.tripId());
    }

    @ApplicationModuleListener
    void on(VehiclePositionRecorded event) {
        etaRecalculationService.recalculate(event.tripId());
    }

    @ApplicationModuleListener
    void on(TripStarted event) {
        etaRecalculationService.recalculate(event.tripId());
    }

    @ApplicationModuleListener
    void on(TripCompleted event) {
        etaRecalculationService.recalculate(event.tripId());
    }

    @ApplicationModuleListener
    void on(TripStepStarted event) {
        etaRecalculationService.recalculate(event.tripId());
    }

    @ApplicationModuleListener
    void on(TripStepCompleted event) {
        etaRecalculationService.recalculate(event.tripId());
    }
}
