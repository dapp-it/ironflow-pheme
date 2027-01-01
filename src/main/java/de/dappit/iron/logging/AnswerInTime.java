// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.logging;

import io.netty.buffer.Unpooled;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.HttpHandler;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpRequestDecorator;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.http.server.reactive.ServerHttpResponseDecorator;
import org.springframework.util.ClassUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.netty.http.server.HttpServerResponse;

/**
 * Whoever asks gets an answer. Reactor holds some errors for fatal (a class that is not in the program, no memory) and throws them on
 * the worker's thread instead of handing them on: nothing reaches the request, the connection stays open and the caller waits until its own clock
 * runs out. A chain that simply never ends looks the same.
 *
 * <p>So every request has a limit. When nothing has happened on it for that long, its work is ended and the caller gets 503 with the request's id; the log names
 * the operation with the same id, and says what became of the 503. Something happens when a piece of the request's body arrives: a long upload is not silence. An answer
 * begins when the server sends its first byte: what a program does before that is work. An answer that has begun (an event stream, a download, a WebSocket) is an
 * answer, and nothing here touches it.
 *
 * <p>Outside every filter: a filter can be what never ends.
 */
final class AnswerInTime implements HttpHandler {

    private static final Logger LOG = LoggerFactory.getLogger(AnswerInTime.class);
    private static final Duration REFUSAL = Duration.ofSeconds(2);
    private static final boolean ON_NETTY = ClassUtils.isPresent("reactor.netty.http.server.HttpServerResponse", AnswerInTime.class.getClassLoader());

    private final HttpHandler next;
    private final Duration limit;
    private final Duration refusal;

    AnswerInTime(HttpHandler next, Duration limit) {
        this(next, limit, REFUSAL);
    }

    AnswerInTime(HttpHandler next, Duration limit, Duration refusal) {
        this.next = next;
        this.limit = limit;
        this.refusal = refusal;
    }

    @Override
    public Mono<Void> handle(ServerHttpRequest request, ServerHttpResponse response) {
        return Mono.defer(() -> {
            AtomicLong last = new AtomicLong(System.nanoTime());
            AtomicBoolean late = new AtomicBoolean();
            ServerHttpRequest heard = new ServerHttpRequestDecorator(request) {
                @Override
                public Flux<DataBuffer> getBody() {
                    return super.getBody().doOnNext(piece -> last.set(System.nanoTime()));
                }
            };
            Mono<Void> silence = silence(last).then(Mono.defer(() -> {
                if (begun(response)) {
                    return Mono.never();
                }
                late.set(true);
                return Mono.empty();
            }));
            return next.handle(heard, response).takeUntilOther(silence).then(Mono.defer(() -> late.get() ? refuse(request, response) : Mono.empty()));
        });
    }

    private Mono<Void> silence(AtomicLong last) {
        return Mono.defer(() -> {
            Duration left = limit.minusNanos(System.nanoTime() - last.get());
            return left.isPositive() ? Mono.delay(left).then(silence(last)) : Mono.empty();
        });
    }

    /**
     * The refusal and its one line in the log. It carries headers of its own only, and it has {@link #REFUSAL} to be sent: after that the request ends
     * with an error, on which the server closes the connection. The line is written when it is known what became of the refusal.
     */
    private Mono<Void> refuse(ServerHttpRequest request, ServerHttpResponse response) {
        byte[] body = ("{\"title\":\"Service Unavailable\",\"status\":503,\"detail\":\"This service did not answer in time. Whether the work was done is not known.\",\"requestId\":\""
                + request.getId() + "\"}").getBytes(StandardCharsets.UTF_8);
        return (ON_NETTY && Netty.serves(response) ? Netty.refusal(response, body) : refusal(response, body)).timeout(refusal)
                .doOnSuccess(sent -> log(request, "503 was sent"))
                .doOnError(unsent -> log(request, "no 503 could be sent, so the connection is closed (" + OneLine.of(unsent.toString(), " ") + ")"))
                .doOnCancel(() -> log(request, "the caller was gone before 503 was sent"));
    }

    private void log(ServerHttpRequest request, String outcome) {
        LOG.error("event=request.unanswered request={} operation={} {} limit={}: nothing answered, the work was ended and {}",
                request.getId(), request.getMethod(), OneLine.of(request.getPath().value(), "?"), limit, outcome);
    }

    /** Whether the answer is on its way to the caller. Asked of the server itself where that is reactor-netty; elsewhere a status can no longer be set then. */
    private static boolean begun(ServerHttpResponse response) {
        return ON_NETTY && Netty.serves(response) ? Netty.begun(response) : !response.setStatusCode(response.getStatusCode());
    }

    private static Mono<Void> refusal(ServerHttpResponse response, byte[] body) {
        return Mono.defer(() -> {
            if (response.isCommitted() || !response.setStatusCode(HttpStatus.SERVICE_UNAVAILABLE)) {
                return Mono.error(new IllegalStateException("another answer is being written"));
            }
            response.getCookies().clear();
            HttpHeaders headers = response.getHeaders();
            headers.clear();
            headers.setContentType(MediaType.APPLICATION_PROBLEM_JSON);
            headers.setCacheControl(CacheControl.noStore());
            headers.setContentLength(body.length);
            return response.writeWith(Mono.fromSupplier(() -> response.bufferFactory().wrap(body)));
        });
    }

    /** What only reactor-netty can say and do. A class of its own: a program on another server need not have reactor-netty. */
    private static final class Netty {

        static boolean serves(ServerHttpResponse response) {
            return ServerHttpResponseDecorator.getNativeResponse(response) instanceof HttpServerResponse;
        }

        static boolean begun(ServerHttpResponse response) {
            return ServerHttpResponseDecorator.<HttpServerResponse>getNativeResponse(response).hasSentHeaders();
        }

        /** Written by the server itself, so nothing the ended work left to be done before its own answer is done for this one. */
        static Mono<Void> refusal(ServerHttpResponse response, byte[] body) {
            return Mono.defer(() -> {
                HttpServerResponse server = ServerHttpResponseDecorator.getNativeResponse(response);
                server.status(HttpStatus.SERVICE_UNAVAILABLE.value());   // refused by the server when an answer has begun after all
                server.responseHeaders().clear()
                        .set(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PROBLEM_JSON_VALUE)
                        .set(HttpHeaders.CACHE_CONTROL, "no-store")
                        .set(HttpHeaders.CONTENT_LENGTH, body.length);
                // Ends when it is written; what the server can take for a Mono ends before that. To a HEAD request the server sends the headers alone.
                return server.send(Flux.just(Unpooled.wrappedBuffer(body))).then();
            });
        }
    }
}
