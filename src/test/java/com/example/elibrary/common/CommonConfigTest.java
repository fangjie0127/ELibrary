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
            .withUserConfiguration(PropertiesTestConfig.class, ClockConfig.class);

    @Test
    void shouldUseDefaultLoanPolicyWhenNothingIsConfigured() {
        runner.run(context -> {
            LibraryProperties properties = context.getBean(LibraryProperties.class);

            assertThat(properties.loan().maxActive()).isEqualTo(5);
            assertThat(properties.loan().period()).isEqualTo(Period.parse("P14D"));
        });
    }

    @Test
    void shouldOverrideBothLoanSettingsWhenConfigured() {
        runner.withPropertyValues("library.loan.max-active=3", "library.loan.period=P21D")
                .run(context -> {
                    LibraryProperties properties = context.getBean(LibraryProperties.class);

                    assertThat(properties.loan().maxActive()).isEqualTo(3);
                    assertThat(properties.loan().period()).isEqualTo(Period.parse("P21D"));
                });
    }

    @Test
    void shouldKeepDefaultMaxActiveWhenOnlyPeriodIsOverridden() {
        runner.withPropertyValues("library.loan.period=P21D")
                .run(context -> {
                    LibraryProperties properties = context.getBean(LibraryProperties.class);

                    assertThat(properties.loan().maxActive()).isEqualTo(5);
                    assertThat(properties.loan().period()).isEqualTo(Period.parse("P21D"));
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
