// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.logging;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.LoggerContext;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.instrumentation.logback.appender.v1_0.OpenTelemetryAppender;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.logs.SdkLoggerProvider;
import io.opentelemetry.sdk.logs.data.LogRecordData;
import io.opentelemetry.sdk.logs.export.LogRecordExporter;
import io.opentelemetry.sdk.logs.export.SimpleLogRecordProcessor;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * <b>A service that declares the Logback {@link OpenTelemetryAppender} exports its log records over OTLP</b>,
 * because shipping this module installs the appender into the service's {@code OpenTelemetry}. The appender exports
 * nothing until {@link OpenTelemetryAppender#install(OpenTelemetry)} is called, and Spring Boot calls it nowhere: a
 * service without the installer declares an OTLP logs endpoint that no record reaches.
 *
 * <p>The auto-configurations are the ones Spring Boot loads: this module's {@code AutoConfiguration.imports}, read from
 * the classpath as Boot reads it. A Logback appender on the root logger, as the services' {@code logback-spring.xml}
 * declare it; the OpenTelemetry of the context over an in-memory exporter.
 */
class OtelLogbackAppenderAutoConfigurationTest {

    @Test
    void aRecordLoggedByTheApplicationReachesItsLogExporter() {
        Exported exported = new Exported();
        String line = "exported record " + UUID.randomUUID();
        withAppender(appender -> contextOver(exported).run(context -> {
            assertThat(context).hasNotFailed()
                    .hasSingleBean(OtelLogbackAppenderAutoConfiguration.OtelLogbackAppenderInstalled.class);
            LoggerFactory.getLogger("de.dappit.iron.probe").info(line);
            assertThat(exported.bodies()).as("the record, exported through the application's OpenTelemetry").contains(line);
        }));
    }

    /** Control: the defect itself. Without an installer the same appender exports nothing. */
    @Test
    void withoutTheInstaller_theAppenderExportsNothing() {
        Exported exported = new Exported();
        String line = "control record " + UUID.randomUUID();
        withAppender(appender -> new ApplicationContextRunner().withBean(OpenTelemetry.class, exported::openTelemetry)
                .run(context -> {
                    LoggerFactory.getLogger("de.dappit.iron.probe").info(line);
                    assertThat(exported.bodies()).doesNotContain(line);
                }));
    }

    /** A context without an {@code OpenTelemetry} (no starter) starts and installs nothing. */
    @Test
    void withoutAnOpenTelemetry_theContextStartsAndInstallsNothing() {
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(ownAutoConfigurations()))
                .run(context -> assertThat(context).hasNotFailed()
                        .doesNotHaveBean(OtelLogbackAppenderAutoConfiguration.OtelLogbackAppenderInstalled.class));
    }

    private static ApplicationContextRunner contextOver(Exported exported) {
        Class<?>[] own = ownAutoConfigurations();
        assertThat(own).as("this module's AutoConfiguration.imports registers its auto-configuration").isNotEmpty();
        return new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(own))
                .withBean(OpenTelemetry.class, exported::openTelemetry);
    }

    /** This module's entries of the {@code AutoConfiguration.imports} files on the classpath, as Spring Boot reads them. */
    private static Class<?>[] ownAutoConfigurations() {
        ClassLoader loader = OtelLogbackAppenderAutoConfigurationTest.class.getClassLoader();
        return ImportCandidates.load(AutoConfiguration.class, loader).getCandidates().stream()
                .filter(name -> name.startsWith(OtelLogbackAppenderAutoConfigurationTest.class.getPackageName() + "."))
                .map(name -> {
                    try {
                        return Class.forName(name, false, loader);
                    } catch (ClassNotFoundException e) {
                        throw new IllegalStateException("an imports entry names no class: " + name, e);
                    }
                })
                .toArray(Class<?>[]::new);
    }

    /** Attaches a started appender to the root logger for {@code body}, as a logback-spring.xml would; detaches it after. */
    private static void withAppender(Consumer<OpenTelemetryAppender> body) {
        LoggerContext logback = (LoggerContext) LoggerFactory.getILoggerFactory();
        OpenTelemetryAppender appender = new OpenTelemetryAppender();
        appender.setContext(logback);
        appender.setName("OTEL-" + UUID.randomUUID());
        appender.start();
        ch.qos.logback.classic.Logger root = logback.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        root.addAppender(appender);
        try {
            body.accept(appender);
        } finally {
            root.detachAppender(appender);
            appender.stop();
        }
    }

    /** An OpenTelemetry whose log records land in a list, synchronously. */
    private static final class Exported implements LogRecordExporter {

        private final List<LogRecordData> records = new CopyOnWriteArrayList<>();

        OpenTelemetry openTelemetry() {
            return OpenTelemetrySdk.builder()
                    .setLoggerProvider(SdkLoggerProvider.builder()
                            .addLogRecordProcessor(SimpleLogRecordProcessor.create(this)).build())
                    .build();
        }

        List<String> bodies() {
            return records.stream().map(record -> record.getBodyValue() == null ? null : record.getBodyValue().asString())
                    .toList();
        }

        @Override
        public CompletableResultCode export(Collection<LogRecordData> logs) {
            records.addAll(logs);
            return CompletableResultCode.ofSuccess();
        }

        @Override
        public CompletableResultCode flush() {
            return CompletableResultCode.ofSuccess();
        }

        @Override
        public CompletableResultCode shutdown() {
            return CompletableResultCode.ofSuccess();
        }
    }
}
