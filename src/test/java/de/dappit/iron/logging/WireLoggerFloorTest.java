// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.joran.JoranConfigurator;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import ch.qos.logback.core.status.Status;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.boot.logging.LoggingInitializationContext;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.mock.env.MockEnvironment;

/**
 * The wire loggers stay at INFO and above, whatever level is set on them, and only they do: the floor's own behaviour
 * and its names. What a real client prints through it is {@link WhatCrossesTheWireTest}; what a program's
 * {@code logback-spring.xml} arms is that program's test.
 */
class WireLoggerFloorTest {

    @Test
    void theWireLoggersAreFlooredAtInfo_andNothingElseIs() {
        LoggerContext context = new LoggerContext();
        WireLoggerFloor floor = new WireLoggerFloor();
        floor.setContext(context);
        floor.start();
        context.addTurboFilter(floor);
        ListAppender<ILoggingEvent> captured = new ListAppender<>();
        captured.setContext(context);
        captured.start();
        Logger root = context.getLogger(Logger.ROOT_LOGGER_NAME);
        root.addAppender(captured);
        root.setLevel(Level.TRACE);

        for (String name : WireLoggerFloor.FLOORED) {
            Logger wire = context.getLogger(name + ".Example");
            wire.setLevel(Level.TRACE);
            assertThat(wire.isTraceEnabled()).as(name).isFalse();
            assertThat(wire.isDebugEnabled()).as(name).isFalse();
            assertThat(wire.isInfoEnabled()).as(name).isTrue();
            wire.trace("Decoded [{access_token=eyJ...}]");
            wire.debug("Writing form fields [client_secret]");
            wire.info("kept");
        }
        Logger other = context.getLogger("de.dappit.iron.access.Anything");
        other.trace("an ordinary trace line");
        Logger lookalike = context.getLogger("reactor.nettyish.Thing");
        lookalike.debug("not under reactor.netty");

        List<String> expected = new ArrayList<>(Collections.nCopies(WireLoggerFloor.FLOORED.size(), "kept"));
        expected.addAll(List.of("an ordinary trace line", "not under reactor.netty"));
        assertThat(captured.list).extracting(ILoggingEvent::getFormattedMessage).containsExactlyElementsOf(expected);
        context.stop();
    }

    @Test
    void theFlooredNamesCoverTheCodecsTheirFallbackCategoryTheClientAndNetty() {
        assertThat(WireLoggerFloor.floored("org.springframework.http.codec.json.JacksonJsonDecoder")).isTrue();
        assertThat(WireLoggerFloor.floored("org.springframework.http.codec.FormHttpMessageWriter")).isTrue();
        assertThat(WireLoggerFloor.floored("org.springframework.core.codec.StringDecoder")).isTrue();
        assertThat(WireLoggerFloor.floored("org.springframework.web.HttpLogging")).isTrue();
        assertThat(WireLoggerFloor.floored("org.springframework.web.reactive.function.client.ExchangeFunctions"))
                .isTrue();
        assertThat(WireLoggerFloor.floored("reactor.netty.http.client.HttpClient")).isTrue();
        assertThat(WireLoggerFloor.floored("org.springframework.security.web.server.SecurityWebFilterChain")).isFalse();
        assertThat(WireLoggerFloor.floored("org.springframework.http")).isFalse();
    }

    /** A program names the loggers of a client that is not on the list, in its own logback-spring.xml, and they are floored with everything under them. */
    @Test
    void aProgramFloorsNamesOfItsOwn() throws Exception {
        LoggerContext context = configured("<floored>com.example.client.wire</floored><floored>org.example.other</floored>");
        assertThat(errors(context)).isEmpty();
        assertThat(context.getLogger("com.example.client.wire").isDebugEnabled()).isFalse();
        assertThat(context.getLogger("com.example.client.wire.Frames").isTraceEnabled()).isFalse();
        assertThat(context.getLogger("com.example.client.wire").isInfoEnabled()).isTrue();
        assertThat(context.getLogger("org.example.other").isDebugEnabled()).isFalse();
        assertThat(context.getLogger("reactor.netty.http.client").isDebugEnabled()).as("the library's own list still holds").isFalse();
        assertThat(context.getLogger("com.example.client").isDebugEnabled()).isTrue();
        assertThat(context.getLogger("com.example.client.wires").isDebugEnabled()).isTrue();
        assertThat(WireLoggerFloor.floored("com.example.client.wire")).as("another program's floor knows nothing of it").isFalse();
        context.stop();
    }

