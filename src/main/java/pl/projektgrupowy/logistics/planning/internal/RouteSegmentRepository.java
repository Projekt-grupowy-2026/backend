package pl.projektgrupowy.logistics.planning.internal;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface RouteSegmentRepository extends JpaRepository<RouteSegmentEntity, UUID> {}
