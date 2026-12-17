package pl.projektgrupowy.logistics.planning.internal;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface RouteStepRepository extends JpaRepository<RouteStepEntity, UUID> {

    List<RouteStepEntity> findByRoutePlanIdOrderBySequenceNoAsc(UUID routePlanId);

    List<RouteStepEntity> findByRoutePlanIdInOrderByRoutePlanIdAscSequenceNoAsc(Collection<UUID> routePlanIds);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM RouteStepEntity s WHERE s.routePlanId = :routePlanId")
    void deleteAllByRoutePlanId(UUID routePlanId);
}
