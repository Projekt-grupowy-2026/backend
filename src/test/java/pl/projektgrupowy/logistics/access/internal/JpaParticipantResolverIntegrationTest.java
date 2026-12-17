package pl.projektgrupowy.logistics.access.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.access.ParticipantResolver;
import pl.projektgrupowy.logistics.access.ParticipantRole;
import pl.projektgrupowy.logistics.testsupport.ApplicationIntegrationTest;

@ApplicationIntegrationTest
class JpaParticipantResolverIntegrationTest {

    @Autowired
    private ParticipantResolver participantResolver;

    @Autowired
    private ParticipantRepository participantRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void shouldResolveSameParticipantIdIdempotently_whenCalledRepeatedlyForSameSubject() {
        // when
        ParticipantId first =
                participantResolver.resolveOrCreate("dispatcher-sub-1", "Dispatcher One", ParticipantRole.DISPATCHER);
        ParticipantId second =
                participantResolver.resolveOrCreate("dispatcher-sub-1", "Dispatcher One", ParticipantRole.DISPATCHER);

        // then
        assertThat(second).isEqualTo(first);
        assertThat(participantRepository.count()).isEqualTo(1);
        assertThat(participantRepository.findByKeycloakSubject("dispatcher-sub-1"))
                .get()
                .extracting(ParticipantEntity::getRole)
                .isEqualTo(ParticipantRole.DISPATCHER);
    }

    @Test
    void shouldNotAbortPostgresTransactionAndSyncRole_whenInsertIfAbsentHitsUniqueConflict() {
        // given
        ParticipantId existing = participantResolver.resolveOrCreate("dispatcher-sub-2", "Dispatcher Two", null);

        // when
        ParticipantId resolvedInsideSameTx = transactionTemplate.execute(status -> {
            participantRepository.insertIfAbsent(
                    UUID.randomUUID(),
                    "dispatcher-sub-2",
                    "Duplicate",
                    ParticipantRole.DRIVER.name(),
                    Instant.parse("2026-12-10T08:00:00Z"));
            return participantRepository
                    .findByKeycloakSubject("dispatcher-sub-2")
                    .map(entity -> {
                        assertThat(entity.getRole()).isEqualTo(ParticipantRole.DRIVER);
                        return new ParticipantId(entity.getId());
                    })
                    .orElseThrow();
        });

        // then
        assertThat(resolvedInsideSameTx).isEqualTo(existing);
        assertThat(participantRepository.count()).isEqualTo(1);
    }
}
