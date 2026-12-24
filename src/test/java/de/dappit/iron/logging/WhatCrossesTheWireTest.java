// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.micrometer.observation.ObservationRegistry;
import io.r2dbc.spi.Connection;
import io.r2dbc.spi.ConnectionFactories;
import io.r2dbc.spi.ConnectionFactory;
import io.r2dbc.spi.Result;
import io.r2dbc.spi.Statement;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.Types;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import org.apache.hc.client5.http.async.methods.SimpleHttpRequest;
import org.apache.hc.client5.http.async.methods.SimpleRequestBuilder;
import org.apache.hc.client5.http.impl.async.CloseableHttpAsyncClient;
import org.apache.hc.client5.http.impl.async.HttpAsyncClients;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.io.support.ClassicRequestBuilder;
import org.apache.http.client.methods.HttpGet;
import org.apache.pulsar.client.api.AuthenticationFactory;
import org.apache.pulsar.client.api.Message;
import org.apache.pulsar.client.api.PulsarClient;
import org.apache.pulsar.client.api.Reader;
import org.apache.pulsar.client.api.ReaderBuilder;
import org.apache.pulsar.client.api.Schema;
import org.apache.pulsar.client.impl.PulsarClientImpl;
import org.apache.pulsar.shade.io.netty.handler.codec.http.cookie.ClientCookieDecoder;
import org.apache.pulsar.shade.org.asynchttpclient.spnego.SpnegoEngine;
import org.eclipse.jetty.client.StringRequestContent;
import org.ietf.jgss.GSSManager;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.cloud.gateway.filter.headers.observation.ObservedRequestHttpHeadersFilter;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.ResolvableType;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.graphql.client.WebSocketGraphQlClient;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.graphql.data.method.annotation.support.AnnotatedControllerConfigurer;
import org.springframework.graphql.execution.DefaultExecutionGraphQlService;
import org.springframework.graphql.execution.GraphQlSource;
import org.springframework.graphql.server.WebGraphQlHandler;
import org.springframework.graphql.server.webflux.GraphQlHttpHandler;
import org.springframework.http.HttpEntity;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.converter.multipart.MultipartHttpMessageConverter;
import org.springframework.http.converter.multipart.Part;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.simple.SimpleJdbcCall;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.jdbc.object.SqlUpdate;
import org.springframework.jdbc.support.SQLErrorCodeSQLExceptionTranslator;
import org.springframework.messaging.handler.invocation.InvocableHandlerMethod;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.simp.stomp.StompDecoder;
import org.springframework.messaging.support.ExecutorSubscribableChannel;
import org.springframework.messaging.support.GenericMessage;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockPart;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.util.MimeTypeUtils;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerResponse;
import org.springframework.web.reactive.result.view.Rendering;
import org.springframework.web.reactive.socket.client.ReactorNettyWebSocketClient;
import org.springframework.web.service.annotation.PostExchange;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;
import org.springframework.web.servlet.FlashMap;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.support.SessionFlashMapManager;
import org.springframework.web.servlet.view.json.JacksonJsonView;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;
import reactor.netty.http.HttpProtocol;
import reactor.netty.http.server.HttpServer;
import reactor.netty.http.server.WebsocketServerSpec;
import software.amazon.awssdk.auth.credentials.AwsSessionCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.auth.signer.Aws4Signer;
import software.amazon.awssdk.auth.signer.params.Aws4SignerParams;
import software.amazon.awssdk.core.async.AsyncRequestBody;
import software.amazon.awssdk.http.Protocol;
import software.amazon.awssdk.http.SdkHttpFullRequest;
import software.amazon.awssdk.http.SdkHttpMethod;
import software.amazon.awssdk.http.nio.netty.NettyNioAsyncHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3AsyncClient;
import software.amazon.awssdk.services.s3.S3AsyncClientBuilder;
import software.amazon.awssdk.services.s3.S3Client;

/**
 * What a real call through each driver, HTTP client and part of Spring prints at TRACE, and what is left of it with the floor: one value travels as a password,
 * a header, a cookie, a body, a bind value or a literal, every logger of this JVM is open, and whoever prints a part of that value is named. Without the floor
 * the loggers a call names must print it, so a silent call proves nothing; with the floor nobody may, under whatever name.
 */
class WhatCrossesTheWireTest {

    /** The value that travels. */
    private static final String VALUE = UUID.randomUUID().toString().replace("-", "");
    private static final String TOKEN = "Bearer " + VALUE;
    private static final String JSON = "{\"name\":\"" + VALUE + "\"}";
    private static final Duration SOON = Duration.ofSeconds(20);

    /** No program on this class path can make it print: every client here that holds an AsyncHttpClient holds it under a package of its own. */
    private static final List<String> NOT_DRIVEN = List.of("org.asynchttpclient.netty.handler");

    private static Loopback web;
    private static Loopback postgres;
    private static Loopback mysql;
    private static Loopback redis;
    private static DisposableServer http2;
    private static ConfigurableApplicationContext app;
    private static ConfigurableApplicationContext detailed;
    private static DriverManagerDataSource h2;

    /** One call: the loggers that print the value without the floor, and those that are open meanwhile. */
    record Real(String what, List<String> prints, Map<String, Level> open, PrintedLines.Call call) {
        @Override
        public String toString() {
            return what;
        }
    }

