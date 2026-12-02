/**
 * Ingests GPS positions, speeds, and execution lifecycle events, publishing domain events.
 */
@ApplicationModule(
        displayName = "Tracking",
        allowedDependencies = { "access", "planning" }
)
package pl.projektgrupowy.logistics.tracking;

import org.springframework.modulith.ApplicationModule;
