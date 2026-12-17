package pl.projektgrupowy.logistics.testsupport;

import org.springframework.test.context.TestContext;
import org.springframework.test.context.TestExecutionListener;

class DatabaseCleanerTestExecutionListener implements TestExecutionListener {

    @Override
    public void beforeTestMethod(TestContext testContext) {
        testContext.getApplicationContext().getBean(DatabaseCleaner.class).clean();
    }
}