    private static Real real(String what, List<String> prints, PrintedLines.Call call) {
        return new Real(what, prints, Map.of(Logger.ROOT_LOGGER_NAME, Level.TRACE), call);
    }

    @BeforeAll
    static void theOtherSides() throws Exception {
        web = Loopback.http(JSON, VALUE);
        postgres = Loopback.postgres();
        mysql = Loopback.mysql();
        redis = Loopback.redis(VALUE);
        http2 = HttpServer.create().host("127.0.0.1").port(0).protocol(HttpProtocol.H2C, HttpProtocol.HTTP11)
                .route(routes -> routes.ws("/graphql", (in, out) -> out.sendString(in.receive().asString().concatMapIterable(WhatCrossesTheWireTest::graphQl)),
                                WebsocketServerSpec.builder().protocols("graphql-transport-ws").build())
                        .route(any -> true, (in, out) -> out.sendString(in.receive().aggregate().asString().thenReturn(JSON)))).bindNow();
        app = program("--spring.cloud.gateway.server.webflux.routes[0].id=relay", "--spring.cloud.gateway.server.webflux.routes[0].uri=" + web.http(),
                "--spring.cloud.gateway.server.webflux.routes[0].predicates[0]=Path=/relay");
        detailed = program("--spring.http.codecs.log-request-details=true");
        h2 = new DriverManagerDataSource("jdbc:h2:mem:wire;DB_CLOSE_DELAY=-1");
        new JdbcTemplate(h2).execute("CREATE TABLE person (name VARCHAR(200))");
        new JdbcTemplate(h2).execute("CREATE TABLE once (name VARCHAR(200) PRIMARY KEY)");
        new JdbcTemplate(h2).execute("CREATE ALIAS SHOUT FOR 'org.springframework.util.StringUtils.capitalize(java.lang.String)'");
    }

    @AfterAll
    static void close() throws Exception {
        app.close();   // with it the event loops both programs share
        detailed.close();
        http2.disposeNow();
        for (Loopback one : List.of(web, postgres, mysql, redis)) {
            one.close();
        }
    }

