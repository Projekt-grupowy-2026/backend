package pl.projektgrupowy.logistics.tracking;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** SPI implemented by eta to expose persisted ETA results without reversing module dependencies. */
public interface TripEtaLookup {

    List<TripStepEtaSummary> findByTripId(UUID tripId);

    Map<UUID, List<TripStepEtaSummary>> findByTripIds(Collection<UUID> tripIds);
}
