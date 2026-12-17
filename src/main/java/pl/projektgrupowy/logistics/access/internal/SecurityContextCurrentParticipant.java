package pl.projektgrupowy.logistics.access.internal;

import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import pl.projektgrupowy.logistics.access.AuthenticatedParticipant;
import pl.projektgrupowy.logistics.access.CurrentParticipant;

@Component
class SecurityContextCurrentParticipant implements CurrentParticipant {

    @Override
    public AuthenticatedParticipant get() {
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token)) {
            throw new AuthenticationCredentialsNotFoundException("No JWT authentication in the security context");
        }
        var roles = token.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority != null && authority.startsWith(KeycloakRealmRoleConverter.ROLE_PREFIX))
                .map(authority -> authority.substring(KeycloakRealmRoleConverter.ROLE_PREFIX.length()))
                .map(KeycloakRealmRoleConverter::toParticipantRole)
                .flatMap(Optional::stream)
                .collect(Collectors.toUnmodifiableSet());
        return new AuthenticatedParticipant(token.getToken().getSubject(), roles);
    }
}
