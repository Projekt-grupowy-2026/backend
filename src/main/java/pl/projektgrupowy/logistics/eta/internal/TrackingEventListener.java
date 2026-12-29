package pl.projektgrupowy.logistics.eta.internal;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import pl.projektgrupowy.logistics.tracking.TripCompleted;
import pl.projektgrupowy.logistics.tracking.TripStarted;
import pl.projektgrupowy.logistics.tracking.TripStepCompleted;
import pl.projektgrupowy.logistics.tracking.TripStepStarted;
import pl.projektgrupowy.logistics.tracking.VehiclePositionRecorded;

@Component
class TrackingEventListener {

    @ApplicationModuleListener
    void on(VehiclePositionRecorded event) {}

    @ApplicationModuleListener
    void on(TripStarted event) {}

    @ApplicationModuleListener
    void on(TripCompleted event) {}

    @ApplicationModuleListener
    void on(TripStepStarted event) {}

    @ApplicationModuleListener
    void on(TripStepCompleted event) {}
}
