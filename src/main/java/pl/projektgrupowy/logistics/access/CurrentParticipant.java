package pl.projektgrupowy.logistics.access;

/** Resolves the participant authenticated by the current request's Keycloak JWT; fails when there is none. */
public interface CurrentParticipant {

    AuthenticatedParticipant get();
}