    static List<Real> databases() {
        String pg = "jdbc:postgresql://127.0.0.1:" + postgres.port() + "/db";
        ConnectionFactory reactivePg = ConnectionFactories.get("r2dbc:postgresql://iron:pw@127.0.0.1:" + postgres.port() + "/db");
        ConnectionFactory reactiveMy = ConnectionFactories.get("r2dbc:mysql://iron:pw@127.0.0.1:" + mysql.port() + "/db?sslMode=disabled");
        JdbcTemplate jdbc = new JdbcTemplate(h2);
        JdbcTemplate byCode = new JdbcTemplate(h2);
        byCode.setExceptionTranslator(new SQLErrorCodeSQLExceptionTranslator(h2));
        return List.of(
                real("r2dbc-postgresql: a bind value", List.of("DEBUG io.r2dbc.postgresql.PARAM", "TRACE io.r2dbc.postgresql.client.ReactorNettyClient"),
                        () -> run(reactivePg, one -> one.createStatement("UPDATE t SET a = $1").bind(0, VALUE))),
                real("r2dbc-postgresql: a literal", List.of("DEBUG io.r2dbc.postgresql.QUERY"),
                        () -> run(reactivePg, one -> one.createStatement("ALTER ROLE a PASSWORD '" + VALUE + "'"))),
                real("r2dbc-postgresql: the login", List.of("TRACE io.r2dbc.postgresql.client.ReactorNettyClient"),
                        () -> run(ConnectionFactories.get("r2dbc:postgresql://iron:" + VALUE + "@127.0.0.1:" + postgres.port() + "/db"), one -> one.createStatement("SELECT 1"))),
                real("r2dbc-mysql: a bind value", List.of("DEBUG io.asyncer.r2dbc.mysql.QUERY"),
                        () -> run(reactiveMy, one -> one.createStatement("UPDATE t SET a = ?").bind(0, VALUE))),
                real("r2dbc-mysql: a literal", List.of("DEBUG io.asyncer.r2dbc.mysql.QUERY"),
                        () -> run(reactiveMy, one -> one.createStatement("UPDATE t SET a = '" + VALUE + "'"))),
                real("spring-r2dbc: a literal", List.of("DEBUG org.springframework.r2dbc.core.DefaultDatabaseClient"),
                        () -> DatabaseClient.create(reactivePg).sql("UPDATE t SET a = '" + VALUE + "'").then().block(SOON)),
                real("spring-r2dbc: a script", List.of("DEBUG org.springframework.r2dbc.connection.init.ScriptUtils"),
                        () -> new org.springframework.r2dbc.connection.init.ResourceDatabasePopulator(script("UPDATE t SET a = '" + VALUE + "';")).populate(reactivePg).block(SOON)),
                real("the PostgreSQL JDBC driver: a bind value", List.of("TRACE org.postgresql.core.v3.QueryExecutorImpl"), () -> update(pg + "?user=iron&password=pw", VALUE)),
                real("the PostgreSQL JDBC driver: a password in the URL", List.of("DEBUG org.postgresql.Driver"), () -> DriverManager.getConnection(pg + "?user=iron&password=" + VALUE).close()),
                real("MySQL Connector/J with traceProtocol on SLF4J: a bind value", List.of("TRACE MySQL"),
                        () -> update("jdbc:mysql://127.0.0.1:" + mysql.port() + "/db?sslMode=DISABLED&user=iron&password=pw&logger=Slf4JLogger&traceProtocol=true", VALUE)),
                real("spring-jdbc: a bind value", List.of("TRACE org.springframework.jdbc.core.StatementCreatorUtils"), () -> jdbc.update("INSERT INTO person VALUES (?)", VALUE)),
                real("spring-jdbc: a literal", List.of("DEBUG org.springframework.jdbc.core.JdbcTemplate"), () -> jdbc.execute("INSERT INTO person VALUES ('" + VALUE + "')")),
                real("spring-jdbc: a row by its columns", List.of("DEBUG org.springframework.jdbc.core.simple.SimpleJdbcInsert"),
                        () -> new SimpleJdbcInsert(h2).withTableName("PERSON").execute(Map.of("NAME", VALUE))),
                real("spring-jdbc: an argument of a procedure", List.of("DEBUG org.springframework.jdbc.core.simple.SimpleJdbcCall"),
                        () -> new SimpleJdbcCall(h2).withProcedureName("SHOUT").withoutProcedureColumnMetaDataAccess().declareParameters(new SqlParameter("word", Types.VARCHAR))
                                .execute(Map.of("word", VALUE))),
                real("spring-jdbc: a statement as an object", List.of("DEBUG org.springframework.jdbc.object.SqlUpdate"),
                        () -> new SqlUpdate(h2, "UPDATE person SET name = '" + VALUE + "'").update()),
                real("spring-jdbc: a script", List.of("DEBUG org.springframework.jdbc.datasource.init.ScriptUtils"),
                        () -> new ResourceDatabasePopulator(script("INSERT INTO person VALUES ('" + VALUE + "');")).execute(h2)),
                real("spring-jdbc: a password in the URL", List.of("DEBUG org.springframework.jdbc.datasource.DriverManagerDataSource"),
                        () -> new DriverManagerDataSource(pg + "?user=iron&password=" + VALUE).getConnection().close()),
                real("spring-jdbc: a password in the URL of a driver", List.of("DEBUG org.springframework.jdbc.datasource.SimpleDriverDataSource"),
                        () -> new SimpleDriverDataSource(new org.postgresql.Driver(), pg + "?user=iron&password=" + VALUE).getConnection().close()),
                real("spring-jdbc: a value the database names in its refusal", List.of("DEBUG org.springframework.jdbc.support.SQLErrorCodeSQLExceptionTranslator"), () -> {
                    try {
                        byCode.update("INSERT INTO once VALUES (?)", VALUE);
                        byCode.update("INSERT INTO once VALUES (?)", VALUE);
                    } catch (DuplicateKeyException twice) {
                        assertThat(twice).hasMessageContaining(VALUE);
                    }
                }),
                real("Lettuce: the login and a value", List.of("TRACE io.lettuce.core.protocol.CommandEncoder", "TRACE io.lettuce.core.protocol.CommandHandler"), () -> {
                    RedisClient client = RedisClient.create(RedisURI.builder().withHost("127.0.0.1").withPort(redis.port()).withPassword(VALUE.toCharArray()).build());
                    try (var connection = client.connect()) {
                        assertThat(connection.sync().get("key")).isEqualTo(VALUE);
                    } finally {
                        client.shutdown(Duration.ZERO, Duration.ofSeconds(2));
                    }
                }));
    }

