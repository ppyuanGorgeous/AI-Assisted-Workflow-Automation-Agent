package com.deepak.prreview.connectors;

import com.deepak.prreview.common.DependencyUnavailableException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.core.IntervalFunction;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import java.time.Duration;
import java.util.function.Supplier;

public final class ResilientExecutor {

    private static final int MAX_RETRY_ATTEMPTS = 4;
    private static final Duration INITIAL_RETRY_DELAY = Duration.ofMillis(250);
    private static final double BACKOFF_MULTIPLIER = 2.0;
    private static final double RANDOMIZATION_FACTOR = 0.5;

    private final Retry retry;
    private final CircuitBreaker circuitBreaker;
    private final String dependencyName;

    public ResilientExecutor(String dependencyName, CircuitBreaker circuitBreaker) {
        IntervalFunction intervalFunction = IntervalFunction.ofExponentialRandomBackoff(
                INITIAL_RETRY_DELAY,
                BACKOFF_MULTIPLIER,
                RANDOMIZATION_FACTOR);
        RetryConfig retryConfig = RetryConfig.custom()
                .maxAttempts(MAX_RETRY_ATTEMPTS)
                .intervalFunction(intervalFunction)
                .retryOnException(this::isRetryable)
                .build();
        this.retry = Retry.of(dependencyName, retryConfig);
        this.circuitBreaker = circuitBreaker;
        this.dependencyName = dependencyName;
    }

    public <T> T execute(Supplier<T> operation) {
        Supplier<T> guardedOperation = CircuitBreaker.decorateSupplier(circuitBreaker, operation);
        Supplier<T> retriedOperation = Retry.decorateSupplier(retry, guardedOperation);
        try {
            return retriedOperation.get();
        } catch (CallNotPermittedException exception) {
            throw new DependencyUnavailableException(
                    dependencyName + " circuit breaker is open", exception);
        } catch (RuntimeException exception) {
            throw new DependencyUnavailableException(
                    dependencyName + " request failed after retries", exception);
        }
    }

    private boolean isRetryable(Throwable throwable) {
        return !(throwable instanceof IllegalArgumentException);
    }
}
