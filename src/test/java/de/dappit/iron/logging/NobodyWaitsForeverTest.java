// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.logging;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.Socket;
import java.net.SocketException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.HandlerMapping;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerResponse;
import org.springframework.web.reactive.handler.SimpleUrlHandlerMapping;
import org.springframework.web.reactive.socket.WebSocketHandler;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * Whoever asks gets an answer, over a real port: a live check of Iron-Flow met an error Reactor holds for fatal on a worker's thread, and a caller who waited
 * until its own clock ran out.
 *
 * <p>A test that expects no 503 measures how long nothing happened in its own try. Where that was half the limit or more, the machine stood still and not the
 * program: the try is not judged and there is another.
 */
@Timeout(120)
class NobodyWaitsForeverTest {

    private static final Duration LIMIT = Duration.ofSeconds(4);
    private static final Duration LONGER = LIMIT.plusMillis(800);
    private static final Duration PATIENCE = Duration.ofSeconds(20);
    private static final int TRIES = 5;

    /** What one try heard, and the longest time in it on which nothing happened. */
    record Heard(String what, Duration silence) {
    }

    /** What has happened to an upload, as the program sees it: each piece as it arrives. */
    private static final AtomicLong LAST_PIECE = new AtomicLong();
    private static final AtomicLong LONGEST_SILENCE = new AtomicLong();

    private static final AtomicInteger ENDED = new AtomicInteger();
    private static ConfigurableApplicationContext app;
    private static int port;
    private static HttpClient http;

    private final ListAppender<ILoggingEvent> log = new ListAppender<>();

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class App {

        @Bean
        MeterRegistry meters() {
            return new SimpleMeterRegistry();
        }

        @Bean
        RouterFunction<ServerResponse> routes() {
            return RouterFunctions.route()
                    .GET("/well", request -> ServerResponse.ok().bodyValue("well"))
                    .GET("/lost-class", request -> Mono.fromCallable(() -> {
                        throw new NoClassDefFoundError("org/example/NotInTheProgram");
                    }).subscribeOn(Schedulers.boundedElastic()).then(ServerResponse.ok().build()))
                    .GET("/fault-of-many-lines", request -> Mono.fromCallable(() -> {
                        throw new LinkageError("one\ntwo\u0085three\u2028four\u2029five");
                    }).subscribeOn(Schedulers.boundedElastic()).then(ServerResponse.ok().build()))
                    .GET("/never", request -> Mono.<ServerResponse>never().doOnCancel(ENDED::incrementAndGet))
                    .GET("/stream", request -> ServerResponse.ok().contentType(MediaType.TEXT_EVENT_STREAM)
                            .body(Flux.just("first").concatWith(Mono.just("late").delayElement(LONGER)), String.class))
                    .POST("/upload", request -> request.bodyToFlux(DataBuffer.class).map(NobodyWaitsForeverTest::arrived).reduce("", String::concat).flatMap(text -> ServerResponse.ok().bodyValue(text.length())))
                    .build();
        }

        /** A part of the management side that never answers, for the port it has of its own. */
        @Bean
        Silent silent() {
            return new Silent();
        }

        @Bean
        HandlerMapping sockets() {
            WebSocketHandler echo = session -> session.send(session.receive().map(message -> session.textMessage(message.getPayloadAsText())));
            return new SimpleUrlHandlerMapping(Map.of("/socket", echo), -1);
        }
    }

    @Endpoint(id = "silent")
    static class Silent {

        @ReadOperation
        Mono<String> never() {
            return Mono.never();
        }
    }

    @BeforeAll
    static void start() {
        app = SpringApplication.run(App.class, "--server.port=0", "--app.web.answer-within=" + LIMIT, "--spring.main.web-application-type=reactive",
                "--management.server.port=0", "--management.endpoints.web.exposure.include=silent");
        port = ((WebServerApplicationContext) app).getWebServer().getPort();
        http = HttpClient.newHttpClient();
    }

    @AfterAll
    static void stop() {
        http.close();
        app.close();
    }

    @BeforeEach
    void listen() {
        log.start();
        Stream.of(AnswerInTime.class, ProgramFaults.class).forEach(one -> ((Logger) LoggerFactory.getLogger(one)).addAppender(log));
    }

    @AfterEach
    void stopListening() {
        Stream.of(AnswerInTime.class, ProgramFaults.class).forEach(one -> ((Logger) LoggerFactory.getLogger(one)).detachAppender(log));
    }