    static List<Real> httpClients() {
        String secure = "http://127.0.0.1:" + http2.port();
        StaticCredentialsProvider session = StaticCredentialsProvider.create(AwsSessionCredentials.create("AKID", "secret", VALUE));
        return List.of(
                real("WebClient: a JSON body", List.of("TRACE org.springframework.http.codec.json.JacksonJsonEncoder", "TRACE org.springframework.http.codec.json.JacksonJsonDecoder"),
                        () -> WebClient.create(web.http()).post().uri("/x").header("Authorization", TOKEN).bodyValue(Map.of("name", VALUE)).retrieve().bodyToMono(Map.class).block(SOON)),
                new Real("WebClient: a JSON body, only the fallback category open", List.of("TRACE org.springframework.web.HttpLogging"), Map.of("org.springframework.web.HttpLogging", Level.TRACE),
                        () -> WebClient.create(web.http()).post().uri("/x").bodyValue(Map.of("name", VALUE)).retrieve().bodyToMono(Map.class).block(SOON)),
                real("WebClient: a text body", List.of("TRACE org.springframework.core.codec.StringDecoder"),
                        () -> WebClient.create(web.http()).get().uri("/x").retrieve().bodyToMono(String.class).block(SOON)),
                real("WebClient: the headers, with request details on", List.of("TRACE org.springframework.web.reactive.function.client.ExchangeFunctions"),
                        () -> WebClient.builder().baseUrl(web.http()).codecs(one -> one.defaultCodecs().enableLoggingRequestDetails(true)).build().get().uri("/x")
                                .header("Authorization", TOKEN).retrieve().toBodilessEntity().block(SOON)),
                real("reactor-netty with its wiretap", List.of("DEBUG reactor.netty.http.client.HttpClient"),
                        () -> reactor.netty.http.client.HttpClient.create().wiretap(true).headers(one -> one.add("Authorization", TOKEN)).get().uri(web.http() + "/x").responseContent()
                                .aggregate().asString().block(SOON)),
                real("RestTemplate: a body", List.of("DEBUG org.springframework.web.client.RestTemplate"),
                        () -> new RestTemplate(new JdkClientHttpRequestFactory()).postForObject(web.http() + "/x", Map.of("name", VALUE), Map.class)),
                real("RestClient: a body", List.of("DEBUG org.springframework.web.client.DefaultRestClient"),
                        () -> RestClient.builder().requestFactory(new JdkClientHttpRequestFactory()).build().post().uri(web.http() + "/x").contentType(MediaType.APPLICATION_JSON)
                                .body(Map.of("name", VALUE)).retrieve().body(Map.class)),
                real("a Spring HTTP interface: a token as an argument", List.of("TRACE org.springframework.web.service.invoker.RequestHeaderArgumentResolver"),
                        () -> HttpServiceProxyFactory.builderFor(RestClientAdapter.create(RestClient.builder().requestFactory(new JdkClientHttpRequestFactory()).baseUrl(web.http()).build()))
                                .build().createClient(People.class).add(TOKEN, "a body")),
                real("Spring's converters: the header of a part", List.of("TRACE org.springframework.http.converter.multipart.MultipartParser"), () -> {
                    MockHttpInputMessage answer = new MockHttpInputMessage(("--b\r\nContent-Disposition: form-data; name=\"one\"\r\nX-Token: " + VALUE + "\r\n\r\nx\r\n--b--\r\n").getBytes(
                            StandardCharsets.UTF_8));
                    answer.getHeaders().setContentType(MediaType.parseMediaType("multipart/form-data;boundary=b"));
                    assertThat(new MultipartHttpMessageConverter().read(ResolvableType.forClassWithGenerics(MultiValueMap.class, String.class, Part.class), answer, null)).isNotNull();
                }),
                real("the JDK's HttpURLConnection", List.of("DEBUG sun.net.www.protocol.http.HttpURLConnection"), () -> {
                    HttpURLConnection connection = (HttpURLConnection) URI.create(web.http() + "/x").toURL().openConnection();
                    connection.setRequestProperty("X-Token", VALUE);
                    connection.getInputStream().readAllBytes();
                }),
                real("Apache HttpClient 5", List.of("DEBUG org.apache.hc.client5.http.wire", "DEBUG org.apache.hc.client5.http.headers"), () -> {
                    try (var client = HttpClients.createDefault()) {
                        client.execute(ClassicRequestBuilder.post(web.http() + "/x").setHeader("Authorization", TOKEN).setEntity(JSON, ContentType.APPLICATION_JSON).build(),
                                one -> EntityUtils.toString(one.getEntity()));
                    }
                }),
                real("Apache HttpClient 5: a cookie", List.of("DEBUG org.apache.hc.client5.http.protocol.ResponseProcessCookies", "DEBUG org.apache.hc.client5.http.protocol.RequestAddCookies"), () -> {
                    try (var client = HttpClients.createDefault()) {
                        for (int visit = 0; visit < 2; visit++) {
                            client.execute(ClassicRequestBuilder.get(web.http() + "/x").build(), one -> EntityUtils.toString(one.getEntity()));
                        }
                    }
                }),
                real("Apache HttpClient 5 over HTTP/2", List.of("DEBUG org.apache.hc.client5.http2.frame.payload"), () -> {
                    try (CloseableHttpAsyncClient client = HttpAsyncClients.createHttp2Default()) {
                        client.start();
                        SimpleHttpRequest request = SimpleRequestBuilder.post(secure + "/x").setHeader("Authorization", TOKEN).setBody(JSON, ContentType.APPLICATION_JSON).build();
                        client.execute(request, null).get(20, TimeUnit.SECONDS);
                    }
                }),
                real("Apache HttpClient 5: a Kerberos ticket", List.of("DEBUG org.apache.hc.client5.http.impl.auth.GGSSchemeBase"), () -> {
                    var scheme = new org.apache.hc.client5.http.impl.auth.SPNegoScheme();
                    var host = new org.apache.hc.core5.http.HttpHost("127.0.0.1", web.port());
                    var context = org.apache.hc.client5.http.protocol.HttpClientContext.create();
                    scheme.processChallenge(new org.apache.hc.client5.http.auth.AuthChallenge(org.apache.hc.client5.http.auth.ChallengeType.TARGET, "Negotiate"), context);
                    withATicket(() -> scheme.generateAuthResponse(host, ClassicRequestBuilder.get(web.http() + "/x").build(), context));
                }),
                real("Apache HttpClient 4", List.of("DEBUG org.apache.http.wire", "DEBUG org.apache.http.headers", "DEBUG org.apache.http.client.protocol.ResponseProcessCookies",
                        "DEBUG org.apache.http.client.protocol.RequestAddCookies"), () -> {
                            try (var client = org.apache.http.impl.client.HttpClients.createDefault()) {
                                for (int visit = 0; visit < 2; visit++) {
                                    client.execute(new HttpGet(web.http() + "/x")).close();
                                }
                            }
                        }),
                real("Apache HttpClient 4: a Kerberos ticket", List.of("DEBUG org.apache.http.impl.auth.SPNegoScheme"), () -> {
                    var scheme = new org.apache.http.impl.auth.SPNegoScheme();
                    var context = org.apache.http.client.protocol.HttpClientContext.create();
                    context.setAttribute(org.apache.http.client.protocol.HttpClientContext.HTTP_ROUTE,
                            new org.apache.http.conn.routing.HttpRoute(new org.apache.http.HttpHost("127.0.0.1", web.port())));
                    scheme.processChallenge(new org.apache.http.message.BasicHeader("WWW-Authenticate", "Negotiate"));
                    withATicket(() -> scheme.authenticate(null, new HttpGet(web.http() + "/x"), context));
                }),
                real("Jetty's client", List.of("DEBUG org.eclipse.jetty.client.transport.HttpSender", "DEBUG org.eclipse.jetty.http.HttpGenerator",
                        "DEBUG org.eclipse.jetty.io.SocketChannelEndPoint"), () -> {
                    var client = new org.eclipse.jetty.client.HttpClient();
                    client.start();
                    try {
                        client.POST(web.http() + "/x").headers(one -> one.put("Authorization", TOKEN)).body(new StringRequestContent("application/json", JSON)).send();
                    } finally {
                        client.stop();
                    }
                }),
                real("the AWS SDK's S3 client: a session token", List.of("DEBUG software.amazon.awssdk.http.auth.aws.internal.signer.DefaultV4RequestSigner"), () -> {
                    try (S3Client client = S3Client.builder().endpointOverride(URI.create(web.http())).region(Region.EU_CENTRAL_1).credentialsProvider(session).forcePathStyle(true).build()) {
                        client.putObject(one -> one.bucket("lake").key("k"), software.amazon.awssdk.core.sync.RequestBody.fromString(VALUE));
                    }
                }),
                real("the AWS SDK's legacy signer: a session token", List.of("DEBUG software.amazon.awssdk.auth.signer.Aws4Signer"),
                        () -> Aws4Signer.create().sign(SdkHttpFullRequest.builder().method(SdkHttpMethod.GET).uri(URI.create("https://s3.example/k")).build(), Aws4SignerParams.builder()
                                .awsCredentials(AwsSessionCredentials.create("AKID", "secret", VALUE)).signingName("s3").signingRegion(Region.EU_CENTRAL_1).build())),
                real("the AWS SDK's asynchronous S3 client", List.of("DEBUG io.netty.handler.logging.LoggingHandler"),
                        () -> put(S3AsyncClient.builder().endpointOverride(URI.create(web.http())), session)),
                real("the AWS SDK's asynchronous S3 client over HTTP/2", List.of("DEBUG io.netty.handler.codec.http2.Http2FrameLogger"),
                        () -> put(S3AsyncClient.builder().endpointOverride(URI.create(secure)).httpClientBuilder(NettyNioAsyncHttpClient.builder().protocol(Protocol.HTTP2)), session)),
                real("Pulsar's client: a token on a lookup over HTTP", List.of("DEBUG org.apache.pulsar.shade.org.asynchttpclient.netty.handler.HttpHandler",
                        "TRACE org.apache.pulsar.shade.io.netty.handler.logging.LoggingHandler"), () -> {
                            try (Loopback broker = Loopback.http("{\"partitions\":0}", VALUE)) {
                                lookUp(broker);
                            }
                        }),
                real("Pulsar's client: a token on a lookup it sends again", List.of("DEBUG org.apache.pulsar.shade.org.asynchttpclient.netty.request.NettyRequestSender"), () -> {
                    try (Loopback broker = Loopback.http("{\"partitions\":0}", VALUE, 1)) {
                        lookUp(broker);
                    }
                }),
                real("the AsyncHttpClient inside Pulsar's client: a Kerberos ticket", List.of("DEBUG org.apache.pulsar.shade.org.asynchttpclient.spnego.SpnegoEngine"),
                        () -> withATicket(() -> new SpnegoEngine().generateToken("127.0.0.1"))),
                real("Pulsar's client: a message in a table view", List.of("DEBUG org.apache.pulsar.client.impl.TableViewImpl"), WhatCrossesTheWireTest::tableView),
                real("Netty: a cookie it refuses", List.of("DEBUG io.netty.handler.codec.http.cookie.ServerCookieDecoder", "DEBUG io.netty.handler.codec.http.CookieDecoder",
                        "DEBUG org.apache.pulsar.shade.io.netty.handler.codec.http.cookie.ClientCookieDecoder"), () -> {
                            assertThat(post("/people", JSON, "Cookie", "session=" + VALUE + ",x")).startsWith("200");
                            io.netty.handler.codec.http.CookieDecoder.decode("session=" + VALUE + ",x");
                            ClientCookieDecoder.STRICT.decode("session=" + VALUE + ",x");
                        }));
    }

