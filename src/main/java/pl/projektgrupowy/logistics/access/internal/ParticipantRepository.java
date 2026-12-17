package pl.projektgrupowy.logistics.access.internal;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface ParticipantRepository extends JpaRepository<ParticipantEntity, UUID> {

    Optional<ParticipantEntity> findByKeycloakSubject(String keycloakSubject);

    List<ParticipantEntity> findAllByOrderByDisplayNameAscIdAsc();

    @Modifying
    @Query(value = """
                    INSERT INTO participant (id, keycloak_subject, display_name, created_at)
                    VALUES (:id, :keycloakSubject, :displayName, :createdAt)
                    ON CONFLICT (keycloak_subject) DO NOTHING
                    """, nativeQuery = true)
    int insertIfAbsent(UUID id, String keycloakSubject, String displayName, Instant createdAt);
}
