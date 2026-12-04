package pl.projektgrupowy.logistics;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

class ModularityTest {

    @Test
    void shouldDiscoverExpectedModulesAndVerifyBoundaries_whenInspectingApplicationModules() {
        // given
        var modules = ApplicationModules.of(LogisticsApplication.class);

        // when
        var discoveredModules = modules.stream()
                .map(module -> module.getIdentifier().toString())
                .collect(Collectors.toSet());

        // then
        assertThat(discoveredModules).containsExactlyInAnyOrder("access", "planning", "tracking", "eta");
        modules.verify();
    }
}
