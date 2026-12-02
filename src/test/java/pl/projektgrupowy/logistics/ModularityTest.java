package pl.projektgrupowy.logistics;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;

class ModularityTest {

    private final ApplicationModules modules = ApplicationModules.of(LogisticsApplication.class);

    @Test
    void discoversExactlyExpectedModulesAndVerifiesBoundaries() {
        var discoveredModules = modules.stream()
                .map(module -> module.getIdentifier().toString())
                .collect(Collectors.toSet());

        assertEquals(Set.of("access", "planning", "tracking", "eta"), discoveredModules);
        modules.verify();
    }

    @Test
    void writesModuleDocumentation() {
        new Documenter(modules)
                .writeDocumentation();
    }
}