    @ParameterizedTest
    @ValueSource(strings = {"com.example.client.*", "com.example.client.", ".com.example", "com.example, org.example", "com..example", "com/example/client",
            "com.example.client:", "com.example,org.example", "${NO_SUCH_NAME}", "com.${NO_SUCH_NAME}.wire"})
    void aNameNoLoggerCanHaveIsAnError(String wrong) throws Exception {
        LoggerContext context = configured("<floored>" + wrong + "</floored>");
        assertThat(errors(context)).singleElement().asString().contains("<floored>", "[" + wrong.replace("${NO_SUCH_NAME}", "NO_SUCH_NAME_IS_UNDEFINED") + "]");
        context.stop();
    }

    @Test
    void springBootDoesNotStartOnSuchAName(@TempDir Path folder) throws Exception {
        startedBySpringBoot(folder, CONFIGURATION.formatted("<floored>com.example.*</floored>"),
                start -> assertThatThrownBy(start::run).hasMessageContaining("[com.example.*]"));
    }

    /** Spring Boot has a turbo filter of its own in place while it reads the configuration: only a filter of the program's is named. */
    @Test
    void underSpringBootOnlyAFilterOfTheProgramIsNamed(@TempDir Path folder) throws Exception {
        LoggerContext program = (LoggerContext) LoggerFactory.getILoggerFactory();
        startedBySpringBoot(folder, CONFIGURATION.formatted(""), start -> {
            start.run();
            assertThat(program.getTurboFilterList()).as("the floor is armed").hasAtLeastOneElementOfType(WireLoggerFloor.class);
            assertThat(messages(program, Status.WARN)).isEmpty();
        });
        String other = "<turboFilter class=\"ch.qos.logback.classic.turbo.DuplicateMessageFilter\"/>";
        startedBySpringBoot(folder, CONFIGURATION.formatted("").replace("<configuration>", "<configuration>" + other), start -> {
            start.run();
            assertThat(messages(program, Status.WARN)).singleElement().asString().contains("not the first <turboFilter>", "DuplicateMessageFilter");
        });
    }

    /** Hands {@code check} the start of Spring Boot's logging with this configuration, and puts its default back afterwards. */
    private void startedBySpringBoot(Path folder, String configuration, Consumer<Runnable> check) throws Exception {
        Path file = Files.writeString(folder.resolve("logback-spring.xml"), configuration);
        LoggingInitializationContext program = new LoggingInitializationContext(new MockEnvironment());
        LoggingSystem logging = LoggingSystem.get(getClass().getClassLoader());
        logging.cleanUp();
        ((LoggerContext) LoggerFactory.getILoggerFactory()).getStatusManager().clear();
        logging.beforeInitialize();
        try {
            check.accept(() -> logging.initialize(program, file.toString(), null));
        } finally {
            logging.cleanUp();
            logging.beforeInitialize();
            logging.initialize(program, null, null);
        }
    }

    /** Logback hangs a nested class's logger under its outer one, and so does the floor. */
    @Test
    void aNestedClassIsUnderItsOuterOne() throws Exception {
        LoggerContext context = configured("<floored>com.example.Client</floored><floored>org.example.Other$Wire</floored>");
        assertThat(errors(context)).isEmpty();
        assertThat(context.getLogger("com.example.Client$Wire").isDebugEnabled()).isFalse();
        assertThat(context.getLogger("com.example.Client$Wire").isInfoEnabled()).isTrue();
        assertThat(context.getLogger("org.example.Other$Wire$Frame").isDebugEnabled()).isFalse();
        assertThat(context.getLogger("org.example.Other").isDebugEnabled()).isTrue();
        assertThat(context.getLogger("com.example.Clients$Wire").isDebugEnabled()).isTrue();
        assertThat(WireLoggerFloor.floored("io.lettuce.core.protocol.CommandHandler$Inner")).isTrue();
        context.stop();
    }

