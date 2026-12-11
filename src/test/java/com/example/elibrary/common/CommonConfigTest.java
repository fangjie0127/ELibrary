package com.example.elibrary.common;

import java.time.Clock;
import java.time.Period;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class CommonConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(PropertiesTestConfig.class, ClockConfig.class)
            .withPropertyValues("library.loan.max-active=5", "library.loan.period=P14D",
                    "library.page.default-size=20", "library.page.max-size=100");

    @Test
    void shouldBindLoanSettingsFromProperties() {
        runner.withPropertyValues("library.loan.max-active=3", "library.loan.period=P21D")
                .run(context -> {
                    LibraryProperties properties = context.getBean(LibraryProperties.class);

                    assertThat(properties.loan().maxActive()).isEqualTo(3);
                    assertThat(properties.loan().period()).isEqualTo(Period.parse("P21D"));
                });
    }

    @Test
    void shouldBindPageSettingsFromProperties() {
        runner.withPropertyValues("library.page.default-size=7", "library.page.max-size=50")
                .run(context -> {
                    LibraryProperties properties = context.getBean(LibraryProperties.class);

                    assertThat(properties.page().defaultSize()).isEqualTo(7);
                    assertThat(properties.page().maxSize()).isEqualTo(50);
                });
    }

    @Test
    void shouldExposeUtcClockBean() {
        runner.run(context -> {
            Clock clock = context.getBean(Clock.class);

            assertThat(clock.getZone()).isEqualTo(ZoneOffset.UTC);
        });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(LibraryProperties.class)
    static class PropertiesTestConfig {
    }
}
