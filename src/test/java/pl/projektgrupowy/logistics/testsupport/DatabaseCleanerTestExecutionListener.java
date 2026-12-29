package pl.projektgrupowy.logistics.testsupport;

import java.time.Duration;
import org.awaitility.Awaitility;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.TestContext;
import org.springframework.test.context.TestExecutionListener;

class DatabaseCleanerTestExecutionListener implements TestExecutionListener {

    @Override
    public void beforeTestMethod(TestContext testContext) {
        var context = testContext.getApplicationContext();
        var cleaner = context.getBean(DatabaseCleaner.class);
        var executors = context.getBeansOfType(ThreadPoolTaskExecutor.class).values();

        // Wait for async Modulith listeners to finish and release row locks before TRUNCATE acquires
        // AccessExclusiveLock.
        Awaitility.await()
                .atMost(Duration.ofSeconds(5))
                .pollInterval(Duration.ofMillis(10))
                .until(() -> executors.stream()
                                .allMatch(executor -> executor.getActiveCount() == 0 && executor.getQueueSize() == 0)
                        && !cleaner.hasIncompleteEventPublications());

        cleaner.clean();
    }
}