    /** Logback asks its turbo filters in their order: the floor stands first, and says so where it does not. */
    @Test
    void aFloorThatIsNotTheFirstTurboFilterSaysSo() throws Exception {
        String other = "<turboFilter class=\"ch.qos.logback.classic.turbo.DuplicateMessageFilter\"/>";
        LoggerContext after = read(CONFIGURATION.formatted("").replace("<configuration>", "<configuration>" + other));
        assertThat(messages(after, Status.WARN)).singleElement().asString().contains("not the first <turboFilter>", "DuplicateMessageFilter");
        assertThat(errors(after)).isEmpty();
        after.stop();
        LoggerContext first = read(CONFIGURATION.formatted("").replace("<root", other + "<root"));
        assertThat(messages(first, Status.WARN)).isEmpty();
        first.stop();
    }

    private static final String CONFIGURATION = """
            <configuration>
                <turboFilter class="de.dappit.iron.logging.WireLoggerFloor">%s</turboFilter>
                <root level="TRACE"/>
            </configuration>
            """;

    private static LoggerContext configured(String inTheFloor) throws Exception {
        return read(CONFIGURATION.formatted(inTheFloor));
    }

    private static LoggerContext read(String configuration) throws Exception {
        LoggerContext context = new LoggerContext();
        JoranConfigurator reader = new JoranConfigurator();
        reader.setContext(context);
        reader.doConfigure(new ByteArrayInputStream(configuration.getBytes(StandardCharsets.UTF_8)));
        return context;
    }

    private static List<String> errors(LoggerContext context) {
        return messages(context, Status.ERROR);
    }

    private static List<String> messages(LoggerContext context, int level) {
        return context.getStatusManager().getCopyOfStatusList().stream().filter(one -> one.getLevel() == level).map(Status::getMessage).toList();
    }

    @Test
    void furtherNames() {
        assertThat(WireLoggerFloor.floored("org.springframework.messaging.handler.HandlerMethod")).isTrue();
        assertThat(WireLoggerFloor.floored("org.springframework.web.method.HandlerMethod")).isTrue();
        assertThat(WireLoggerFloor.floored("org.springframework.messaging.handler.annotation.support.PayloadMethodArgumentResolver"))
                .isFalse();
        assertThat(WireLoggerFloor.floored("org.springframework.web.method.annotation.ModelFactory")).isFalse();
        assertThat(WireLoggerFloor.floored("org.springframework.web.method.HandlerMethodSelector")).isFalse();
    }

    /**
     * What crosses Apache HttpClient's wire (Iceberg's REST catalog and Spring Vault on HttpClient 5,
     * the AWS SDK's S3 client on HttpClient 4), what the AWS SDK's signers render (both families: the current one and
     * the legacy {@code Aws4Signer}) and what Spring GraphQL's server echoes. The clients' other loggers (routes, pools,
     * retries, the SDK's request summary of header names) stay open to an operator.
     */
    @Test
    void theFlooredNamesCoverApacheHttpClientsWireAndHeaders_theAwsSigners_andSpringGraphqlsServerEcho() {
        assertThat(WireLoggerFloor.floored("org.apache.hc.client5.http.wire")).isTrue();
        assertThat(WireLoggerFloor.floored("org.apache.hc.client5.http.headers")).isTrue();
        assertThat(WireLoggerFloor.floored("org.apache.http.wire")).isTrue();
        assertThat(WireLoggerFloor.floored("org.apache.http.headers")).isTrue();
        assertThat(WireLoggerFloor.floored("software.amazon.awssdk.http.auth.aws.internal.signer.DefaultV4RequestSigner"))
                .isTrue();
        assertThat(WireLoggerFloor.floored("software.amazon.awssdk.auth.signer.internal.AbstractAws4Signer")).isTrue();
        assertThat(WireLoggerFloor.floored("org.springframework.graphql.server.webflux.GraphQlHttpHandler")).isTrue();
        assertThat(WireLoggerFloor.floored("org.apache.hc.client5.http.impl.classic.InternalHttpClient")).isFalse();
        assertThat(WireLoggerFloor.floored("org.apache.http.impl.conn.PoolingHttpClientConnectionManager")).isFalse();
        assertThat(WireLoggerFloor.floored("software.amazon.awssdk.request")).isFalse();
        assertThat(WireLoggerFloor.floored("org.springframework.graphql.execution.DefaultExecutionGraphQlService"))
                .isFalse();
    }

