// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.logging;

import java.util.HashSet;
import java.util.Set;

/**
 * The names the clients of {@link OpenLoggersTest} log under below INFO that are not on the floor's list: package by package, each class whose texts have been
 * read. They name connections, routes, counts, states, sizes and paths; none of them was found to print a body, a header, a cookie, a password or a statement,
 * with two exceptions. {@code HttpWebHandlerAdapter} and {@code DispatcherServlet} print the headers of a request once a program switches request details on.
 * {@code DefaultMetadataExtractor} prints what an RSocket request brings as metadata, and no call here drives it.
 */
final class OpenLoggers {

    private static final String NAMES = """
            -: global
            _reactor.netty.channel: LeakDetection
            com.mysql.cj.log: Slf4JLogger
            com.scurrilous.circe.checksum: Java9IntHash
            io.lettuce.core: AbstractRedisClient Operators RedisAuthenticationHandler RedisChannelHandler RedisClient RedisHandshake RedisPublisher
            io.lettuce.core.cluster: AbstractClusterNodeConnectionFactory ClusterNodeEndpoint ClusterTopologyRefreshScheduler PooledClusterConnectionProvider
                    RedisClusterClient RoundRobinSocketAddressSupplier
            io.lettuce.core.cluster.topology: DefaultClusterTopologyRefresh
            io.lettuce.core.dynamic: RedisCommandFactory
            io.lettuce.core.event.jfr: EventRecorderHolder
            io.lettuce.core.failover: AbstractRedisMultiDbConnectionBuilder StatefulRedisMultiDbConnectionImpl
            io.lettuce.core.failover.health: HealthCheckImpl LagAwareStrategy RedisRestClient
            io.lettuce.core.masterreplica: MasterReplicaConnectionProvider MasterReplicaTopologyRefresh ReplicaTopologyProvider SentinelConnector SentinelTopologyProvider
                    SentinelTopologyRefresh
            io.lettuce.core.protocol: ConnectionWatchdog DefaultEndpoint MaintenanceAwareConnectionWatchdog MaintenanceAwareExpiryWriter ReconnectionHandler
                    RedisStateMachine
            io.lettuce.core.resource: DefaultClientResources DefaultEventLoopGroupProvider EpollProvider ExtendedKeepAliveSupport IOUringProvider KqueueProvider
            io.lettuce.core.support: LettuceCdiExtension
            io.lettuce.core.support.http: HttpClientResources NettyHttpClientProvider
            io.netty.handler.codec.http: HttpObjectAggregator
            io.netty.handler.codec.http.cors: CorsHandler
            io.netty.handler.codec.http.websocketx: WebSocket08FrameDecoder WebSocket08FrameEncoder WebSocketClientHandshaker07 WebSocketClientHandshaker08
                    WebSocketClientHandshaker13 WebSocketServerHandshaker WebSocketServerHandshaker00 WebSocketServerHandshaker07 WebSocketServerHandshaker08
                    WebSocketServerHandshaker13
            io.netty.handler.codec.http2: Http2ConnectionHandler Http2FrameCodec Http2MaxRstFrameLimitEncoder Http2MaxRstFrameListener
            io.netty.handler.flow: FlowControlHandler
            io.netty.handler.pcap: PcapWriteHandler PcapWriter
            io.netty.handler.ssl: BouncyCastlePemReader CipherSuiteConverter JdkDelegatingPrivateKeyMethod JdkSslContext OpenSsl OpenSslX509TrustManagerWrapper
                    ReferenceCountedOpenSslContext ReferenceCountedOpenSslEngine SslClientHelloHandler SslHandler SslMasterKeyHandler SslUtils
            io.netty.handler.ssl.util: BouncyCastleUtil InsecureTrustManagerFactory OpenJdkSelfSignedCertGenerator SelfSignedCertificate
            io.netty.handler.traffic: AbstractTrafficShapingHandler GlobalChannelTrafficShapingHandler TrafficCounter
            org.apache.hc.client5.http.impl: DefaultAuthenticationStrategy Wire async
            org.apache.hc.client5.http.impl.async: AbstractHttpAsyncClientBase AsyncConnectExec AsyncHttpRequestRetryExec AsyncProtocolExec AsyncRedirectExec
                    H2AsyncClientProtocolStarter H2AsyncMainClientExec HttpAsyncClientProtocolNegotiationStarter HttpAsyncMainClientExec InternalAbstractHttpAsyncClient
                    InternalH2AsyncExecRuntime InternalHttpAsyncExecRuntime LogAppendable LoggingAsyncClientExchangeHandler LoggingIOSession MinimalH2AsyncClient
                    MinimalHttpAsyncClient
            org.apache.hc.client5.http.impl.auth: AuthCacheKeeper AuthenticationHandler BasicAuthCache BasicScheme BearerScheme DigestScheme NTLMScheme
            org.apache.hc.client5.http.impl.classic: AbstractBackoff BackoffStrategyExec ConnectExec ExponentialBackoffManager HttpRequestRetryExec InternalExecRuntime
                    InternalHttpClient LinearBackoffManager MainClientExec ProtocolExec RedirectExec
            org.apache.hc.client5.http.impl.cookie: PublicSuffixDomainFilter
            org.apache.hc.client5.http.impl.io: BasicHttpClientConnectionManager DefaultHttpClientConnectionOperator DefaultManagedHttpClientConnection
                    LenientHttpResponseParser PoolingHttpClientConnectionManager
            org.apache.hc.client5.http.impl.nio: DefaultAsyncClientConnectionOperator DefaultManagedAsyncClientConnection H2SharingConnPool MultihomeIOSessionRequester
                    PoolingAsyncClientConnectionManager
            org.apache.hc.client5.http.impl.routing: DistributedProxySelector
            org.apache.hc.client5.http.socket: UnixDomainSocketFactory
            org.apache.hc.client5.http.ssl: AbstractClientTlsStrategy DefaultHostnameVerifier SSLConnectionSocketFactory
            org.apache.hc.client5.http2: flow
            org.apache.http.conn.ssl: AbstractVerifier DefaultHostnameVerifier SSLConnectionSocketFactory
            org.apache.http.impl.client: AbstractAuthenticationHandler AuthenticationStrategyAdaptor AuthenticationStrategyImpl AutoRetryHttpClient BasicAuthCache
                    DefaultRedirectHandler DefaultRedirectStrategy DefaultRequestDirector
            org.apache.http.impl.conn: BasicClientConnectionManager BasicHttpClientConnectionManager CPoolEntry DefaultClientConnection DefaultClientConnectionOperator
                    DefaultHttpClientConnectionOperator DefaultHttpResponseParser DefaultResponseParser HttpPoolEntry IdleConnectionHandler
                    LoggingManagedHttpClientConnection PoolingClientConnectionManager PoolingHttpClientConnectionManager SingleClientConnManager Wire
            org.apache.http.impl.conn.tsccm: AbstractConnPool ConnPoolByRoute RouteSpecificPool ThreadSafeClientConnManager
            org.apache.http.impl.execchain: ConnectionHolder MainClientExec ProtocolExec RedirectExec RetryExec ServiceUnavailableRetryExec
            org.apache.pulsar.client.admin.internal: PulsarAdminImpl
            org.apache.pulsar.client.admin.internal.http: AsyncHttpConnector
            org.apache.pulsar.client.impl: BatchMessageContainerImpl BatchMessageKeyBasedContainer BinaryProtoLookupService ClientCnx ConnectionPool ConsumerBase
                    ConsumerImpl GeoReplicationProducerImpl HttpClient MultiTopicsConsumerImpl PartitionedProducerImpl PatternConsumerUpdateQueue
                    PatternMultiTopicsConsumerImpl PersistentAcknowledgmentsGroupingTracker ProducerImpl PulsarClientImpl PulsarServiceNameResolver
                    SameAuthParamsLookupAutoClusterFailover TopicListWatcher TransactionMetaStoreHandler ZeroQueueConsumerImpl
            org.apache.pulsar.client.impl.auth.oauth2: AuthenticationOAuth2 FlowBase
            org.apache.pulsar.client.impl.schema: ProtobufNativeSchemaUtils
            org.apache.pulsar.client.impl.schema.reader: MultiVersionAvroReader
            org.apache.pulsar.client.impl.tracing: OpenTelemetryConsumerInterceptor OpenTelemetryProducerInterceptor
            org.apache.pulsar.client.impl.transaction: TransactionBuilderImpl TransactionCoordinatorClientImpl
            org.apache.pulsar.client.schema: AvroTrustedClasses
            org.apache.pulsar.common.allocator: PulsarByteBufAllocator
            org.apache.pulsar.common.nar: NarClassLoader
            org.apache.pulsar.common.protocol: PulsarDecoder PulsarHandler
            org.apache.pulsar.common.sasl: JAASCredentialsContainer
            org.apache.pulsar.common.stats: JvmMetrics
            org.apache.pulsar.common.tls: TlsHostnameVerifier
            org.apache.pulsar.common.topics: TopicsPatternFactory
            org.apache.pulsar.common.util: KeyManagerProxy SecurityUtility ShutdownUtil
            org.apache.pulsar.shade.io.netty.handler.codec.compression: Brotli JdkZlibEncoder ZlibCodecFactory Zstd
            org.apache.pulsar.shade.io.netty.handler.codec.http: CookieDecoder HttpObjectAggregator
            org.apache.pulsar.shade.io.netty.handler.codec.http.cors: CorsHandler
            org.apache.pulsar.shade.io.netty.handler.codec.http.websocketx: WebSocket08FrameDecoder WebSocket08FrameEncoder WebSocketClientHandshaker07
                    WebSocketClientHandshaker08 WebSocketClientHandshaker13 WebSocketServerHandshaker WebSocketServerHandshaker00 WebSocketServerHandshaker07
                    WebSocketServerHandshaker08 WebSocketServerHandshaker13
            org.apache.pulsar.shade.io.netty.handler.codec.socksx: SocksPortUnificationServerHandler
            org.apache.pulsar.shade.io.netty.handler.flow: FlowControlHandler
            org.apache.pulsar.shade.io.netty.handler.pcap: PcapWriteHandler PcapWriter
            org.apache.pulsar.shade.io.netty.handler.ssl: BouncyCastlePemReader CipherSuiteConverter JdkSslContext OpenSsl OpenSslX509TrustManagerWrapper
                    ReferenceCountedOpenSslContext ReferenceCountedOpenSslEngine SslClientHelloHandler SslHandler SslMasterKeyHandler SslUtils
            org.apache.pulsar.shade.io.netty.handler.ssl.util: BouncyCastleUtil InsecureTrustManagerFactory OpenJdkSelfSignedCertGenerator SelfSignedCertificate
            org.apache.pulsar.shade.io.netty.handler.traffic: AbstractTrafficShapingHandler GlobalChannelTrafficShapingHandler TrafficCounter
            org.apache.pulsar.shade.org.asynchttpclient: AsyncCompletionHandler RequestBuilderBase
            org.apache.pulsar.shade.org.asynchttpclient.filter: ThrottleRequestFilter
            org.apache.pulsar.shade.org.asynchttpclient.handler.resumable: PropertiesBasedResumableProcessor ResumableAsyncHandler
            org.apache.pulsar.shade.org.asynchttpclient.netty: NettyResponseFuture
            org.apache.pulsar.shade.org.asynchttpclient.netty.channel: ChannelManager Channels DefaultChannelPool NettyConnectListener
            org.apache.pulsar.shade.org.asynchttpclient.netty.timeout: TimeoutTimerTask
            org.apache.pulsar.shade.org.asynchttpclient.request.body.generator: ReactiveStreamsBodyGenerator
            org.apache.pulsar.shade.org.asynchttpclient.webdav: WebDavCompletionHandlerBase
            org.springframework.aot.hint.support: SpringFactoriesLoaderRuntimeHints
            org.springframework.cloud.gateway.actuate: AbstractGatewayControllerEndpoint
            org.springframework.cloud.gateway.config: ConfigurableHintsRegistrationProcessor GatewayProperties
            org.springframework.cloud.gateway.discovery: DiscoveryClientRouteDefinitionLocator
            org.springframework.cloud.gateway.filter: ForwardRoutingFilter GatewayMetricsFilter NettyRoutingFilter NettyWriteResponseFilter
                    ReactiveLoadBalancerClientFilter RouteToRequestUrlFilter WebsocketRoutingFilter WeightCalculatorWebFilter
            org.springframework.cloud.gateway.filter.factory: JsonToGrpcGatewayFilterFactory PrefixPathGatewayFilterFactory RetryGatewayFilterFactory
            org.springframework.cloud.gateway.filter.factory.cache: LocalResponseCacheProperties
            org.springframework.cloud.gateway.filter.factory.cache.postprocessor: RemoveHeadersAfterCacheExchangeMutator
            org.springframework.cloud.gateway.filter.headers: ForwardedHeadersFilter XForwardedHeadersFilter
            org.springframework.cloud.gateway.filter.headers.observation: ObservationClosingWebExceptionHandler ObservedResponseHttpHeadersFilter
            org.springframework.cloud.gateway.filter.ratelimit: Bucket4jRateLimiter RedisRateLimiter
            org.springframework.cloud.gateway.handler: FilteringWebHandler RoutePredicateHandlerMapping
            org.springframework.cloud.gateway.handler.predicate: PathRoutePredicateFactory ReadBodyRoutePredicateFactory RemoteAddrRoutePredicateFactory
                    VersionRoutePredicateFactory WeightRoutePredicateFactory XForwardedRemoteAddrRoutePredicateFactory
            org.springframework.cloud.gateway.route: CompositeRouteDefinitionLocator RouteDefinitionMetrics RouteDefinitionRouteLocator
            org.springframework.cloud.gateway.support: ServerWebExchangeUtils
            org.springframework.core: SimpleAliasRegistry
            org.springframework.core.annotation: IntrospectionFailureLogger
            org.springframework.core.env: AbstractEnvironment PropertySourcesPropertyResolver SystemEnvironmentPropertySource
            org.springframework.core.io: AbstractResource
            org.springframework.core.io.buffer: DataBufferUtils DataBuffers
            org.springframework.core.io.support: PathMatchingResourcePatternResolver PropertiesLoaderSupport ResourceArrayPropertyEditor SpringFactoriesLoader
            org.springframework.core.log: CompositeLog LogAccessor LogFormatUtils
            org.springframework.core.retry: RetryTemplate
            org.springframework.core.type.filter: AbstractTypeHierarchyTraversingFilter
            org.springframework.graphql.data.federation: FederationSchemaFactory
            org.springframework.graphql.data.method: InvocableHandlerMethodSupport
            org.springframework.graphql.data.method.annotation.support: AnnotatedControllerConfigurer AnnotatedControllerDetectionSupport
                    AnnotatedControllerExceptionResolver DataFetcherHandlerMethodSupport
            org.springframework.graphql.data.pagination: ConnectionFieldTypeVisitor
            org.springframework.graphql.data.query: AutoRegistrationRuntimeWiringConfigurer QueryByExampleDataFetcher QuerydslDataFetcher
            org.springframework.graphql.execution: DefaultSchemaResourceGraphQlSourceBuilder ExceptionResolversExceptionHandler SchemaMappingInspector
            org.springframework.http: ETag
            org.springframework.http.client: SubscriberInputStream
            org.springframework.http.client.reactive: ReactorClientHttpResponse
            org.springframework.http.client.support: HttpAccessor
            org.springframework.http.converter.json: AbstractJackson2HttpMessageConverter
            org.springframework.http.server.reactive: AbstractListenerReadPublisher AbstractListenerWriteFlushProcessor AbstractListenerWriteProcessor
                    ReactorHttpHandlerAdapter ServletHttpHandlerAdapter ServletServerHttpRequest ServletServerHttpResponse WriteResultPublisher
            org.springframework.jdbc.config: SortedResourcesFactoryBean
            org.springframework.jdbc.datasource: DataSourceTransactionManager DataSourceUtils LazyConnectionDataSourceProxy SingleConnectionDataSource
            org.springframework.jdbc.datasource.embedded: AbstractEmbeddedDatabaseConfigurer
            org.springframework.jdbc.support: CustomSQLExceptionTranslatorRegistry DatabaseStartupValidator JdbcUtils SQLErrorCodesFactory SQLStateSQLExceptionTranslator
            org.springframework.jdbc.support.lob: DefaultLobHandler TemporaryLobCreator
            org.springframework.messaging: MessageHeaders
            org.springframework.messaging.converter: MappingJackson2MessageConverter
            org.springframework.messaging.core: GenericMessagingTemplate
            org.springframework.messaging.handler.annotation.reactive: HeaderMethodArgumentResolver MessageMappingMessageHandler
            org.springframework.messaging.handler.annotation.support: HeaderMethodArgumentResolver
            org.springframework.messaging.handler.invocation: AbstractMethodMessageHandler HandlerMethodReturnValueHandlerComposite InvocableHandlerMethod
            org.springframework.messaging.handler.invocation.reactive: AbstractMethodMessageHandler HandlerMethodReturnValueHandlerComposite InvocableHandlerMethod
                    InvocableHelper
            org.springframework.messaging.rsocket: DefaultMetadataExtractor
            org.springframework.messaging.support: AbstractHeaderMapper AbstractMessageChannel AbstractSubscribableChannel ExecutorSubscribableChannel
            org.springframework.messaging.tcp.reactor: ReactorNettyTcpClient
            org.springframework.r2dbc.connection: R2dbcTransactionManager
            org.springframework.util: CommonsLogWriter ConcurrencyThrottleSupport PlaceholderParser
            org.springframework.web.bind: WebDataBinder
            org.springframework.web.context: AbstractContextLoaderInitializer
            org.springframework.web.context.request.async: CallableInterceptorChain DeferredResult DeferredResultInterceptorChain WebAsyncManager
            org.springframework.web.context.support: AnnotationConfigWebApplicationContext ServletContextAttributeExporter ServletContextResourcePatternResolver
            org.springframework.web.cors: DefaultCorsProcessor
            org.springframework.web.cors.reactive: DefaultCorsProcessor
            org.springframework.web.filter: CommonsRequestLoggingFilter ForwardedHeaderFilter GenericFilterBean RequestContextFilter UrlHandlerFilter
            org.springframework.web.filter.reactive: UrlHandlerFilter
            org.springframework.web.jsf.el: WebApplicationContextFacesELResolver
            org.springframework.web.method.annotation: AbstractWebArgumentResolverAdapter ModelFactory ProblemDetailExceptionHandler
            org.springframework.web.method.support: InvocableHandlerMethod
            org.springframework.web.multipart.support: MultipartFilter
            org.springframework.web.reactive.function.server: RequestPredicates RouterFunctions
            org.springframework.web.reactive.function.server.support: RouterFunctionMapping
            org.springframework.web.reactive.handler: AbstractHandlerMapping AbstractUrlHandlerMapping SimpleUrlHandlerMapping
            org.springframework.web.reactive.resource: CachingResourceResolver CachingResourceTransformer EncodedResourceResolver PathResourceResolver ResourceUrlProvider
                    ResourceWebHandler VersionResourceResolver
            org.springframework.web.reactive.result: ExtendedWebExchangeDataBinder HandlerResultHandlerSupport
            org.springframework.web.reactive.result.method: AbstractHandlerMethodMapping InvocableHandlerMethod
            org.springframework.web.reactive.result.method.annotation: AbstractMessageReaderArgumentResolver AbstractMessageWriterResultHandler ControllerMethodResolver
                    RequestMappingHandlerAdapter RequestPartMethodArgumentResolver
            org.springframework.web.reactive.socket.adapter: AbstractListenerWebSocketSession AbstractWebSocketSession ReactorNettyWebSocketSession
            org.springframework.web.reactive.socket.client: ReactorNettyWebSocketClient StandardWebSocketClient
            org.springframework.web.reactive.socket.server.support: HandshakeWebSocketService
            org.springframework.web.server.adapter: HttpWebHandlerAdapter
            org.springframework.web.server.handler: ResponseStatusExceptionHandler
            org.springframework.web.server.session: DefaultWebSessionManager
            org.springframework.web.servlet: DispatcherServlet FrameworkServlet PageNotFound
            org.springframework.web.servlet.function: RequestPredicates RouterFunctions
            org.springframework.web.servlet.function.support: HandlerFunctionAdapter RouterFunctionMapping
            org.springframework.web.servlet.handler: AbstractDetectingUrlHandlerMapping AbstractHandlerExceptionResolver AbstractHandlerMapping
                    AbstractHandlerMethodMapping AbstractUrlHandlerMapping SimpleMappingExceptionResolver SimpleUrlHandlerMapping
            org.springframework.web.servlet.i18n: CookieLocaleResolver LocaleChangeInterceptor
            org.springframework.web.servlet.mvc: AbstractUrlViewController ServletForwardingController WebContentInterceptor
            org.springframework.web.servlet.mvc.support: DefaultHandlerExceptionResolver
            org.springframework.web.servlet.resource: CachingResourceResolver CachingResourceTransformer EncodedResourceResolver PathResourceResolver
                    ResourceHttpRequestHandler ResourceUrlEncodingFilter ResourceUrlProvider VersionResourceResolver
            org.springframework.web.servlet.support: AbstractFlashMapManager ExtendedServletRequestDataBinder WebContentGenerator
            org.springframework.web.util: DisconnectedClientHelper RfcUriParser UrlPathHelper WhatWgUrlParser
            software.amazon.awssdk.auth.credentials: AwsCredentialsProviderChain InstanceProfileCredentialsProvider
            software.amazon.awssdk.auth.token.credentials: SdkTokenProviderChain
            """;

    static final Set<String> READ = read();

    private OpenLoggers() {
    }

    private static Set<String> read() {
        Set<String> names = new HashSet<>();
        String in = "";
        for (String word : NAMES.strip().split("\\s+")) {
            if (word.endsWith(":")) {
                in = word.equals("-:") ? "" : word.replace(':', '.');
            } else {
                names.add(in + word);
            }
        }
        return names;
    }
}
