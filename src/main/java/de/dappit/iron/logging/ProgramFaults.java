// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.logging;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.scheduler.Schedulers;

/**
 * An {@link Error} that ended a piece of work on one of Reactor's workers: a class that is not in the program, no memory left. Nobody who waits for
 * that work hears of it, so it is counted ({@code iron.program.fault}) and named in one line of the log, once a minute for each kind.
 * An exception is not counted: it reaches whoever waits.
 */
final class ProgramFaults implements AutoCloseable {

    static final String COUNTER = "iron.program.fault";

    private static final Logger LOG = LoggerFactory.getLogger(ProgramFaults.class);
    private static final Duration ONE_LINE_EACH = Duration.ofMinutes(1);

    private final MeterRegistry meters;
    private final String key = COUNTER + "." + System.identityHashCode(this);
    private final Map<String, Long> said = new ConcurrentHashMap<>();

    ProgramFaults(MeterRegistry meters) {
        this.meters = meters;
        Schedulers.onHandleError(key, (thread, error) -> seen(thread, error));
    }

    private void seen(Thread thread, Throwable error) {
        if (!(error instanceof Error)) {
            return;
        }
        String kind = error.getClass().getSimpleName();
        meters.counter(COUNTER, "error", kind).increment();
        long now = System.nanoTime();
        if (said.merge(kind, now, (before, at) -> at - before < ONE_LINE_EACH.toNanos() ? before : at) == now) {
            LOG.error("event=program.fault error={} what=\"{}\" worker={}: this work ended without an answer to whoever waits for it", kind,
                    String.valueOf(error.getMessage()).replaceAll("\\p{Cntrl}", " "), thread.getName());
        }
    }

    @Override
    public void close() {
        Schedulers.resetOnHandleError(key);
    }
}
