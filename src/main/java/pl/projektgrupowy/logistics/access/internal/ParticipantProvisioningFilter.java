package pl.projektgrupowy.logistics.access.internal;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import java.util.Set;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;
import pl.projektgrupowy.logistics.access.AuthenticatedParticipant;
import pl.projektgrupowy.logistics.access.ParticipantResolver;
import pl.projektgrupowy.logistics.access.ParticipantRole;

class ParticipantProvisioningFilter extends OncePerRequestFilter {

    private final ParticipantResolver participantResolver;

    ParticipantProvisioningFilter(ParticipantResolver participantResolver) {
        this.participantResolver = participantResolver;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token
                && token.isAuthenticated()) {
            AuthenticatedParticipant participant = SecurityContextCurrentParticipant.fromToken(token);
            primaryRole(participant.roles())
                    .ifPresent(role -> participantResolver.resolveOrCreate(
                            participant.subject(), participant.displayName(), role));
        }
        filterChain.doFilter(request, response);
    }

    private static Optional<ParticipantRole> primaryRole(Set<ParticipantRole> roles) {
        for (ParticipantRole role : ParticipantRole.values()) {
            if (roles.contains(role)) {
                return Optional.of(role);
            }
        }
        return Optional.empty();
    }
}
