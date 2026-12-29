package pl.projektgrupowy.logistics.eta.internal;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "eta")
record EtaProperties(
        Duration gpsFreshnessThreshold,
        Double minimumMeasuredSpeedKmh,
        Duration delayTolerance,
        Double stopArrivalRadiusMeters,
        Duration recalculationInterval,
        Duration futureTimestampTolerance,
        Boolean schedulingEnabled) {

    EtaProperties {
        gpsFreshnessThreshold = gpsFreshnessThreshold != null ? gpsFreshnessThreshold : Duration.ofSeconds(30);
        minimumMeasuredSpeedKmh = minimumMeasuredSpeedKmh != null ? minimumMeasuredSpeedKmh : 5.0;
        delayTolerance = delayTolerance != null ? delayTolerance : Duration.ofMinutes(5);
        stopArrivalRadiusMeters = stopArrivalRadiusMeters != null ? stopArrivalRadiusMeters : 100.0;
        recalculationInterval = recalculationInterval != null ? recalculationInterval : Duration.ofSeconds(30);
        futureTimestampTolerance = futureTimestampTolerance != null ? futureTimestampTolerance : Duration.ofSeconds(5);
        schedulingEnabled = schedulingEnabled != null ? schedulingEnabled : true;

        if (gpsFreshnessThreshold.isNegative()) {
            throw new IllegalArgumentException("gpsFreshnessThreshold must not be negative");
        }
        if (delayTolerance.isNegative()) {
            throw new IllegalArgumentException("delayTolerance must not be negative");
        }
        if (futureTimestampTolerance.isNegative()) {
            throw new IllegalArgumentException("futureTimestampTolerance must not be negative");
        }
        if (recalculationInterval.isZero() || recalculationInterval.isNegative()) {
            throw new IllegalArgumentException("recalculationInterval must be positive");
        }
        if (!Double.isFinite(minimumMeasuredSpeedKmh) || minimumMeasuredSpeedKmh < 0.0) {
            throw new IllegalArgumentException("minimumMeasuredSpeedKmh must be finite and >= 0");
        }
        if (!Double.isFinite(stopArrivalRadiusMeters) || stopArrivalRadiusMeters < 0.0) {
            throw new IllegalArgumentException("stopArrivalRadiusMeters must be finite and >= 0");
        }
    }

    static EtaProperties defaults() {
        return new EtaProperties(null, null, null, null, null, null, null);
    }
}
