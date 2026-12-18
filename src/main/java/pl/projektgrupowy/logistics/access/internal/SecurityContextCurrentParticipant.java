package pl.projektgrupowy.logistics.access.internal;

import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import pl.projektgrupowy.logistics.access.AuthenticatedParticipant;
import pl.projektgrupowy.logistics.access.CurrentParticipant;

@Component
class SecurityContextCurrentParticipant implements CurrentParticipant {

    private static final String NAME_CLAIM = "name";
    private static final String PREFERRED_USERNAME_CLAIM = "preferred_username";

    @Override
    public AuthenticatedParticipant get() {
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token)) {
            throw new AuthenticationCredentialsNotFoundException("No JWT authentication in the security context");
        }
        return fromToken(token);
    }

    static AuthenticatedParticipant fromToken(JwtAuthenticationToken token) {
        Jwt jwt = token.getToken();
        var roles = token.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority != null && authority.startsWith(KeycloakRealmRoleConverter.ROLE_PREFIX))
                .map(authority -> authority.substring(KeycloakRealmRoleConverter.ROLE_PREFIX.length()))
                .map(KeycloakRealmRoleConverter::toParticipantRole)
                .flatMap(Optional::stream)
                .collect(Collectors.toUnmodifiableSet());
        return new AuthenticatedParticipant(jwt.getSubject(), resolveDisplayName(jwt), roles);
    }

    static String resolveDisplayName(Jwt jwt) {
        String name = stringClaim(jwt, NAME_CLAIM);
        if (name != null) {
            return name;
        }
        String preferredUsername = stringClaim(jwt, PREFERRED_USERNAME_CLAIM);
        if (preferredUsername != null) {
            return preferredUsername;
        }
        return jwt.getSubject();
    }

    private static String stringClaim(Jwt jwt, String claimName) {
        if (!(jwt.getClaims().get(claimName) instanceof String value)) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
