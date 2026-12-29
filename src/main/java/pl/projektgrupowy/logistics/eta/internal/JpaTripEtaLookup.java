package pl.projektgrupowy.logistics.eta.internal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pl.projektgrupowy.logistics.tracking.TripEtaLookup;
import pl.projektgrupowy.logistics.tracking.TripStepEtaSummary;

@Component
class JpaTripEtaLookup implements TripEtaLookup {

    private final TripStepEtaRepository tripStepEtaRepository;

    JpaTripEtaLookup(TripStepEtaRepository tripStepEtaRepository) {
        this.tripStepEtaRepository = tripStepEtaRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<TripStepEtaSummary> findByTripId(UUID tripId) {
        return tripStepEtaRepository.findByIdTripExecutionId(tripId).stream()
                .map(JpaTripEtaLookup::toSummary)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, List<TripStepEtaSummary>> findByTripIds(Collection<UUID> tripIds) {
        if (tripIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<TripStepEtaSummary>> grouped = new LinkedHashMap<>();
        for (TripStepEtaEntity entity : tripStepEtaRepository.findByIdTripExecutionIdIn(tripIds)) {
            TripStepEtaSummary summary = toSummary(entity);
            grouped.computeIfAbsent(summary.tripId(), ignored -> new ArrayList<>())
                    .add(summary);
        }
        Map<UUID, List<TripStepEtaSummary>> result = new LinkedHashMap<>(grouped.size());
        grouped.forEach((id, list) -> result.put(id, List.copyOf(list)));
        return Map.copyOf(result);
    }

    private static TripStepEtaSummary toSummary(TripStepEtaEntity entity) {
        return new TripStepEtaSummary(
                entity.getId().getTripExecutionId(),
                entity.getId().getRouteStepId(),
                entity.getEstimatedArrivalAt(),
                entity.getDelayMinutes(),
                entity.getDelayStatus().name(),
                entity.getCalculatedAt());
    }
}
