// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.logging;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.instrumentation.logback.appender.v1_0.OpenTelemetryAppender;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;

/**
 * THE installer of the Logback {@link OpenTelemetryAppender}, for every application that declares it in its
 * {@code logback-spring.xml}. The appender writes to nothing until {@link OpenTelemetryAppender#install(OpenTelemetry)}
 * hands it an {@link OpenTelemetry}: it keeps the first records (1,000 by default), replays them on the install, and drops
 * every record after them until then. Spring Boot's {@code spring-boot-starter-opentelemetry} builds the log record
 * exporter ({@code management.opentelemetry.logging.export.otlp.endpoint}) and installs no appender, so a service that
 * declared the endpoint and the appender and no installer exported no log record over OTLP. This
 * auto-configuration installs it in every application that ships this module, so none needs a component of its own.
 *
 * <p>Ordered after Boot's SDK auto-configuration, whose {@code OpenTelemetry} bean it installs; a context without one
 * (no starter) installs nothing.
 */
@AutoConfiguration(afterName = "org.springframework.boot.opentelemetry.autoconfigure.OpenTelemetrySdkAutoConfiguration")
@ConditionalOnClass({OpenTelemetryAppender.class, OpenTelemetry.class})
public class OtelLogbackAppenderAutoConfiguration {

    /** Installs the appender into the application's {@code OpenTelemetry}; the bean records which one it was given. */
    @Bean
    @ConditionalOnBean(OpenTelemetry.class)
    OtelLogbackAppenderInstalled otelLogbackAppenderInstalled(OpenTelemetry openTelemetry) {
        OpenTelemetryAppender.install(openTelemetry);
        return new OtelLogbackAppenderInstalled(openTelemetry);
    }

    /** The appender of this application's Logback context writes to {@code openTelemetry}. */
    public record OtelLogbackAppenderInstalled(OpenTelemetry openTelemetry) {
    }
}
