package pl.projektgrupowy.logistics.testsupport;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import pl.projektgrupowy.logistics.access.internal.AccessSecurityTestConfig;

@TestConfiguration(proxyBeanMethods = false)
@Import(AccessSecurityTestConfig.class)
class WebSliceSecurityConfig {

    @Bean
    @ConditionalOnMissingBean
    JwtDecoder testJwtDecoder() {
        return token -> {
            throw new BadJwtException("Test JwtDecoder does not decode raw tokens; use jwt() request post-processor");
        };
    }
}
