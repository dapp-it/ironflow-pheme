// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.Socket;
import java.net.SocketException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.server.RequestPath;
import org.springframework.http.server.reactive.HttpHandler;
import org.springframework.http.server.reactive.ReactorHttpHandlerAdapter;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpRequestDecorator;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.http.server.reactive.MockServerHttpResponse;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;

/**
 * When an answer begins, what a refusal is and what the log says of it: {@link AnswerInTime} before a handler of one line, on a reactor-netty server of its own.
 * A request that must be refused never ends by itself, and an answer that must be left alone has begun before anything waits.
 */
@Timeout(120)
class AnswerInTimeTest {

    private static final Duration LIMIT = Duration.ofSeconds(1);
    private static final Duration AMPLE_LIMIT = Duration.ofSeconds(5);
    private static final Duration AMPLE = Duration.ofMinutes(1);

    private final ListAppender<ILoggingEvent> log = new ListAppender<>();
    private final HttpClient http = HttpClient.newHttpClient();
    private DisposableServer server;

    @BeforeEach
    void listen() {
        log.list = new CopyOnWriteArrayList<>();
        log.start();
        ((Logger) LoggerFactory.getLogger(AnswerInTime.class)).addAppender(log);
    }

    @AfterEach
    void stop() {
        ((Logger) LoggerFactory.getLogger(AnswerInTime.class)).detachAppender(log);
        http.shutdownNow();
        if (server != null) {
            server.disposeNow();
        }
    }

    @Test
    void whatIsDoneBeforeTheFirstByteIsWorkWithinTheLimit() throws Exception {
        serve((request, response) -> {
            response.beforeCommit(Mono::never);
            return response.writeWith(text(response, "well"));
        });
        assertRefused(get());
    }

    @Test
    void anAnswerThatIsReadyAndNotSentHasNotBegun() throws Exception {
        serve((request, response) -> response.setComplete().then(Mono.never()));
        assertRefused(get());
    }

    @Test
    void anAnswerWhoseFirstByteIsSentIsLeftAlone() throws Exception {
        serve((request, response) -> response.writeAndFlushWith(Flux.concat(Mono.just("first "), Mono.just("last").delayElement(AMPLE_LIMIT.plusSeconds(1))).map(piece -> text(response, piece))), AMPLE_LIMIT, AMPLE);
        assertThat(get().body()).isEqualTo("first last");
        assertThat(lines()).isEmpty();
    }

    @Test
    void theRefusalIsSentByItself() throws Exception {
        AtomicInteger asked = new AtomicInteger();
        serve((request, response) -> {
            response.beforeCommit(() -> Mono.<Void>never().doOnSubscribe(one -> asked.incrementAndGet()));
            return Mono.never();
        });
        assertRefused(get());
        assertThat(asked).hasValue(0);
    }

    @Test
    void theRefusalHasHeadersOfItsOwnOnly() throws Exception {
        serve((request, response) -> {
            prepare(response);
            return Mono.never();
        });
        HttpResponse<String> answer = get();
        assertRefused(answer);
        assertThat(answer.headers().map().keySet()).containsExactlyInAnyOrder("content-type", "content-length", "cache-control");
    }

