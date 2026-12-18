package pl.projektgrupowy.logistics.access.internal;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import pl.projektgrupowy.logistics.access.ParticipantRole;

interface ParticipantRepository extends JpaRepository<ParticipantEntity, UUID> {

    Optional<ParticipantEntity> findByKeycloakSubject(String keycloakSubject);

    List<ParticipantEntity> findByRoleOrderByDisplayNameAscIdAsc(ParticipantRole role);

    boolean existsByIdAndRole(UUID id, ParticipantRole role);

    @Modifying(clearAutomatically = true)
    @Query(value = """
                    INSERT INTO participant (id, keycloak_subject, display_name, role, created_at)
                    VALUES (:id, :keycloakSubject, :displayName, :role, :createdAt)
                    ON CONFLICT (keycloak_subject) DO UPDATE
                    SET display_name = CASE
                            WHEN EXCLUDED.display_name <> participant.keycloak_subject THEN EXCLUDED.display_name
                            ELSE participant.display_name
                        END,
                        role = COALESCE(EXCLUDED.role, participant.role)
                    """, nativeQuery = true)
    int insertIfAbsent(UUID id, String keycloakSubject, String displayName, String role, Instant createdAt);
}
