# ironflow-pheme

[![tests](https://github.com/dapp-it/ironflow-pheme/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/dapp-it/ironflow-pheme/actions/workflows/ci.yml)
[![scans](https://github.com/dapp-it/ironflow-pheme/actions/workflows/scans.yml/badge.svg?branch=main)](https://github.com/dapp-it/ironflow-pheme/actions/workflows/scans.yml)
<!-- With codeql.yml in the repository, once code scanning is available to it:
[![codeql](https://github.com/dapp-it/ironflow-pheme/actions/workflows/codeql.yml/badge.svg?branch=main)](https://github.com/dapp-it/ironflow-pheme/actions/workflows/codeql.yml)
-->

The logging library every Iron-Flow program ships.

**Adding it changes how every WebFlux program behaves.** With the library on the class path, a request on which nothing
happens for 55 seconds is ended, and its caller gets 503. A program whose answers may take longer sets a longer time in its
`application.yml`, for example `app.web.answer-within: 10m`. The library has no switch that turns the limit off.

**It keeps the loggers it names at INFO.** In a program that arms the floor, the loggers named in
[`WireLoggerFloor.FLOORED`](src/main/java/de/dappit/iron/logging/WireLoggerFloor.java) print nothing below INFO, whatever
level a deployment, the loggers endpoint or a config refresh sets. Without the floor they print tokens, passwords, headers,
bodies and the values of statements there. The list is closed: a client that is not on it is not covered, and nothing tells you
so when the program runs. [The loggers it floors](#the-loggers-it-floors) names them all, and says how you add your own.

**It installs Logback's OpenTelemetry appender**, so a program that declares the appender exports its log records.

**Who it is for:** Java developers with a Spring Boot program, above all on WebFlux, who use the clients in the table below
and want their wire loggers held at INFO, and a caller to hear something when nothing answers in time.

## An example

Your `logback-spring.xml`, with the floor first:

```xml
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
```

Both `<logger>` lines ask for DEBUG. `reactor.netty` still prints nothing below INFO, because it is on the library's list, and
neither does `com.example.client.wire`, because `<floored>` names it. Every other logger keeps the level you set, so
`com.example.client` prints at DEBUG. A name covers the nested classes of a class too: `com.example.Client` covers
`com.example.Client$Wire`. If you have no name to add, leave `<floored>` out. The limit for an answer needs no line
at all: a WebFlux program has it as soon as the library is on its class path.

## How to add it

**Your own program must run on Java 25** or later. The library's classes are built for it, and an older Java refuses to load them.

```xml
<dependency>
    <groupId>de.dappit</groupId>
    <artifactId>iron-common-logging</artifactId>
    <version>2.1.1</version>
</dependency>
```

No registry holds it. You build it from its signed tag, `v<version>`, and install it into your local Maven repository. As long
as the tag is not here, that version is not released. Clone [ironflow-omphalos](https://github.com/dapp-it/ironflow-omphalos)
beside this repository, at its signed tag for the version that `<parent>` names in [pom.xml](pom.xml).
Then, in the folder of this repository, with JDK 25 and Maven 3.10.0 or later:

```bash
(cd ../ironflow-omphalos && mvn -B -ntp install)
mvn -B -ntp install
```

## What it is

- **The wire-logger floor**, `de.dappit.iron.logging.WireLoggerFloor`: a Logback `TurboFilter` that denies DEBUG and
  TRACE to the loggers named in `WireLoggerFloor.FLOORED` and in your own `<floored>` elements, whatever level is set for
  them. A program arms it in its `logback-spring.xml`, as the example does, and Logback re-arms it whenever it reads its
  configuration again. Without that element there is no floor. **It stands before every other `<turboFilter>`**: Logback asks
  them in their order, and the floor is not asked about a line that a filter before it accepts. Where another one stands first,
  a warning in Logback's status names it when the program starts.
- **An answer for every request**, `NobodyWaitsForeverAutoConfiguration`:
  - In a reactive web program, a request on which nothing happens for `app.web.answer-within` (55 seconds by
    default) is ended, and the caller gets 503 with the request's id. A piece of the request's body arriving counts as
    something happening, so a long upload is not silence. An answer begins with its first byte on the wire: what the program
    does before that, such as saving a session, is part of its work. An answer that has begun, such as an event stream, a
    download or a WebSocket, is left alone. A limit of zero or less is refused at the start.
  - The 503 carries headers of its own only, among them `Cache-Control: no-store`; no header and no cookie of the ended work
    goes with it. It has two seconds to be sent, and then the connection is closed. The line in the log,
    `event=request.unanswered`, is written after that and says what became of the 503.
  - A management port of its own, `management.server.port`, has the same limit.
  - In a program with meters, an `Error` that ended a piece of work on one of Reactor's workers, such as a missing
    class or no memory, is counted as `iron.program.fault`. It is also named in one line of the log, once a minute for
    each kind.
  - Neither part has a switch of its own. Spring Boot can leave both out:
    `spring.autoconfigure.exclude: de.dappit.iron.logging.NobodyWaitsForeverAutoConfiguration`. Then a request that nothing
    answers stays open until its caller gives up, and the faults are not counted.
- **The installer of Logback's OpenTelemetry appender**, `OtelLogbackAppenderAutoConfiguration`. It hands the appender
  the `OpenTelemetry` that Spring Boot builds. Until it does, the appender keeps its first records, replays them on the
  install, and drops the rest.
- **Both auto-configurations are listed** in `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`.
  Every dependency is optional: a program without Logback, WebFlux, meters or the appender never loads the part that
  needs it.
- **Its tests**, under `src/test/java`. `WhatCrossesTheWireTest` makes a real call through each client of the table below,
  and `OpenLoggersTest` reads the clients' jars: a version that logs below INFO under a name nobody has read turns the build
  red. With them run the guards of
  [ironflow-omphalos](https://github.com/dapp-it/ironflow-omphalos): one licence, open poms, the file registry, and
  human dignity first.

The artifact is `de.dappit:iron-common-logging`. The Java package is `de.dappit.iron.logging`.

## The loggers it floors

Each name covers itself and every logger under it. The names are those of the client versions that the open parent of this
library manages; another version may log under another name.

| Client | What it prints below INFO without the floor | Loggers |
|---|---|---|
| Spring's codecs and converters, on both sides of HTTP | JSON and text bodies, the headers of a part | `org.springframework.http.codec`, `org.springframework.core.codec`, `org.springframework.http.converter.multipart`, `org.springframework.web.HttpLogging` |
| WebClient, RestClient, RestTemplate, Spring's HTTP interfaces | bodies, headers, arguments | `org.springframework.web.reactive.function.client`, `org.springframework.web.client`, `org.springframework.web.service.invoker` |
| Spring MVC and Spring WebFlux as the server | bodies, the arguments of a handler, the model of a view, flash attributes | `org.springframework.web.servlet.mvc.method.annotation`, `org.springframework.web.servlet.support.SessionFlashMapManager`, `org.springframework.web.servlet.view`, `org.springframework.web.reactive.result.view`, `org.springframework.web.method.HandlerMethod` |
| Spring GraphQL | documents with their literals, the arguments of a controller, answers | `org.springframework.graphql.client`, `org.springframework.graphql.server`, `org.springframework.graphql.data.method.HandlerMethod` |
| Spring Messaging, STOMP | frames, messages, the arguments of a handler | `org.springframework.messaging.simp`, `org.springframework.messaging.handler.HandlerMethod`, `org.springframework.web.SimpLogging` |
| Spring Cloud Gateway | the headers of a relayed request | `org.springframework.cloud.gateway.filter.headers.observation.ObservedRequestHttpHeadersFilter` |
| Spring JDBC | statements, bind values, scripts, a URL with its password | `org.springframework.jdbc.core`, `org.springframework.jdbc.object`, `org.springframework.jdbc.datasource.init`, `org.springframework.jdbc.datasource.DriverManagerDataSource`, `org.springframework.jdbc.datasource.SimpleDriverDataSource`, `org.springframework.jdbc.support.SQLErrorCodeSQLExceptionTranslator` |
| Spring R2DBC | statements, scripts | `org.springframework.r2dbc.core`, `org.springframework.r2dbc.connection.init` |
| PostgreSQL, the JDBC and the R2DBC driver | the login, statements, bind values | `org.postgresql`, `io.r2dbc.postgresql` |
| MySQL, Connector/J and the R2DBC driver | statements, bind values | `MySQL`, `io.asyncer.r2dbc.mysql` |
| Redis, with Lettuce | the login, commands with their values | `io.lettuce.core.protocol.CommandEncoder`, `io.lettuce.core.protocol.CommandHandler` |
| reactor-netty | the wire, with its wiretap | `reactor.netty` |
| Apache HttpClient 5 | the wire, headers, cookies, Kerberos tickets | `org.apache.hc.client5.http.wire`, `org.apache.hc.client5.http.headers`, `org.apache.hc.client5.http.protocol`, `org.apache.hc.client5.http.impl.auth.GGSSchemeBase`, `org.apache.hc.client5.http2.frame` |
| Apache HttpClient 4 | the wire, headers, cookies, Kerberos tickets | `org.apache.http.wire`, `org.apache.http.headers`, `org.apache.http.client.protocol`, `org.apache.http.impl.auth` |
| Jetty's HTTP client | bodies, headers | `org.eclipse.jetty.client`, `org.eclipse.jetty.http`, `org.eclipse.jetty.io` |
| The AWS SDK | a session token, in the request it signs | `software.amazon.awssdk.http.auth`, `software.amazon.awssdk.auth.signer` |
| The JDK's `HttpURLConnection` | headers | `sun.net.www.protocol.http.HttpURLConnection` |
| Netty | the wire, HTTP/2 frames, cookies it refuses | `io.netty.handler.logging`, `io.netty.handler.codec.http2.Http2FrameLogger`, `io.netty.handler.codec.http.cookie`, `io.netty.handler.codec.http.CookieDecoder` |
| Pulsar's client | the token of a lookup, the messages of a table view, cookies it refuses, Kerberos tickets | `org.apache.pulsar.client.impl.TableViewImpl`, `org.apache.pulsar.shade.io.netty.handler.logging`, `org.apache.pulsar.shade.io.netty.handler.codec.http.cookie`, `org.apache.pulsar.shade.org.asynchttpclient.netty.handler`, `org.apache.pulsar.shade.org.asynchttpclient.netty.request`, `org.apache.pulsar.shade.org.asynchttpclient.spnego` |
| AsyncHttpClient by itself | not shown by a test here; Pulsar's copy of the same class prints headers | `org.asynchttpclient.netty.handler` |

A real call in `WhatCrossesTheWireTest` proves each name of every other row: without the floor a logger under it prints the
value that was sent, and with the floor no logger of that program does.

**What you no longer see.** The floor stops whole loggers, so harmless lines go with them. Below INFO you lose the statements
that `JdbcTemplate` and `DatabaseClient` run, the query log of the PostgreSQL and MySQL drivers, the "Mapped to" lines of
Spring MVC, and the connection lines of reactor-netty and of Jetty's client.

**A client that is not in the table.** Find the loggers that print what it sends: run it once in a test with the root logger
at TRACE, and search the output for a value you sent. Then name them, one `<floored>` element each, as the example does. What
is no logger name, such as one with a `*`, a comma, a colon or a blank in it, stops Spring Boot at the start, and so does a
variable that has no value.

**What the floor does not cover:**

- Every client that is not in the table. These, among others, have not been looked at: Hibernate, MyBatis, OkHttp, gRPC,
  Kafka, MongoDB, Elasticsearch, and the drivers of MariaDB, SQL Server, Oracle and Db2.
- Spring's RSocket support. It prints the metadata of a request at DEBUG, under
  `org.springframework.messaging.rsocket.DefaultMetadataExtractor`. No test here makes that call, so the name is not on the
  list: give it to the floor yourself if your program takes RSocket requests.
- A line at INFO or above. Spring MVC names a piece of a body it cannot read at WARN; MySQL Connector/J prints statements
  at INFO with `profileSQL=true`; H2 does so with `TRACE_LEVEL_FILE=4`.
- The headers of a request, when the program asks for them with `spring.mvc.log-request-details` or
  `spring.http.codecs.log-request-details`. Both are off unless you set them: leave them off.
- A line that a library writes with `java.util.logging` at CONFIG. The bridge to SLF4J hands it on at INFO.
- What a client writes past Logback, to a file of its own or to the console.
- A class of your own that extends one of these clients' classes and logs under its own name.
- A request's path, which many loggers print, at ERROR on every 500 too, and which a trace span records. So no credential
  may ride in a URL.

## What it is not

- Not a logging framework: it builds on Logback, SLF4J, Spring Boot and OpenTelemetry, and replaces none of them.
- No log shipping and no collector: where the records go is the program's own configuration.
- Not a redaction filter: the floor stops the loggers it names below INFO, and every other line passes as it is.
- Not a copy of Iron-Flow's history: this repository starts from one snapshot of its files.
- No secret, key or credential is kept here, and no workflow publishes to a public transparency log.
- Nothing in this repository is called secure, certified or compliant.

## Build and test

You need JDK 25 (the workflows use Eclipse Temurin) and Maven 3.10.0 or later, which the open parent requires.

```bash
(cd ../ironflow-omphalos && mvn -B -ntp install)
mvn -B -ntp verify
```

The library builds on the open parent `de.dappit:iron-open-parent` 2.1.1 of ironflow-omphalos. Its pom names no
registry for the parent, so Maven reads it from your local repository: the first command installs it there, from a
clone of ironflow-omphalos beside this one.

On GitHub, the `tests` workflow runs the same through the reusable workflow of ironflow-omphalos, named by one commit of
it, which first builds the open parent and the guards from that same commit, so no registry is asked for them. A run
that executed fewer tests than the floor in `.github/workflows/ci.yml` is red, even when Maven
reports success. Human dignity's scan runs in the same workflow, from omphalos too. Every action a workflow uses is
pinned to one commit, and the workflow token can only read. CodeQL comes in when code scanning is available to this
repository.

No workflow publishes the library yet: the pom names no `distributionManagement` until a release job exists.

Releases follow semantic versioning. A version is released when its signed tag `v<version>` is in this repository.
[CHANGELOG.md](CHANGELOG.md) says what each one brings.

## Licence

Apache License 2.0. The full text is in [LICENSE](LICENSE) and the notices are in [NOTICE](NOTICE).

## Reporting a vulnerability

Please do not open a public issue for a security problem. Report it privately through GitHub's private vulnerability
reporting, as [SECURITY.md](SECURITY.md) describes.

## Contributing

Changes reach the default branch only through a pull request with an approving review and green required checks (a code
owner's review once the maintainers' team is named); nobody force-pushes it or deletes it. Release tags are signed.
