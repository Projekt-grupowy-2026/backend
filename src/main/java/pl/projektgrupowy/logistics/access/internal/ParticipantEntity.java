package pl.projektgrupowy.logistics.access.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import pl.projektgrupowy.logistics.access.ParticipantRole;

@Entity
@Table(name = "participant")
class ParticipantEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "keycloak_subject", nullable = false, unique = true, columnDefinition = "text")
    private String keycloakSubject;

    @Column(name = "display_name", nullable = false, columnDefinition = "text")
    private String displayName;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", columnDefinition = "text")
    private ParticipantRole role;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ParticipantEntity() {}

    UUID getId() {
        return id;
    }

    String getDisplayName() {
        return displayName;
    }

    ParticipantRole getRole() {
        return role;
    }
}