    @Test
    void anErrorThatEndsTheWorkerStillGivesTheCallerAnAnswer_andIsCountedAndNamedOnce() throws Exception {
        double before = faults();
        List<CompletableFuture<HttpResponse<String>>> asked = Stream.of("/lost-class", "/lost-class").map(path -> http.sendAsync(request(path), HttpResponse.BodyHandlers.ofString())).toList();
        for (CompletableFuture<HttpResponse<String>> one : asked) {
            one.get(PATIENCE.toSeconds(), TimeUnit.SECONDS);
        }
        assertThat(lines("event=request.unanswered")).hasSize(2);
        for (CompletableFuture<HttpResponse<String>> one : asked) {
            HttpResponse<String> answer = one.join();
            assertThat(answer.statusCode()).isEqualTo(503);
            assertThat(answer.headers().firstValue("content-type")).hasValue("application/problem+json");
            String id = answer.body().replaceAll(".*\"requestId\":\"([^\"]+)\".*", "$1");
            assertThat(lines("event=request.unanswered")).filteredOn(line -> line.contains("request=" + id + " ")).singleElement().asString()
                    .contains("operation=GET /lost-class ", "limit=" + LIMIT);
        }

        assertThat(faults() - before).isEqualTo(2);
        assertThat(lines("event=program.fault")).as("one line a minute for each kind").hasSize(1).first().asString()
                .contains("error=NoClassDefFoundError", "org/example/NotInTheProgram", "boundedElastic");
    }

    @Test
    void workThatNeverEndsIsEnded_andTheConnectionServesTheNextRequest() throws Exception {
        int ended = ENDED.get();
        assertThat(get("/never").statusCode()).isEqualTo(503);
        assertThat(ENDED.get()).isEqualTo(ended + 1);
        assertThat(lines("event=request.unanswered")).hasSize(1);
        assertThat(judged(() -> {
            long asked = System.nanoTime();
            return new Heard(get("/well").body(), since(asked));
        })).isEqualTo("well");
    }

    @Test
    void anAnswerThatHasBegunIsLeftAlone() throws Exception {
        assertThat(judged(() -> {
            long asked = System.nanoTime();
            HttpResponse<Stream<String>> answer = http.send(request("/stream"), HttpResponse.BodyHandlers.ofLines());
            Duration untilItBegan = since(asked);
            try (Stream<String> body = answer.body()) {
                return new Heard(body.collect(Collectors.joining()), untilItBegan);
            } catch (UncheckedIOException cut) {
                return new Heard("cut off", untilItBegan);
            }
        })).containsSubsequence("first", "late");
        assertThat(lines("event=request.unanswered")).isEmpty();
    }

    @Test
    void aWebSocketMaySayNothingForLongerThanTheLimit() throws Exception {
        assertThat(judged(() -> {
            CompletableFuture<String> heard = new CompletableFuture<>();
            long asked = System.nanoTime();
            CompletableFuture<WebSocket> opening = http.newWebSocketBuilder().buildAsync(URI.create("ws://localhost:" + port + "/socket"), new WebSocket.Listener() {
                @Override
                public CompletionStage<?> onText(WebSocket from, CharSequence text, boolean last) {
                    heard.complete(text.toString());
                    return null;
                }

                @Override
                public CompletionStage<?> onClose(WebSocket from, int code, String reason) {
                    heard.complete("closed " + code);
                    return null;
                }

                @Override
                public void onError(WebSocket from, Throwable error) {
                    heard.complete("broken " + error);
                }
            });
            WebSocket socket;
            try {
                socket = opening.get(PATIENCE.toSeconds(), TimeUnit.SECONDS);
            } catch (ExecutionException refused) {
                return new Heard("refused " + refused.getCause(), since(asked));
            }
            Duration untilItOpened = since(asked);
            pause(LONGER);
            if (!heard.isDone()) {
                socket.sendText("still here", true);
            }
            String said = heard.get(PATIENCE.toSeconds(), TimeUnit.SECONDS);
            socket.abort();
            return new Heard(said, untilItOpened);
        })).isEqualTo("still here");
    }

    @Test
    void aLongUploadIsNotSilence_butAnUploadThatStopsIs() throws Exception {
        assertThat(judged(() -> upload(11, Duration.ofMillis(500)))).as("longer than the limit, and a piece every half second").isEqualTo("HTTP/1.1 200 OK");
        assertThat(lines("event=request.unanswered")).isEmpty();
        assertThat(upload(0, Duration.ZERO).what()).as("a body is announced and never comes").isEqualTo("HTTP/1.1 503 Service Unavailable");
    }

