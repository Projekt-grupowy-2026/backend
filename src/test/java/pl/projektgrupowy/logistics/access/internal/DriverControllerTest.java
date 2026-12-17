package pl.projektgrupowy.logistics.access.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static pl.projektgrupowy.logistics.testsupport.TestJwts.keycloakJwt;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import pl.projektgrupowy.logistics.access.ParticipantDirectory;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.access.ParticipantSummary;
import pl.projektgrupowy.logistics.testsupport.WebSliceTest;

@WebSliceTest(DriverController.class)
class DriverControllerTest {

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private ParticipantDirectory participantDirectory;

    @Test
    void shouldReturnUnauthorized_whenRequestHasNoToken() {
        // when
        var result = mvc.get().uri("/api/v1/drivers");

        // then
        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "driver listing drivers, driver",
        "client listing drivers, client",
        "token without app role, offline_access"
    })
    void shouldReturnForbidden_whenCallerIsNotDispatcher(String description, String role) {
        // when
        var result = mvc.get().uri("/api/v1/drivers").with(keycloakJwt("user-1", role));

        // then
        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void shouldReturnDriversArray_whenDispatcherListsDrivers() {
        // given
        UUID driverOneId = UUID.fromString("7ad5bb8c-55f8-44b2-8a3d-1d3e2e7e5d10");
        UUID driverTwoId = UUID.fromString("9cd5bb8c-55f8-44b2-8a3d-1d3e2e7e5d20");
        when(participantDirectory.findAllDrivers())
                .thenReturn(List.of(
                        new ParticipantSummary(new ParticipantId(driverOneId), "Jan Nowak"),
                        new ParticipantSummary(new ParticipantId(driverTwoId), "Piotr Zielinski")));

        // when
        var result = mvc.get().uri("/api/v1/drivers").with(keycloakJwt("dispatcher-1", "dispatcher"));

        // then
        assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                [
                  { "id": "7ad5bb8c-55f8-44b2-8a3d-1d3e2e7e5d10", "displayName": "Jan Nowak" },
                  { "id": "9cd5bb8c-55f8-44b2-8a3d-1d3e2e7e5d20", "displayName": "Piotr Zielinski" }
                ]
                """);
    }
}
