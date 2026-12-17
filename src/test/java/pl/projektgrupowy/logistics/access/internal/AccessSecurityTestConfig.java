package pl.projektgrupowy.logistics.access.internal;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;

@TestConfiguration(proxyBeanMethods = false)
@Import({SecurityConfiguration.class, SecurityContextCurrentParticipant.class})
public class AccessSecurityTestConfig {}
