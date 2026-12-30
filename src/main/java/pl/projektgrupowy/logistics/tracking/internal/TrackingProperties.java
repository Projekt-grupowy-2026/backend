package pl.projektgrupowy.logistics.tracking.internal;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "tracking")
record TrackingProperties(Duration futureTimestampTolerance) {

    TrackingProperties {
        futureTimestampTolerance = futureTimestampTolerance != null ? futureTimestampTolerance : Duration.ofSeconds(5);

        if (futureTimestampTolerance.isNegative()) {
            throw new IllegalArgumentException("futureTimestampTolerance must not be negative");
        }
    }

    static TrackingProperties defaults() {
        return new TrackingProperties(null);
    }
}
