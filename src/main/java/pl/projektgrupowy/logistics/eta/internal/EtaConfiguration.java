package pl.projektgrupowy.logistics.eta.internal;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(EtaProperties.class)
class EtaConfiguration {

    @Bean
    EtaCalculator etaCalculator(DistanceCalculator distanceCalculator, EtaProperties etaProperties) {
        return new EtaCalculator(distanceCalculator, etaProperties);
    }
}
