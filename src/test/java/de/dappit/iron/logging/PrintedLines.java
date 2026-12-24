// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.classic.turbo.TurboFilter;
import ch.qos.logback.core.Appender;
import ch.qos.logback.core.read.ListAppender;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.logging.Handler;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.LoggerFactory;
import org.slf4j.bridge.SLF4JBridgeHandler;

/**
 * Who prints a value while a call runs, EVERY logger of this JVM at TRACE, those of java.util.logging too, with the floor or without one. The value is found in a
 * line's text, in what is thrown with it and in the bytes of a hex dump, whole or cut short: a part of eight characters is enough. The loggers are as they were
 * afterwards.
 */
final class PrintedLines {

    /** What runs while the loggers are open. */
    interface Call {
        void run() throws Exception;
    }

    private static final int PART = 8;
    private static final Pattern HEX = Pattern.compile("(?m)(?<![0-9A-Za-z])[0-9a-f]{2}(?: [0-9a-f]{2})*(?![0-9A-Za-z])");

    private PrintedLines() {
    }

    /** Each logger that prints a part of {@code value} while {@code call} runs, as {@code LEVEL name}. */
    static List<String> of(String value, TurboFilter floor, Call call) throws Exception {
        return printing(value, capture(floor, Map.of(Logger.ROOT_LOGGER_NAME, Level.TRACE), call));
    }

    static List<ILoggingEvent> capture(TurboFilter floor, Map<String, Level> open, Call call) throws Exception {
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        Map<Logger, Level> levels = new LinkedHashMap<>();
        context.getLoggerList().stream().filter(one -> one.getLevel() != null).forEach(one -> levels.put(one, one.getLevel()));
        Logger root = context.getLogger(Logger.ROOT_LOGGER_NAME);
        List<Appender<ILoggingEvent>> appenders = new ArrayList<>();
        root.iteratorForAppenders().forEachRemaining(appenders::add);
        List<TurboFilter> filters = List.copyOf(context.getTurboFilterList());
        java.util.logging.Logger jul = java.util.logging.Logger.getLogger("");
        java.util.logging.Level julLevel = jul.getLevel();
        Handler[] julHandlers = jul.getHandlers();
        SLF4JBridgeHandler bridge = new SLF4JBridgeHandler();
        ListAppender<ILoggingEvent> captured = new ListAppender<>() {
            @Override
            protected void append(ILoggingEvent event) {
                event.prepareForDeferredProcessing();   // now: a client may use the buffer it hands over again
                super.append(event);
            }
        };
        captured.setContext(context);
        captured.start();
        try {
            appenders.forEach(root::detachAppender);
            root.addAppender(captured);
            levels.keySet().forEach(one -> one.setLevel(one == root ? Level.INFO : null));
            open.forEach((name, level) -> context.getLogger(name).setLevel(level));
            context.getTurboFilterList().clear();
            if (floor != null) {
                floor.setContext(context);
                floor.start();
                context.addTurboFilter(floor);
            }
            List.of(julHandlers).forEach(jul::removeHandler);
            jul.addHandler(bridge);
            jul.setLevel(java.util.logging.Level.ALL);
            call.run();
        } finally {
            jul.setLevel(julLevel);
            jul.removeHandler(bridge);
            List.of(julHandlers).forEach(jul::addHandler);
            context.getTurboFilterList().clear();
            context.getTurboFilterList().addAll(filters);
            open.keySet().forEach(name -> context.getLogger(name).setLevel(name.equals(Logger.ROOT_LOGGER_NAME) ? Level.INFO : null));
            levels.forEach(Logger::setLevel);
            root.detachAppender(captured);
            appenders.forEach(root::addAppender);
            captured.stop();
        }
        synchronized (captured) {
            return List.copyOf(captured.list);
        }
    }

    static List<String> printing(String value, List<ILoggingEvent> events) {
        TreeSet<String> found = new TreeSet<>();
        Map<String, ByteArrayOutputStream> dumps = new HashMap<>();
        for (ILoggingEvent event : events) {
            String who = event.getLevel() + " " + event.getLoggerName();
            StringBuilder text = new StringBuilder(String.valueOf(event.getFormattedMessage()));
            for (IThrowableProxy thrown = event.getThrowableProxy(); thrown != null; thrown = thrown.getCause()) {
                text.append('\n').append(thrown.getMessage());
            }
            if (shows(text.toString(), value)) {
                found.add(who);
            }
            for (String line : text.toString().split("\n")) {
                Matcher row = HEX.matcher(line);
                if (row.find()) {
                    for (String one : row.group().split(" ")) {
                        dumps.computeIfAbsent(who, name -> new ByteArrayOutputStream()).write(Integer.parseInt(one, 16));
                    }
                }
            }
        }
        dumps.forEach((who, bytes) -> {
            if (shows(bytes.toString(StandardCharsets.ISO_8859_1), value)) {
                found.add(who);
            }
        });
        return List.copyOf(found);
    }

    private static boolean shows(String text, String value) {
        for (int from = 0; from + PART <= value.length(); from += PART) {
            if (text.contains(value.substring(from, from + PART))) {
                return true;
            }
        }
        return false;
    }
}
