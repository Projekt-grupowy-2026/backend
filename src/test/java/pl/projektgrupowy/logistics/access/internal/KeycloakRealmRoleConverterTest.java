package pl.projektgrupowy.logistics.access.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

class KeycloakRealmRoleConverterTest {

    private final KeycloakRealmRoleConverter converter = new KeycloakRealmRoleConverter();

    static Stream<Arguments> realmRoles() {
        return Stream.of(
                Arguments.of("dispatcher", List.of("dispatcher"), List.of("ROLE_DISPATCHER")),
                Arguments.of("driver", List.of("driver"), List.of("ROLE_DRIVER")),
                Arguments.of("client", List.of("client"), List.of("ROLE_CLIENT")),
                Arguments.of(
                        "keycloak default roles are ignored",
                        List.of("default-roles-logistics", "offline_access", "uma_authorization", "driver"),
                        List.of("ROLE_DRIVER")),
                Arguments.of(
                        "several application roles",
                        List.of("dispatcher", "client"),
                        List.of("ROLE_DISPATCHER", "ROLE_CLIENT")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("realmRoles")
    void shouldMapApplicationRealmRolesToAuthorities_whenTokenHasRealmRoles(
            String description, List<String> roles, List<String> expectedAuthorities) {
        // given
        var jwt = jwtWithClaim("realm_access", Map.of("roles", roles));

        // when
        var authorities = converter.convert(jwt);

        // then
        assertThat(authorities)
                .extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrderElementsOf(expectedAuthorities);
    }

    @Test
    void shouldReturnNoAuthorities_whenTokenHasNoRealmAccessClaim() {
        // given
        var jwt = jwtWithClaim("scope", "openid");

        // when
        var authorities = converter.convert(jwt);

        // then
        assertThat(authorities).isEmpty();
    }

    @Test
    void shouldReturnNoAuthorities_whenRealmAccessHasNoRolesList() {
        // given
        var jwt = jwtWithClaim("realm_access", Map.of("roles", "dispatcher"));

        // when
        var authorities = converter.convert(jwt);

        // then
        assertThat(authorities).isEmpty();
    }

    private static Jwt jwtWithClaim(String name, Object value) {
        return Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject("subject-1")
                .claim(name, value)
                .build();
    }
}
