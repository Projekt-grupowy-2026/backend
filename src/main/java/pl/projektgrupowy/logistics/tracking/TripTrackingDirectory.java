package pl.projektgrupowy.logistics.tracking;

import java.util.List;
import java.util.Optional;

/** Read-only lookup of trip execution state and latest vehicle position for downstream modules. */
public interface TripTrackingDirectory {

    Optional<TripTrackingSnapshot> findSnapshotByTripId(TripId tripId);

    List<TripId> findActiveTripIds();
}