    static List<Real> servers() {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new Servlet()).build();
        return List.of(
                real("Spring MVC: a body in and out", List.of("TRACE org.springframework.web.servlet.mvc.method.annotation.RequestResponseBodyMethodProcessor",
                        "TRACE org.springframework.web.method.HandlerMethod"), () -> perform(mvc, "/people", JSON)),
                real("Spring MVC: a body as an entity", List.of("TRACE org.springframework.web.servlet.mvc.method.annotation.HttpEntityMethodProcessor"), () -> perform(mvc, "/entity", JSON)),
                real("Spring MVC: a part of a form", List.of("TRACE org.springframework.web.servlet.mvc.method.annotation.RequestPartMethodArgumentResolver"), () -> {
                    MockPart part = new MockPart("one", JSON.getBytes(StandardCharsets.UTF_8));
                    part.getHeaders().setContentType(MediaType.APPLICATION_JSON);
                    assertThat(mvc.perform(MockMvcRequestBuilders.multipart("/part").part(part)).andReturn().getResponse().getStatus()).isEqualTo(200);
                }),
                real("Spring MVC: a refused body its own handler answers", List.of("DEBUG org.springframework.web.servlet.mvc.method.annotation.ExceptionHandlerExceptionResolver"),
                        () -> perform(mvc, "/number", "{\"count\":\"" + VALUE + "\"}")),
                real("Spring MVC: the model of a view", List.of("DEBUG org.springframework.web.servlet.view.json.JacksonJsonView"), () -> perform(mvc, "/view", JSON)),
                real("Spring MVC: what one request leaves for the next", List.of("TRACE org.springframework.web.servlet.support.SessionFlashMapManager"), () -> {
                    FlashMap left = new FlashMap();
                    left.put("name", VALUE);
                    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/next");
                    new SessionFlashMapManager().saveOutputFlashMap(left, request, new MockHttpServletResponse());
                    assertThat(new SessionFlashMapManager().retrieveAndUpdate(request, new MockHttpServletResponse()).get("name")).isEqualTo(VALUE);
                }),
                real("Spring WebFlux: a body in and out", List.of("TRACE org.springframework.http.codec.json.JacksonJsonDecoder", "TRACE org.springframework.http.codec.json.JacksonJsonEncoder"),
                        () -> assertThat(post("/people", JSON)).startsWith("200").contains(VALUE)),
                real("Spring WebFlux: the model of a view", List.of("DEBUG org.springframework.web.reactive.result.view.RedirectView"), () -> assertThat(post("/view", JSON)).startsWith("303")),
                real("Spring GraphQL: a literal, and a controller's argument", List.of("DEBUG org.springframework.graphql.server.webflux.GraphQlHttpHandler",
                        "TRACE org.springframework.graphql.data.method.HandlerMethod"),
                        () -> assertThat(post("/graphql", "{\"query\":\"{ greet(name: \\\"" + VALUE + "\\\") }\"}")).contains("hello")),
                real("Spring GraphQL's WebSocket client: an answer nobody waits for any more", List.of("DEBUG org.springframework.graphql.client.WebSocketGraphQlTransport"), () -> {
                    WebSocketGraphQlClient client = WebSocketGraphQlClient.builder("ws://127.0.0.1:" + http2.port() + "/graphql", new ReactorNettyWebSocketClient()).build();
                    client.document("{ greet }").retrieve("greet").toEntity(String.class).block(SOON);
                    client.stop().block(SOON);
                }),
                real("Spring Cloud Gateway: the headers it relays",
                        List.of("DEBUG org.springframework.cloud.gateway.filter.headers.observation.ObservedRequestHttpHeadersFilter"), () -> assertThat(post("/relay", JSON)).startsWith("200")),
                real("Spring Messaging: a handler's argument", List.of("TRACE org.springframework.messaging.handler.HandlerMethod"),
                        () -> new InvocableHandlerMethod(new Listener(), Listener.class.getMethod("on", String.class)).invoke(new GenericMessage<>("x"), VALUE)),
                real("Spring Messaging: a STOMP frame and the broker's copy", List.of("TRACE org.springframework.messaging.simp.stomp.StompDecoder",
                        "DEBUG org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler"), WhatCrossesTheWireTest::stomp),
                new Real("Spring Messaging: a STOMP frame, only the fallback category open", List.of("TRACE org.springframework.web.SimpLogging"),
                        Map.of("org.springframework.web.SimpLogging", Level.TRACE), WhatCrossesTheWireTest::stomp));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource({"databases", "httpClients", "servers"})
    void aRealCallPrintsTheValueAtTrace_andNotWithTheFloor(Real one) throws Exception {
        assertThat(PrintedLines.printing(VALUE, PrintedLines.capture(null, one.open(), one.call()))).as(one.what() + ", without the floor").containsAll(one.prints());
        assertThat(PrintedLines.printing(VALUE, PrintedLines.capture(new WireLoggerFloor(), one.open(), one.call()))).as(one.what() + ", with the floor").isEmpty();
    }

