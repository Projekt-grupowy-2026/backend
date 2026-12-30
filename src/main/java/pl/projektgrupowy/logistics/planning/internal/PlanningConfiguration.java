package pl.projektgrupowy.logistics.planning.internal;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RoutePlanningProperties.class)
class PlanningConfiguration {}
