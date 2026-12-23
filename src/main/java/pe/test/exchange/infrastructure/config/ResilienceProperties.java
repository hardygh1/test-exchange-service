package pe.test.exchange.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "exchange-rate.resilience")
public record ResilienceProperties(RetryProperties retry, CircuitBreakerProperties circuitBreaker) {

    public record RetryProperties(int maxAttempts, Duration waitDuration, double backoffMultiplier) {
    }

    public record CircuitBreakerProperties(int slidingWindowSize,
                                           int minimumNumberOfCalls,
                                           float failureRateThreshold,
                                           Duration waitDurationInOpenState,
                                           int permittedCallsInHalfOpenState) {
    }
}
