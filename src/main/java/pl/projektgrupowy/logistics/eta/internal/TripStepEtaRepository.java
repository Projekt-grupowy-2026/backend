package pl.projektgrupowy.logistics.eta.internal;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface TripStepEtaRepository extends JpaRepository<TripStepEtaEntity, TripStepEtaId> {

    @Query("""
            SELECT e FROM TripStepEtaEntity e
            WHERE e.id.tripExecutionId = :tripExecutionId
            ORDER BY e.id.routeStepId ASC
            """)
    List<TripStepEtaEntity> findByIdTripExecutionId(UUID tripExecutionId);

    @Query("""
            SELECT e FROM TripStepEtaEntity e
            WHERE e.id.tripExecutionId IN :tripExecutionIds
            ORDER BY e.id.tripExecutionId ASC, e.id.routeStepId ASC
            """)
    List<TripStepEtaEntity> findByIdTripExecutionIdIn(Collection<UUID> tripExecutionIds);
}
