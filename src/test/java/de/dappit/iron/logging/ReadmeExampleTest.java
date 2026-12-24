// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.logging;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.joran.JoranConfigurator;
import ch.qos.logback.core.status.Status;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** What the library's README shows a program to write does what the README says, and its table of loggers is the floor's list. */
class ReadmeExampleTest {

    private static final String README = "iron.library.readme";
    private static final String NO_README = "only the library's own repository has this README, and its pom names it";
    private static final String EXCLUDED = "de.dappit.iron.logging.NobodyWaitsForeverAutoConfiguration";
    private static final String EXAMPLE = """
            <configuration>
                <turboFilter class="de.dappit.iron.logging.WireLoggerFloor"><floored>com.example.client.wire</floored></turboFilter>
                <include resource="org/springframework/boot/logging/logback/defaults.xml"/>
                <include resource="org/springframework/boot/logging/logback/console-appender.xml"/>
                <root level="INFO">
                    <appender-ref ref="CONSOLE"/>
                </root>
                <logger name="reactor.netty" level="DEBUG"/>
                <logger name="com.example.client" level="DEBUG"/>
            </configuration>
            """;

    @Test
    void theExampleOfTheReadmeKeepsAWireLoggerAtInfoThoughItAsksForDebug() throws Exception {
        LoggerContext context = new LoggerContext();
        JoranConfigurator reader = new JoranConfigurator();
        reader.setContext(context);
        reader.doConfigure(new ByteArrayInputStream(EXAMPLE.getBytes(StandardCharsets.UTF_8)));

        assertThat(context.getStatusManager().getCopyOfStatusList()).as("Logback read every line").noneMatch(one -> one.getLevel() >= Status.WARN);
        Logger wire = context.getLogger("reactor.netty.http.client");
        assertThat(wire.getEffectiveLevel()).as("the example asks for DEBUG").isEqualTo(Level.DEBUG);
        assertThat(wire.isDebugEnabled()).as("and the floor refuses it").isFalse();
        assertThat(wire.isInfoEnabled()).isTrue();
        assertThat(context.getLogger("com.example.client.wire").isDebugEnabled()).as("nor the name the program gives the floor itself").isFalse();
        assertThat(context.getLogger("com.example.client").isDebugEnabled()).as("every other logger keeps its level").isTrue();
        context.stop();
    }

    @Test
    void theExclusionOfTheReadmeLeavesOutTheLimitAndTheCount() {
        ReactiveWebApplicationContextRunner program = new ReactiveWebApplicationContextRunner().withUserConfiguration(App.class)
                .withInitializer(context -> context.getBeanFactory().setConversionService(ApplicationConversionService.getSharedInstance()));
        program.run(context -> assertThat(context).hasBean("answerInTime").hasSingleBean(ProgramFaults.class));
        program.withPropertyValues("spring.autoconfigure.exclude: " + EXCLUDED)
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean("answerInTime").doesNotHaveBean(ProgramFaults.class));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class App {

        @Bean
        MeterRegistry meters() {
            return new SimpleMeterRegistry();
        }
    }

    @Test
    @EnabledIfSystemProperty(named = README, matches = ".+", disabledReason = NO_README)
    void theReadmeShowsTheExampleWordForWord() throws IOException {
        assertThat(readme()).contains("```xml\n" + EXAMPLE + "```\n").contains("`spring.autoconfigure.exclude: " + EXCLUDED + "`");
    }

    /** What the README promises is what the floor holds: its table names each logger of the list once, and no other. */
    @Test
    @EnabledIfSystemProperty(named = README, matches = ".+", disabledReason = NO_README)
    void theTableOfTheReadmeNamesTheLoggersOfTheList() throws IOException {
        List<String> rows = readme().lines().filter(line -> line.startsWith("| ")).map(row -> row.split("\\|")[3]).toList();
        assertThat(rows.stream().flatMap(names -> Pattern.compile("`([^`]+)`").matcher(names).results()).map(name -> name.group(1)))
                .containsExactlyInAnyOrderElementsOf(WireLoggerFloor.FLOORED);
    }

    private static String readme() throws IOException {
        return Files.readString(Path.of(System.getProperty(README)));
    }
}
