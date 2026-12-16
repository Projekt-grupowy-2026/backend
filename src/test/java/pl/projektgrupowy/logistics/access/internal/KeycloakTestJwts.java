package pl.projektgrupowy.logistics.access.internal;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import java.util.List;
import java.util.Map;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

final class KeycloakTestJwts {

    private KeycloakTestJwts() {}

    static RequestPostProcessor keycloakJwt(String subject, String... realmRoles) {
        return jwt().jwt(token -> token.subject(subject).claim("realm_access", Map.of("roles", List.of(realmRoles))))
                .authorities(new KeycloakRealmRoleConverter());
    }
}
