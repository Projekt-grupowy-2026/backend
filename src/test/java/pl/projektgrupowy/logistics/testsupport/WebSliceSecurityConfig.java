package pl.projektgrupowy.logistics.testsupport;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.ImportSelector;
import org.springframework.core.type.AnnotationMetadata;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;

@TestConfiguration(proxyBeanMethods = false)
@Import(WebSliceSecurityConfig.SecurityBeansImportSelector.class)
class WebSliceSecurityConfig {

    @Bean
    @ConditionalOnMissingBean
    JwtDecoder testJwtDecoder() {
        return token -> {
            throw new BadJwtException("Test JwtDecoder does not decode raw tokens; use jwt() request post-processor");
        };
    }

    static class SecurityBeansImportSelector implements ImportSelector {

        @Override
        public String[] selectImports(AnnotationMetadata importingClassMetadata) {
            return new String[] {
                "pl.projektgrupowy.logistics.access.internal.SecurityConfiguration",
                "pl.projektgrupowy.logistics.access.internal.SecurityContextCurrentParticipant"
            };
        }
    }
}
