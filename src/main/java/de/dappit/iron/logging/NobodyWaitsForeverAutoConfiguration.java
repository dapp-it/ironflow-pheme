// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.logging;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.boot.webflux.autoconfigure.WebHttpHandlerBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import reactor.core.scheduler.Schedulers;

/**
 * For every program that ships this module: {@link AnswerInTime}
 * where it takes requests with WebFlux, on a management port of its own too, {@link ProgramFaults} where it counts anything.
 *
 * <p>{@code app.web.answer-within}: 55 seconds, so behind a gateway that waits a minute the caller still hears the service's own answer, with the id
 * of its request. A program that needs another value names it in its own application.yml. There is no value that turns the limit off.
 */
@AutoConfiguration(afterName = "org.springframework.boot.micrometer.metrics.autoconfigure.CompositeMeterRegistryAutoConfiguration")
public class NobodyWaitsForeverAutoConfiguration {

    static final String ANSWER_IN_TIME = "answerInTime";
    static final String WITHIN = "${app.web.answer-within:55s}";

    static Duration limit(String declared) {
        Duration limit = DurationStyle.detectAndParse(declared);   // read here: a context without Boot's conversions cannot turn 55s into a Duration
        if (!limit.isPositive()) {
            throw new IllegalStateException("app.web.answer-within must be longer than nothing, it is " + limit);
        }
        return limit;
    }

    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
    @ConditionalOnClass(WebHttpHandlerBuilderCustomizer.class)
    static class Requests {

        @Bean(ANSWER_IN_TIME)
        WebHttpHandlerBuilderCustomizer answerInTime(@Value(WITHIN) String declared) {
            Duration limit = limit(declared);
            return builder -> builder.httpHandlerDecorator(next -> new AnswerInTime(next, limit));
        }
    }

    @ConditionalOnClass({MeterRegistry.class, Schedulers.class})
    static class Faults {

        @Bean
        @ConditionalOnBean(MeterRegistry.class)
        ProgramFaults programFaults(MeterRegistry meters) {
            return new ProgramFaults(meters);
        }
    }
}
