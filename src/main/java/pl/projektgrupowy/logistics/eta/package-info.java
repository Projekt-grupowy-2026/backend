/**
 * Computes arrival estimates and delay signals in reaction to tracking events.
 */
@ApplicationModule(
        displayName = "ETA",
        allowedDependencies = { "access", "planning", "tracking" }
)
package pl.projektgrupowy.logistics.eta;

import org.springframework.modulith.ApplicationModule;
