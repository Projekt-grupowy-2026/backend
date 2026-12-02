/**
 * Owns route plans, segments, stops, geometries, and driver/client assignments.
 */
@ApplicationModule(
        displayName = "Planning",
        allowedDependencies = { "access" }
)
package pl.projektgrupowy.logistics.planning;

import org.springframework.modulith.ApplicationModule;
