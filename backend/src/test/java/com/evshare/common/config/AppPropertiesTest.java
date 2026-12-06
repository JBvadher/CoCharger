package com.evshare.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Configuration;

class AppPropertiesTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
            .withUserConfiguration(Config.class)
            .withPropertyValues("app.base-url=http://localhost:5173", "app.currency=INR",
                    "app.default-time-zone=Asia/Kolkata");

    @Test
    void bindsDefaultsWithNoCorsOrigins() {
        runner.run(ctx -> {
            AppProperties props = ctx.getBean(AppProperties.class);
            assertThat(props.defaultTimeZone()).isEqualTo(ZoneId.of("Asia/Kolkata"));
            assertThat(props.cors().allowedOrigins()).isEmpty();
            assertThat(props.cors().maxAgeSeconds()).isEqualTo(3600);
        });
    }

    @Test
    void emptyEnvironmentValueMeansNoCorsOrigins() {
        runner.withPropertyValues("app.cors.allowed-origins=").run(ctx ->
                assertThat(ctx.getBean(AppProperties.class).cors().allowedOrigins()).isEmpty());
    }

    @Test
    void bindsCommaSeparatedOrigins() {
        runner.withPropertyValues("app.cors.allowed-origins=https://admin.example.com,http://localhost:3000")
                .run(ctx -> assertThat(ctx.getBean(AppProperties.class).cors().allowedOrigins())
                        .containsExactly("https://admin.example.com", "http://localhost:3000"));
    }

    @Test
    void rejectsWildcardOrigin() {
        runner.withPropertyValues("app.cors.allowed-origins=*").run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void rejectsOriginWithPath() {
        runner.withPropertyValues("app.cors.allowed-origins=https://example.com/app")
                .run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void rejectsInvalidCurrencyAndTimeZone() {
        runner.withPropertyValues("app.currency=rupees").run(ctx -> assertThat(ctx).hasFailed());
        runner.withPropertyValues("app.default-time-zone=Mars/Base").run(ctx -> assertThat(ctx).hasFailed());
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(AppProperties.class)
    static class Config {
    }
}
