package pl.projektgrupowy.logistics.planning.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class RoutePlanningPropertiesTest {

    @Test
    void shouldDefaultAverageSpeedKmhToFifty_whenNullProvided() {
        // when
        RoutePlanningProperties properties = RoutePlanningProperties.defaults();

        // then
        assertThat(properties.defaultAverageSpeedKmh()).isEqualTo(50.0);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidSpeeds")
    void shouldThrowIllegalArgumentException_whenDefaultAverageSpeedKmhIsInvalid(String description, double speed) {
        // when & then
        assertThatThrownBy(() -> new RoutePlanningProperties(speed))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("defaultAverageSpeedKmh must be finite and > 0");
    }

    private static Stream<Arguments> invalidSpeeds() {
        return Stream.of(
                Arguments.of("zero speed", 0.0),
                Arguments.of("negative speed", -15.0),
                Arguments.of("NaN speed", Double.NaN),
                Arguments.of("positive infinity speed", Double.POSITIVE_INFINITY),
                Arguments.of("negative infinity speed", Double.NEGATIVE_INFINITY));
    }
}
