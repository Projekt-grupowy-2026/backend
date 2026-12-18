package pl.projektgrupowy.logistics.access.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.security.oauth2.jwt.Jwt;

class SecurityContextCurrentParticipantTest {

    @ParameterizedTest(name = "{0}")
    @MethodSource("displayNameCases")
    void shouldResolveDisplayNameWithFallbackOrder_whenReadingJwtClaims(
            String description, Map<String, Object> claims, String expectedDisplayName) {
        // given
        var jwtBuilder = Jwt.withTokenValue("token")
                .header("alg", "none")
                .issuedAt(Instant.parse("2026-12-10T08:00:00Z"))
                .expiresAt(Instant.parse("2026-12-10T09:00:00Z"))
                .subject("sub-123");
        claims.forEach(jwtBuilder::claim);
        Jwt jwt = jwtBuilder.build();

        // when
        String displayName = SecurityContextCurrentParticipant.resolveDisplayName(jwt);

        // then
        assertThat(displayName).isEqualTo(expectedDisplayName);
    }

    private static Stream<Arguments> displayNameCases() {
        return Stream.of(
                Arguments.of(
                        "trimmed name claim preferred over preferred_username",
                        Map.of("name", "  Jan Nowak  ", "preferred_username", "driver1"),
                        "Jan Nowak"),
                Arguments.of(
                        "blank name falls back to trimmed preferred_username",
                        Map.of("name", "   ", "preferred_username", "  driver1  "),
                        "driver1"),
                Arguments.of(
                        "missing name uses preferred_username", Map.of("preferred_username", "driver1"), "driver1"),
                Arguments.of(
                        "blank name and blank preferred_username fall back to subject",
                        Map.of("name", " ", "preferred_username", ""),
                        "sub-123"),
                Arguments.of("no name claims fall back to subject", Map.of(), "sub-123"));
    }
}
