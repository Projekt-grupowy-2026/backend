package pl.projektgrupowy.logistics.planning.internal;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface RoutePlanRepository extends JpaRepository<RoutePlanEntity, UUID> {

    boolean existsByName(String name);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RoutePlanEntity r WHERE r.id = :id")
    Optional<RoutePlanEntity> findByIdForUpdate(UUID id);
}
