package pl.projektgrupowy.logistics.access;

/** Resolves or provisions a persisted participant row for a Keycloak subject. */
public interface ParticipantResolver {

    ParticipantId resolveOrCreate(String keycloakSubject, String displayName, ParticipantRole role);
}
