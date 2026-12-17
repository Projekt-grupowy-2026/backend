package pl.projektgrupowy.logistics.planning.internal;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface RouteStopRepository extends JpaRepository<RouteStopEntity, UUID> {

    List<RouteStopEntity> findByStepIdIn(Collection<UUID> stepIds);
}
