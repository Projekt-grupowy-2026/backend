package pl.projektgrupowy.logistics.eta.internal;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import pl.projektgrupowy.logistics.tracking.VehiclePositionRecorded;

@Component
class TrackingEventListener {

    @ApplicationModuleListener
    void on(VehiclePositionRecorded event) {
        // Placeholder hook for ETA recalculation pipeline
    }
}
