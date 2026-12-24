// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.logging;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.HttpHandler;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpRequestDecorator;
import org.springframework.http.server.reactive.ServerHttpResponse;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Whoever asks gets an answer. Reactor holds some errors for fatal (a class that is not in the program, no memory) and throws them on
 * the worker's thread instead of handing them on: nothing reaches the request, the connection stays open and the caller waits until its own clock
 * runs out. A chain that simply never ends looks the same.
 *
 * <p>So every request has a limit. When nothing has happened on it for that long, its work is ended and the caller gets 503 with the request's id; the log names
 * the operation with the same id. Something happens when a piece of the request's body arrives: a long upload is not silence. An answer that has begun (an event
 * stream, a WebSocket) is an answer, and nothing here touches it.
 *
 * <p>Outside every filter: a filter can be what never ends.
 */
final class AnswerInTime implements HttpHandler {

    private static final Logger LOG = LoggerFactory.getLogger(AnswerInTime.class);

    private final HttpHandler next;
    private final Duration limit;

    AnswerInTime(HttpHandler next, Duration limit) {
        this.next = next;
        this.limit = limit;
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
                if (response.isCommitted()) {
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

    private Mono<Void> refuse(ServerHttpRequest request, ServerHttpResponse response) {
        LOG.error("event=request.unanswered request={} operation={} {} limit={}: nothing answered, so the caller got 503 and the work was ended",
                request.getId(), request.getMethod(), request.getPath().value().replaceAll("\\p{Cntrl}", "?"), limit);
        if (!response.setStatusCode(HttpStatus.SERVICE_UNAVAILABLE)) {
            return Mono.empty();
        }
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        byte[] body = ("{\"title\":\"Service Unavailable\",\"status\":503,\"detail\":\"This service did not answer in time. Whether the work was done is not known.\",\"requestId\":\""
                + request.getId() + "\"}").getBytes(StandardCharsets.UTF_8);
        response.getHeaders().setContentLength(body.length);
        return response.writeWith(Mono.fromSupplier(() -> response.bufferFactory().wrap(body)));
    }
}