    @Test
    void aHeadRequestIsRefusedWithoutABody_andTheConnectionServesTheNextRequest() throws Exception {
        serve((request, response) -> request.getPath().value().equals("/well") ? response.writeWith(text(response, "well")) : Mono.never());
        try (Socket socket = new Socket("localhost", server.port())) {
            socket.setSoTimeout((int) AMPLE.toMillis());
            socket.getOutputStream().write("HEAD / HTTP/1.1\r\nHost: localhost\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            BufferedReader heard = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
            List<String> refused = Stream.generate(() -> read(heard)).takeWhile(line -> !line.isEmpty()).toList();
            assertThat(refused.getFirst()).startsWith("HTTP/1.1 503 ");
            assertThat(refused).contains("Content-Type: application/problem+json");
            socket.getOutputStream().write("GET /well HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            assertThat(read(heard)).as("nothing stands between the two answers").startsWith("HTTP/1.1 200 ");
            assertThat(heard.lines().toList()).endsWith("well");
        }
    }

    @Test
    void theLineIsWrittenWhenTheRefusalIsSent() throws Exception {
        CountDownLatch ended = new CountDownLatch(1);
        CountDownLatch goOn = new CountDownLatch(1);
        serve(onTheServersOwnThread(ended, goOn));
        CompletableFuture<HttpResponse<String>> asked = http.sendAsync(request(), HttpResponse.BodyHandlers.ofString());
        ended.await();
        TimeUnit.MILLISECONDS.sleep(500);   // room for a line that would come too early
        assertThat(lines()).as("the server's thread is taken, so nothing is sent yet").isEmpty();
        goOn.countDown();
        assertRefused(asked.get());
    }

    @Test
    void aRefusalThatCannotBeSentEndsWithTheConnection_andTheLineSaysSo() throws Exception {
        CountDownLatch goOn = new CountDownLatch(1);
        serve(onTheServersOwnThread(new CountDownLatch(1), goOn), LIMIT, Duration.ofMillis(100));
        try (Socket socket = new Socket("localhost", server.port())) {
            socket.setSoTimeout((int) AMPLE.toMillis());
            socket.getOutputStream().write("GET / HTTP/1.1\r\nHost: localhost\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            assertThat(line()).contains("no 503 could be sent, so the connection is closed");
            goOn.countDown();
            assertClosed(socket);
        }
    }

    @Test
    void aCallerWhoLeavesBeforeTheRefusalIsSentIsNamed() {
        CountDownLatch refusing = new CountDownLatch(1);
        MockServerHttpResponse response = onAnotherServer();
        response.beforeCommit(() -> Mono.<Void>never().doOnSubscribe(one -> refusing.countDown()));
        Disposable caller = new AnswerInTime((request, same) -> Mono.never(), Duration.ofMillis(50), AMPLE).handle(MockServerHttpRequest.get("/").build(), response).subscribe();
        await(refusing);
        assertThat(lines()).isEmpty();
        caller.dispose();
        assertThat(lines()).singleElement().asString().contains("the caller was gone before 503 was sent");
    }

    @Test
    void onAnotherServerTheRefusalHasHeadersOfItsOwnOnlyToo() {
        MockServerHttpResponse response = onAnotherServer();
        prepare(response);
        refuse((request, same) -> Mono.never(), MockServerHttpRequest.get("/").build(), response);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getHeaders().headerNames()).containsExactlyInAnyOrder("Content-Type", "Content-Length", "Cache-Control");
        assertThat(response.getCookies()).isEmpty();
        assertThat(lines()).singleElement().asString().contains("503 was sent");
    }

    @Test
    void onAnotherServerARefusalThatCannotBeSentEndsWithAnErrorInTime() {
        MockServerHttpResponse before = onAnotherServer();
        before.beforeCommit(Mono::never);
        assertThatThrownBy(() -> refuse((request, same) -> Mono.never(), MockServerHttpRequest.get("/").build(), before)).hasRootCauseInstanceOf(TimeoutException.class);
        MockServerHttpResponse within = onAnotherServer();
        within.beforeCommit(Mono::never);
        assertThatThrownBy(() -> refuse((request, same) -> same.writeWith(text(same, "well")), MockServerHttpRequest.get("/").build(), within)).hasMessageContaining("another answer is being written");
        assertThat(lines()).hasSize(2).allSatisfy(line -> assertThat(line).contains("no 503 could be sent, so the connection is closed"));
    }

    @Test
    void theOperationIsNamedInOneLine() throws Exception {
        ServerHttpRequest request = new ServerHttpRequestDecorator(MockServerHttpRequest.get("/").build()) {
            @Override
            public RequestPath getPath() {
                return RequestPath.parse("/a\nb\u0085c\u2028d\u2029e\u202Ef", "");
            }
        };
        refuse((same, response) -> Mono.never(), request, onAnotherServer());
        assertThat(line()).contains("operation=GET /a?b?c?d?e?f limit=");
    }

    private static String read(BufferedReader from) {
        try {
            return from.readLine();
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
    }

    private static void refuse(HttpHandler program, ServerHttpRequest request, ServerHttpResponse response) {
        new AnswerInTime(program, Duration.ofMillis(50), Duration.ofMillis(200)).handle(request, response).block(AMPLE);
    }

    /** Takes the server's own thread, as blocking code does, until the test lets it go; {@code ended} when the limit has ended the work. */
    private static HttpHandler onTheServersOwnThread(CountDownLatch ended, CountDownLatch goOn) {
        return (request, response) -> Mono.<Void>create(sink -> {
            sink.onCancel(ended::countDown);
            await(goOn);
        });
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    /** A server that is not reactor-netty: what its answer says of itself is all there is. */
    private static MockServerHttpResponse onAnotherServer() {
        return new MockServerHttpResponse() {
            @Override
            @SuppressWarnings("unchecked")
            public <T> T getNativeResponse() {
                return (T) this;
            }
        };
    }

    private static void prepare(ServerHttpResponse response) {
        response.getHeaders().set("X-Prepared", "one");
        response.getHeaders().set("Cache-Control", "public, max-age=3600");
        response.addCookie(ResponseCookie.from("PREPARED", "two").build());
    }

    private static Mono<DataBuffer> text(ServerHttpResponse response, String text) {
        return Mono.fromSupplier(() -> response.bufferFactory().wrap(text.getBytes(StandardCharsets.UTF_8)));
    }

    private void serve(HttpHandler program) {
        serve(program, LIMIT, AMPLE);
    }

    private void serve(HttpHandler program, Duration limit, Duration refusal) {
        server = HttpServer.create().port(0).handle(new ReactorHttpHandlerAdapter(new AnswerInTime(program, limit, refusal))).bindNow();
    }

    private HttpRequest request() {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + server.port() + "/")).version(HttpClient.Version.HTTP_1_1).timeout(AMPLE).build();
    }

    private HttpResponse<String> get() throws IOException, InterruptedException {
        return http.send(request(), HttpResponse.BodyHandlers.ofString());
    }

    private void assertRefused(HttpResponse<String> answer) throws InterruptedException {
        assertThat(answer.statusCode()).isEqualTo(503);
        assertThat(answer.headers().firstValue("content-type")).hasValue("application/problem+json");
        assertThat(answer.headers().firstValue("cache-control")).hasValue("no-store");
        assertThat(answer.body()).contains("\"requestId\":\"");
        assertThat(line()).contains("nothing answered, the work was ended and 503 was sent");
        assertThat(lines()).hasSize(1);
    }

    private static void assertClosed(Socket socket) throws IOException {
        try {
            socket.getInputStream().readAllBytes();   // ends only when the server closes: the request asked for a connection that stays
        } catch (SocketException closed) {
            assertThat(closed).hasMessageContaining("reset");
        }
    }

    /** The first line, when it is there: the caller may hear of the 503 a moment before the program writes that it was sent. */
    private String line() throws InterruptedException {
        while (lines().isEmpty()) {
            TimeUnit.MILLISECONDS.sleep(20);
        }
        return lines().getFirst();
    }

    private List<String> lines() {
        return log.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    }
}
