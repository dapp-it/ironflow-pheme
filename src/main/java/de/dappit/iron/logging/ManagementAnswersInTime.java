// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.logging;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.actuate.autoconfigure.web.ManagementContextConfiguration;
import org.springframework.boot.actuate.autoconfigure.web.ManagementContextType;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.http.server.reactive.HttpHandler;

/**
 * The same limit on a management port of its own ({@code management.server.port}). Spring Boot runs that port in a context beside the program's and asks no
 * {@code WebHttpHandlerBuilderCustomizer} there. Left out together with {@link NobodyWaitsForeverAutoConfiguration}.
 */
@ManagementContextConfiguration(value = ManagementContextType.CHILD, proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
@ConditionalOnBean(name = NobodyWaitsForeverAutoConfiguration.ANSWER_IN_TIME)
class ManagementAnswersInTime {

    @Bean
    static BeanPostProcessor managementAnswersInTime(@Value(NobodyWaitsForeverAutoConfiguration.WITHIN) String declared) {
        Duration limit = NobodyWaitsForeverAutoConfiguration.limit(declared);
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String name) {
                return bean instanceof HttpHandler handler ? new AnswerInTime(handler, limit) : bean;
            }
        };
    }
}