    /**
     * Every Netty wire dump a floored service ships (Pulsar's shaded one, Netty's own two under their
     * default names, the two R2DBC drivers') and Pulsar's AsyncHttpClient's request echo; the clients' own loggers
     * (Pulsar's connections, its AsyncHttpClient's channel pool, Netty's HTTP/2 connection handling) stay open to an
     * operator. A driver's query log does not: a statement's text holds the literals written into it.
     */
    @Test
    void theFlooredNamesCoverEveryNettyWireDumpAServiceShips() {
        assertThat(WireLoggerFloor.floored("org.apache.pulsar.shade.io.netty.handler.logging.LoggingHandler")).isTrue();
        assertThat(WireLoggerFloor.floored("org.apache.pulsar.shade.org.asynchttpclient.netty.handler.HttpHandler"))
                .isTrue();
        assertThat(WireLoggerFloor.floored("org.asynchttpclient.netty.handler.HttpHandler"))
                .as("an AsyncHttpClient under its own name").isTrue();
        assertThat(WireLoggerFloor.floored("org.asynchttpclient.netty.channel.ChannelManager")).isFalse();
        assertThat(WireLoggerFloor.floored("io.netty.handler.logging.LoggingHandler")).isTrue();
        assertThat(WireLoggerFloor.floored("io.netty.handler.codec.http2.Http2FrameLogger")).isTrue();
        assertThat(WireLoggerFloor.floored("io.r2dbc.postgresql.client.ReactorNettyClient")).isTrue();
        assertThat(WireLoggerFloor.floored("io.asyncer.r2dbc.mysql.client.ReactorNettyClient")).isTrue();
        assertThat(WireLoggerFloor.floored("org.apache.pulsar.client.impl.ClientCnx")).isFalse();
        assertThat(WireLoggerFloor.floored("org.apache.pulsar.shade.org.asynchttpclient.netty.channel.ChannelManager"))
                .isFalse();
        assertThat(WireLoggerFloor.floored("io.netty.handler.codec.http2.Http2ConnectionHandler")).isFalse();
        assertThat(WireLoggerFloor.floored("io.r2dbc.postgresql.QUERY")).isTrue();
    }

    /**
     * Spring Cloud Gateway's relayed-header echo (its observation filter), Lettuce's command and reply dumps, and
     * HttpURLConnection's header dumps (HTTPS ones too: its HTTPS connection
     * is the same class); the gateway's route matching and response observation, Lettuce's connection handling and
     * reconnects stay open to an operator.
     */
    @Test
    void theFlooredNamesCoverTheGatewaysHeaderEcho_lettucesCommandAndReplyDumps_andHttpUrlConnection() {
        assertThat(WireLoggerFloor.floored(
                "org.springframework.cloud.gateway.filter.headers.observation.ObservedRequestHttpHeadersFilter")).isTrue();
        assertThat(WireLoggerFloor.floored("io.lettuce.core.protocol.CommandEncoder")).isTrue();
        assertThat(WireLoggerFloor.floored("io.lettuce.core.protocol.CommandHandler")).isTrue();
        assertThat(WireLoggerFloor.floored("sun.net.www.protocol.http.HttpURLConnection")).isTrue();
        assertThat(WireLoggerFloor.floored(
                "org.springframework.cloud.gateway.filter.headers.observation.ObservedResponseHttpHeadersFilter"))
                .isFalse();
        assertThat(WireLoggerFloor.floored("org.springframework.cloud.gateway.handler.RoutePredicateHandlerMapping"))
                .isFalse();
        assertThat(WireLoggerFloor.floored("io.lettuce.core.protocol.DefaultEndpoint")).isFalse();
        assertThat(WireLoggerFloor.floored("io.lettuce.core.protocol.ConnectionWatchdog")).isFalse();
        assertThat(WireLoggerFloor.floored("sun.net.www.protocol.http.HttpURLConnectionTimeout")).isFalse();
    }
}