    @Test
    void everyNameOnTheListIsDrivenByACall() {
        List<String> printed = java.util.stream.Stream.of(databases(), httpClients(), servers()).flatMap(List::stream).flatMap(one -> one.prints().stream())
                .map(one -> one.substring(one.indexOf(' ') + 1)).toList();
        assertThat(WireLoggerFloor.FLOORED).filteredOn(name -> printed.stream().noneMatch(one -> one.equals(name) || one.startsWith(name + "."))).as("on the list, and no call here prints under it")
                .isEqualTo(NOT_DRIVEN);
    }

    /** The README's list of what passes, each with a real call: a line at INFO or above, and what a switch asks for that the program sets itself. */
    @Test
    void whatTheFloorDoesNotStop() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new Strict()).build();
        assertThat(with(() -> mvc.perform(json("/number", "{\"count\":\"" + VALUE + "\"}")).andReturn())).as("Spring MVC names a piece of a body it cannot read")
                .containsExactly("WARN org.springframework.web.servlet.mvc.support.DefaultHandlerExceptionResolver");
        assertThat(with(() -> update("jdbc:mysql://127.0.0.1:" + mysql.port() + "/db?sslMode=DISABLED&user=iron&password=pw&logger=Slf4JLogger&profileSQL=true", VALUE)))
                .as("Connector/J's profiler").containsExactly("INFO MySQL");
        assertThat(with(() -> {
            try (var connection = DriverManager.getConnection("jdbc:h2:mem:traced;TRACE_LEVEL_FILE=4"); PreparedStatement statement = connection.prepareStatement("SELECT CAST(? AS VARCHAR)")) {
                statement.setString(1, VALUE);
                statement.executeQuery();
            }
        })).as("H2's own trace on SLF4J").contains("INFO h2database");
        MockMvc showing = MockMvcBuilders.standaloneSetup(new Strict()).addDispatcherServletCustomizer(one -> one.setEnableLoggingRequestDetails(true)).build();
        assertThat(with(() -> showing.perform(json("/number", "{\"count\":1}").header("Authorization", TOKEN)).andReturn())).as("spring.mvc.log-request-details")
                .containsExactly("TRACE org.springframework.test.web.servlet.TestDispatcherServlet");
        assertThat(with(() -> post(detailed, "/people", JSON, "Authorization", TOKEN))).as("spring.http.codecs.log-request-details")
                .containsExactly("TRACE org.springframework.web.server.adapter.HttpWebHandlerAdapter");
    }

    private static List<String> with(PrintedLines.Call call) throws Exception {
        return PrintedLines.of(VALUE, new WireLoggerFloor(), call);
    }

    private static void run(ConnectionFactory database, Function<Connection, Statement> statement) {
        Mono.usingWhen(database.create(), one -> Flux.from(statement.apply(one).execute()).flatMap(Result::getRowsUpdated).then(), Connection::close).block(SOON);
    }

    private static void update(String url, String value) throws Exception {
        try (var connection = DriverManager.getConnection(url); PreparedStatement statement = connection.prepareStatement("UPDATE t SET a = ?")) {
            statement.setString(1, value);
            statement.executeUpdate();
        }
    }

    private static ByteArrayResource script(String text) {
        return new ByteArrayResource(text.getBytes(StandardCharsets.UTF_8));
    }

    private static void put(S3AsyncClientBuilder client, StaticCredentialsProvider session) throws Exception {
        try (S3AsyncClient one = client.region(Region.EU_CENTRAL_1).credentialsProvider(session).forcePathStyle(true).build()) {
            one.putObject(object -> object.bucket("lake").key("k"), AsyncRequestBody.fromString(VALUE)).get(20, TimeUnit.SECONDS);
        }
    }

    /** A GraphQL server's side of a WebSocket: before the answer to a question it sends one to a question nobody asked. */
    private static List<String> graphQl(String said) {
        String next = "{\"type\":\"next\",\"id\":\"%s\",\"payload\":{\"data\":{\"greet\":\"%s\"}}}";
        return said.contains("connection_init") ? List.of("{\"type\":\"connection_ack\"}")
                : said.contains("subscribe") ? List.of(next.formatted("gone", VALUE), next.formatted("1", "hello"), "{\"type\":\"complete\",\"id\":\"1\"}") : List.of();
    }

    private static void stomp() {
        new StompDecoder().decode(ByteBuffer.wrap(("SEND\ndestination:/topic/a\ncontent-type:text/plain\n\n" + VALUE + "\0").getBytes(StandardCharsets.UTF_8)));
        ExecutorSubscribableChannel channel = new ExecutorSubscribableChannel();
        SimpleBrokerMessageHandler broker = new SimpleBrokerMessageHandler(channel, channel, channel, List.of("/topic"));
        broker.start();
        SimpMessageHeaderAccessor headers = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
        headers.setDestination("/topic/a");
        headers.setContentType(MimeTypeUtils.TEXT_PLAIN);
        broker.handleMessage(MessageBuilder.createMessage(VALUE.getBytes(StandardCharsets.UTF_8), headers.getMessageHeaders()));
        broker.stop();
    }

    /** The JDK's Kerberos hands out a ticket whose encoded form, which is what a client sends and logs, is the value: only the key distribution centre is missing. */
    private static void withATicket(PrintedLines.Call call) throws Exception {
        GSSManager kerberos = mock(GSSManager.class, RETURNS_DEEP_STUBS);
        when(kerberos.createContext(any(), any(), any(), anyInt()).initSecContext(any(), anyInt(), anyInt())).thenReturn(Base64.getDecoder().decode(VALUE));
        try (var here = mockStatic(GSSManager.class)) {
            here.when(GSSManager::getInstance).thenReturn(kerberos);
            call.run();
        }
    }

    private static void lookUp(Loopback broker) throws Exception {
        try (PulsarClient client = PulsarClient.builder().serviceUrl(broker.http()).authentication(AuthenticationFactory.token(VALUE)).build()) {
            client.getPartitionsForTopic("persistent://public/default/t").get(20, TimeUnit.SECONDS);
        }
    }

    /** Pulsar's own table view over a reader that has one message: only the broker is missing. */
    @SuppressWarnings("unchecked")
    private static void tableView() throws Exception {
        Message<String> message = mock(Message.class);
        when(message.hasKey()).thenReturn(true);
        when(message.getKey()).thenReturn("key");
        when(message.getValue()).thenReturn(VALUE);
        when(message.size()).thenReturn(VALUE.length());
        Reader<String> reader = mock(Reader.class);
        when(reader.getLastMessageIdsAsync()).thenReturn(CompletableFuture.completedFuture(List.of()));
        when(reader.hasMessageAvailableAsync()).thenReturn(CompletableFuture.completedFuture(true), CompletableFuture.completedFuture(false));
        when(reader.readNextAsync()).thenReturn(CompletableFuture.completedFuture(message), new CompletableFuture<>());
        ReaderBuilder<String> readers = mock(ReaderBuilder.class, RETURNS_SELF);
        doReturn(CompletableFuture.completedFuture(reader)).when(readers).createAsync();
        PulsarClientImpl client = mock(PulsarClientImpl.class);
        when(client.newReader(Schema.STRING)).thenReturn(readers);
        when(client.newTableView(any(Schema.class))).thenCallRealMethod();
        assertThat(client.newTableView(Schema.STRING).topic("persistent://public/default/t").create().get("key")).isEqualTo(VALUE);
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder json(String path, String body) {
        return MockMvcRequestBuilders.post(path).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static void perform(MockMvc mvc, String path, String body) throws Exception {
        assertThat(mvc.perform(json(path, body)).andReturn().getResponse().getStatus()).isEqualTo(200);
    }

    private static String post(String path, String body, String... header) throws Exception {
        return post(app, path, body, header.length == 0 ? new String[] {"Authorization", TOKEN} : header);
    }

    private static String post(ConfigurableApplicationContext at, String path, String body, String... header) throws Exception {
        URI uri = URI.create("http://127.0.0.1:" + ((WebServerApplicationContext) at).getWebServer().getPort() + path);
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpResponse<String> answer = client.send(HttpRequest.newBuilder(uri).header("Content-Type", "application/json").headers(header).POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                    HttpResponse.BodyHandlers.ofString());
            return answer.statusCode() + " " + answer.body();
        }
    }

    private static ConfigurableApplicationContext program(String... settings) {
        return SpringApplication.run(Program.class, java.util.stream.Stream.concat(java.util.stream.Stream.of("--server.port=0", "--spring.main.web-application-type=reactive"),
                java.util.stream.Stream.of(settings)).toArray(String[]::new));
    }

    /** A person, and a number no text fits. */
    record Person(String name) {
    }

    record Count(int count) {
    }

    interface People {
        @PostExchange("/people")
        String add(@RequestHeader("Authorization") String token, @org.springframework.web.bind.annotation.RequestBody String person);
    }

    public static class Listener {
        public String on(String word) {
            return "heard";
        }
    }

    @RestController
    static class Strict {
        @PostMapping("/number")
        String number(@RequestBody Count count) {
            return "ok";
        }
    }

    @RestController
    static class Servlet extends Strict {
        @PostMapping("/people")
        Person add(@RequestBody Person person) {
            return person;
        }

        @PostMapping("/entity")
        HttpEntity<Person> entity(HttpEntity<Person> person) {
            return new HttpEntity<>(person.getBody());
        }

        @PostMapping("/part")
        String part(@RequestPart("one") Person person) {
            return "ok";
        }

        @PostMapping("/view")
        ModelAndView view(@RequestBody Person person) {
            return new ModelAndView(new JacksonJsonView(), Map.of("name", person.name()));
        }

        @ExceptionHandler(HttpMessageNotReadableException.class)
        String refused() {
            return "refused";
        }
    }

    @Controller
    static class Greetings {
        @QueryMapping
        String greet(@Argument String name) {
            return "hello";
        }

        @PostMapping("/people")
        Mono<HttpEntity<Person>> add(@RequestBody Person person, @CookieValue(name = "session", required = false) String session) {
            return Mono.just(new HttpEntity<>(person));
        }

        @PostMapping("/view")
        Rendering view(@RequestBody Person person) {
            return Rendering.redirectTo("/next").modelAttribute("name", person.name()).build();
        }
    }

    /** A WebFlux program with Spring GraphQL and Spring Cloud Gateway in it. */
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @Import(Greetings.class)
    static class Program {
        @Bean
        ObservationRegistry observations() {
            ObservationRegistry observations = ObservationRegistry.create();
            observations.observationConfig().observationHandler(any -> true);
            return observations;
        }

        @Bean
        ObservedRequestHttpHeadersFilter relayedHeaders(ObservationRegistry observations) {
            return new ObservedRequestHttpHeadersFilter(observations);
        }

        @Bean
        RouterFunction<ServerResponse> graphql(ApplicationContext context) {
            AnnotatedControllerConfigurer controllers = new AnnotatedControllerConfigurer();
            controllers.setApplicationContext(context);
            controllers.afterPropertiesSet();
            GraphQlSource source = GraphQlSource.schemaResourceBuilder().schemaResources(script("type Query { greet(name: String): String }")).configureRuntimeWiring(controllers).build();
            GraphQlHttpHandler handler = new GraphQlHttpHandler(WebGraphQlHandler.builder(new DefaultExecutionGraphQlService(source)).build());
            return RouterFunctions.route().POST("/graphql", handler::handleRequest).build();
        }
    }
}
