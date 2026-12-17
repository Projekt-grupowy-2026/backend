package pl.projektgrupowy.logistics;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.net.URL;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

class ControllerSecurityPolicyTest {

    private static final String BASE_PACKAGE = LogisticsApplication.class.getPackageName();

    @Test
    void shouldDeclareDefaultDenyAndExplicitHandlerPolicies_whenInspectingAllRestControllers() {
        // given
        List<Class<?>> controllers = findProductionClassesAnnotatedWith(RestController.class);

        // then
        assertThat(controllers).isNotEmpty();
        for (Class<?> controller : controllers) {
            PreAuthorize classPolicy = controller.getDeclaredAnnotation(PreAuthorize.class);
            assertThat(classPolicy)
                    .as("Controller %s must declare @PreAuthorize(\"denyAll()\")", controller.getName())
                    .isNotNull();
            assertThat(classPolicy.value().trim())
                    .as("Controller %s class-level @PreAuthorize must be denyAll()", controller.getName())
                    .isEqualTo("denyAll()");

            List<Method> handlerMethods = Arrays.stream(controller.getDeclaredMethods())
                    .filter(method -> !method.isSynthetic())
                    .filter(method -> AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class))
                    .toList();
            assertThat(handlerMethods)
                    .as("Controller %s must expose at least one request-mapping handler", controller.getName())
                    .isNotEmpty();

            for (Method handler : handlerMethods) {
                PreAuthorize methodPolicy = handler.getDeclaredAnnotation(PreAuthorize.class);
                assertThat(methodPolicy)
                        .as(
                                "Handler %s#%s must declare an explicit @PreAuthorize policy",
                                controller.getName(), handler.getName())
                        .isNotNull();
                assertThat(methodPolicy.value())
                        .as(
                                "Handler %s#%s @PreAuthorize expression must not be blank",
                                controller.getName(), handler.getName())
                        .isNotBlank();
            }
        }
    }

    @Test
    void shouldEnableMethodSecurity_whenInspectingProductionConfigurations() {
        // given
        List<Class<?>> configurations = findProductionClassesAnnotatedWith(Configuration.class);

        // then
        assertThat(configurations)
                .as("At least one production @Configuration must enable @EnableMethodSecurity")
                .anyMatch(config -> AnnotatedElementUtils.hasAnnotation(config, EnableMethodSecurity.class));
    }

    private static List<Class<?>> findProductionClassesAnnotatedWith(
            Class<? extends java.lang.annotation.Annotation> annotationType) {
        URL mainCodeSource =
                LogisticsApplication.class.getProtectionDomain().getCodeSource().getLocation();
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(annotationType));

        return scanner.findCandidateComponents(BASE_PACKAGE).stream()
                .map(BeanDefinition::getBeanClassName)
                .filter(Objects::nonNull)
                .map(ControllerSecurityPolicyTest::loadClass)
                .filter(clazz -> Objects.equals(
                        clazz.getProtectionDomain().getCodeSource().getLocation(), mainCodeSource))
                .toList();
    }

    private static Class<?> loadClass(String className) {
        try {
            return Class.forName(className);
        } catch (ClassNotFoundException ex) {
            throw new IllegalStateException("Failed to load scanned class: " + className, ex);
        }
    }
}