    @Test
    void aManagementPortOfItsOwnHasTheSameLimit() throws Exception {
        int management = Integer.parseInt(app.getEnvironment().getRequiredProperty("local.management.port"));
        assertThat(management).isNotEqualTo(port);
        HttpResponse<String> answer = http.send(request(management, "/actuator/silent"), HttpResponse.BodyHandlers.ofString());
        assertThat(answer.statusCode()).isEqualTo(503);
        assertThat(answer.body()).contains("\"requestId\":\"");
        assertThat(http.send(request(management, "/actuator"), HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);
    }

    @Test
    void aFaultIsNamedInOneLine() throws Exception {
        assertThat(get("/fault-of-many-lines").statusCode()).isEqualTo(503);
        assertThat(lines("event=program.fault")).singleElement().asString().contains("what=\"one two three four five\"");
    }

    @Test
    void aLimitOfNothingIsRefusedByName() {
        new ReactiveWebApplicationContextRunner().withInitializer(context -> context.getBeanFactory().setConversionService(ApplicationConversionService.getSharedInstance()))
                .withUserConfiguration(NobodyWaitsForeverAutoConfiguration.class).withPropertyValues("app.web.answer-within=0s")
                .run(context -> assertThat(context).hasFailed().getFailure().rootCause().hasMessageContaining("app.web.answer-within"));
    }

    private static double faults() {
        Counter counter = app.getBean(MeterRegistry.class).find(ProgramFaults.COUNTER).tag("error", "NoClassDefFoundError").counter();
        return counter == null ? 0 : counter.count();
    }

    private List<String> lines(String event) {
        return log.list.stream().map(ILoggingEvent::getFormattedMessage).filter(line -> line.startsWith(event)).toList();
    }

    /** What a try heard on a machine that kept up: a wrong program is wrong in every try, a machine that stood still says nothing about it. */
    private String judged(Callable<Heard> one) throws Exception {
        for (int tried = 0; tried < TRIES; tried++) {
            log.list.clear();
            Heard heard = one.call();
            if (heard.silence().compareTo(LIMIT.dividedBy(2)) < 0) {
                return heard.what();
            }
        }
        throw new AssertionError("this machine stood still for half the limit or more in each of " + TRIES + " tries: nothing was judged");
    }

    private static Duration since(long then) {
        return Duration.ofNanos(System.nanoTime() - then);
    }

    private static String arrived(DataBuffer piece) {
        somethingHappens();
        String text = piece.toString(StandardCharsets.UTF_8);
        DataBufferUtils.release(piece);
        return text;
    }

    private static void somethingHappens() {
        long now = System.nanoTime();
        LONGEST_SILENCE.accumulateAndGet(now - LAST_PIECE.getAndSet(now), Math::max);
    }

    private static void pause(Duration time) throws InterruptedException {
        new CountDownLatch(1).await(time.toMillis(), TimeUnit.MILLISECONDS);
    }

    private static HttpRequest request(String path) {
        return request(port, path);
    }

    private static HttpRequest request(int port, String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).timeout(PATIENCE).build();
    }

    private static HttpResponse<String> get(String path) throws IOException, InterruptedException {
        return http.send(request(path), HttpResponse.BodyHandlers.ofString());
    }

    /** A body in pieces with a pause before each, over a plain socket (an HTTP client reads ahead before it sends); the answer's first line. */
    private static Heard upload(int pieces, Duration pause) throws IOException, InterruptedException {
        LONGEST_SILENCE.set(0);
        LAST_PIECE.set(System.nanoTime());
        try (Socket socket = new Socket("localhost", port)) {
            socket.setSoTimeout((int) PATIENCE.toMillis());
            OutputStream out = socket.getOutputStream();
            out.write("POST /upload HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\nTransfer-Encoding: chunked\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            out.flush();
            try {
                for (int i = 0; i < pieces; i++) {
                    pause(pause);
                    out.write("5\r\npiece\r\n".getBytes(StandardCharsets.US_ASCII));
                    out.flush();
                }
                if (pieces > 0) {
                    out.write("0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                    out.flush();
                }
            } catch (SocketException answered) {
                // the program has hung up before the body ended: its answer is below, if it gave one
            }
            String answer;
            try {
                answer = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII)).readLine();
            } catch (SocketException cut) {
                answer = "cut off";
            }
            somethingHappens();
            return new Heard(answer, Duration.ofNanos(LONGEST_SILENCE.get()));
        }
    }
}
