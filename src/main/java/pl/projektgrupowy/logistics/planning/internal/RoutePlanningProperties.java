package pl.projektgrupowy.logistics.planning.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "route-planning")
record RoutePlanningProperties(Double defaultAverageSpeedKmh) {

    RoutePlanningProperties {
        defaultAverageSpeedKmh = defaultAverageSpeedKmh != null ? defaultAverageSpeedKmh : 50.0;

        if (!Double.isFinite(defaultAverageSpeedKmh) || defaultAverageSpeedKmh <= 0.0) {
            throw new IllegalArgumentException("defaultAverageSpeedKmh must be finite and > 0");
        }
    }

    static RoutePlanningProperties defaults() {
        return new RoutePlanningProperties(null);
    }
}
