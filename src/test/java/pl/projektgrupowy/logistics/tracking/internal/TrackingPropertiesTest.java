package pl.projektgrupowy.logistics.tracking.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class TrackingPropertiesTest {

    @Test
    void shouldDefaultFutureTimestampToleranceToFiveSeconds_whenNullProvided() {
        // when
        TrackingProperties properties = TrackingProperties.defaults();

        // then
        assertThat(properties.futureTimestampTolerance()).isEqualTo(Duration.ofSeconds(5));
    }

    @Test
    void shouldThrowIllegalArgumentException_whenFutureTimestampToleranceIsNegative() {
        // when & then
        assertThatThrownBy(() -> new TrackingProperties(Duration.ofMillis(-1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("futureTimestampTolerance must not be negative");
    }
}
