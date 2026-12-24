// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.turbo.TurboFilter;
import ch.qos.logback.core.spi.FilterReply;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;
import org.slf4j.Marker;

/**
 * A log-level floor for the loggers named in {@link #FLOORED}, which print what crosses the wire: a body, a header, a
 * cookie, a password, a token, a statement with its values. Below INFO they are denied, whatever level a deployment, the
 * loggers endpoint or a config refresh sets.
 *
 * <p>Each name is there because a real call through that client makes it print, and the library's tests make that call.
 * One name has none: {@code org.asynchttpclient.netty.handler}, whose copy inside Pulsar's client they do drive. The clients:
 * Spring's own HTTP clients, web servers, GraphQL server, messaging, JDBC and R2DBC; Spring Cloud Gateway;
 * reactor-netty, Apache HttpClient 4 and 5, Jetty's client, the AWS SDK, the JDK's {@code HttpURLConnection}; the
 * PostgreSQL and MySQL drivers, both kinds; Lettuce; Pulsar's client; and the Netty handlers beneath them.
 *
 * <p>The list is closed. A client that is not on it is not covered, and nothing says so at run time. A program names the
 * loggers of such a client itself, in the same element, each with everything under it:
 *
 * <pre>{@code
 * <turboFilter class="de.dappit.iron.logging.WireLoggerFloor">
 *     <floored>com.example.client.wire</floored>
 * </turboFilter>
 * }</pre>
 *
 * <p>What no floor reaches: a line at INFO or above; what a client writes past Logback, to its own file or the console; a
 * class of the program's own that extends a class of the list's packages and logs under its own name; and a request's
 * path. The request line, Spring Security's matchers and a gateway's route match print the path below INFO, under names
 * that are not wire loggers; every 500 prints it at ERROR; a trace span records it. So no credential may ride a URL: it
 * travels in a header.
 *
 * <p>Declared in a program's {@code logback-spring.xml}, so Logback re-reading its configuration re-arms it.
 */
public class WireLoggerFloor extends TurboFilter {

    /** The floored logger names — each one and everything under it. */
    public static final List<String> FLOORED = List.of(
            // Spring on both sides of HTTP: bodies, headers, a handler's arguments, the model of a view
            "org.springframework.http.codec",
            "org.springframework.core.codec",
            "org.springframework.http.converter.multipart",
            "org.springframework.web.HttpLogging",
            "org.springframework.web.client",
            "org.springframework.web.service.invoker",
            "org.springframework.web.reactive.function.client",
            "org.springframework.web.reactive.result.view",
            "org.springframework.web.method.HandlerMethod",
            "org.springframework.web.servlet.mvc.method.annotation",
            "org.springframework.web.servlet.support.SessionFlashMapManager",
            "org.springframework.web.servlet.view",
            "org.springframework.graphql.client",
            "org.springframework.graphql.server",
            "org.springframework.graphql.data.method.HandlerMethod",
            "org.springframework.messaging.handler.HandlerMethod",
            "org.springframework.messaging.simp",
            "org.springframework.web.SimpLogging",
            "org.springframework.cloud.gateway.filter.headers.observation.ObservedRequestHttpHeadersFilter",
            // databases: the login, a statement's text, its values
            "org.springframework.jdbc.core",
            "org.springframework.jdbc.object",
            "org.springframework.jdbc.datasource.init",
            "org.springframework.jdbc.datasource.DriverManagerDataSource",
            "org.springframework.jdbc.datasource.SimpleDriverDataSource",
            "org.springframework.jdbc.support.SQLErrorCodeSQLExceptionTranslator",
            "org.springframework.r2dbc.core",
            "org.springframework.r2dbc.connection.init",
            "io.r2dbc.postgresql",
            "io.asyncer.r2dbc.mysql",
            "org.postgresql",
            "MySQL",
            "io.lettuce.core.protocol.CommandEncoder",
            "io.lettuce.core.protocol.CommandHandler",
            // HTTP clients: the wire, the headers, cookies, tickets, session tokens
            "reactor.netty",
            "org.apache.hc.client5.http.wire",
            "org.apache.hc.client5.http.headers",
            "org.apache.hc.client5.http.protocol",
            "org.apache.hc.client5.http.impl.auth.GGSSchemeBase",
            "org.apache.hc.client5.http2.frame",
            "org.apache.http.wire",
            "org.apache.http.headers",
            "org.apache.http.client.protocol",
            "org.apache.http.impl.auth",
            "org.eclipse.jetty.client",
            "org.eclipse.jetty.http",
            "org.eclipse.jetty.io",
            "software.amazon.awssdk.http.auth",
            "software.amazon.awssdk.auth.signer",
            "sun.net.www.protocol.http.HttpURLConnection",
            // Netty and Pulsar's client: whole connections, cookies, a lookup's token, a table view's messages, a ticket
            "io.netty.handler.logging",
            "io.netty.handler.codec.http2.Http2FrameLogger",
            "io.netty.handler.codec.http.cookie",
            "io.netty.handler.codec.http.CookieDecoder",
            "org.apache.pulsar.client.impl.TableViewImpl",
            "org.apache.pulsar.shade.io.netty.handler.logging",
            "org.apache.pulsar.shade.io.netty.handler.codec.http.cookie",
            "org.apache.pulsar.shade.org.asynchttpclient.netty.handler",
            "org.apache.pulsar.shade.org.asynchttpclient.netty.request",
            "org.apache.pulsar.shade.org.asynchttpclient.spnego",
            "org.asynchttpclient.netty.handler");

    private static final Pattern NAME = Pattern.compile("[^\\s*.]+(\\.[^\\s*.]+)*");

    private final List<String> own = new CopyOnWriteArrayList<>();

    /** One more name for this floor: a {@code <floored>} element inside its {@code <turboFilter>}. What is no logger name is an error in Logback's status, on which Spring Boot refuses to start. */
    public void addFloored(String loggerName) {
        if (NAME.matcher(loggerName).matches()) {
            own.add(loggerName);
        } else {
            addError("<floored> takes the name of one logger, which covers everything under it, not [" + loggerName + "]");
        }
    }

    @Override
    public FilterReply decide(Marker marker, Logger logger, Level level, String format, Object[] params, Throwable t) {
        if (level == null || level.isGreaterOrEqual(Level.INFO)) {
            return FilterReply.NEUTRAL;
        }
        return floored(logger.getName()) || under(logger.getName(), own) ? FilterReply.DENY : FilterReply.NEUTRAL;
    }

    /** Whether {@code loggerName} is one of {@link #FLOORED} or below one. */
    public static boolean floored(String loggerName) {
        return under(loggerName, FLOORED);
    }

    private static boolean under(String loggerName, List<String> names) {
        for (String name : names) {
            if (loggerName.startsWith(name) && (loggerName.length() == name.length() || loggerName.charAt(name.length()) == '.')) {
                return true;
            }
        }
        return false;
    }
}
