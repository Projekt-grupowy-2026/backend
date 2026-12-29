package pl.projektgrupowy.logistics.planning.internal;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface RouteSegmentRepository extends JpaRepository<RouteSegmentEntity, UUID> {

    List<RouteSegmentEntity> findByStepIdIn(Collection<UUID> stepIds);
}
