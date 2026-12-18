package pl.projektgrupowy.logistics.testsupport;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

public final class TestJwts {

    private static final Set<String> APPLICATION_ROLES = Set.of("dispatcher", "driver", "client");

    private TestJwts() {}

    public static RequestPostProcessor keycloakJwt(String subject, String... realmRoles) {
        return keycloakJwtWithProfile(subject, null, null, realmRoles);
    }

    public static RequestPostProcessor keycloakJwtWithProfile(
            String subject, String name, String preferredUsername, String... realmRoles) {
        List<String> roles = List.of(realmRoles);
        List<GrantedAuthority> authorities = Arrays.stream(realmRoles)
                .filter(APPLICATION_ROLES::contains)
                .map(role -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + role.toUpperCase(Locale.ROOT)))
                .toList();
        return jwt().jwt(token -> {
                    token.subject(subject).claim("realm_access", Map.of("roles", roles));
                    if (name != null) {
                        token.claim("name", name);
                    }
                    if (preferredUsername != null) {
                        token.claim("preferred_username", preferredUsername);
                    }
                })
                .authorities(authorities);
    }
}
