package pl.projektgrupowy.logistics.eta.internal;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "eta.scheduling-enabled", havingValue = "true", matchIfMissing = true)
class EtaSchedulingConfiguration {}
