package com.big4.dsatracker;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Component;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// Guards against a startup failure that slice/unit tests cannot see: a Spring bean with
// several constructors and none marked @Autowired fails with "No default constructor found"
// only when the full application starts (this happened with PracticeService).
class BeanConstructorTest {

    @Test
    void beansWithSeveralConstructorsMarkOneAsAutowired() throws Exception {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Component.class));   // also @Service, @RestController...

        List<String> problems = new ArrayList<>();
        for (BeanDefinition bean : scanner.findCandidateComponents("com.big4.dsatracker")) {
            Class<?> type = Class.forName(bean.getBeanClassName());
            Constructor<?>[] constructors = type.getDeclaredConstructors();
            boolean hasNoArg = Arrays.stream(constructors).anyMatch(c -> c.getParameterCount() == 0);
            long autowired = Arrays.stream(constructors).filter(c -> c.isAnnotationPresent(Autowired.class)).count();
            if (constructors.length > 1 && !hasNoArg && autowired != 1) {
                problems.add(type.getSimpleName());
            }
        }
        assertThat(problems).as("beans needing exactly one @Autowired constructor").isEmpty();
    }
}
