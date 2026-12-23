package pe.test.exchange.infrastructure.config;

import feign.FeignException;
import feign.RetryableException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.core.IntervalFunction;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(ResilienceProperties.class)
public class ResilienceConfig {

    public static final String EXCHANGE_RATE_API = "exchangeRateApi";

    private static final Logger log = LoggerFactory.getLogger(ResilienceConfig.class);
    private static final int TOO_MANY_REQUESTS = 429;
    private static final int SERVER_ERROR = 500;

    @Bean
    public Retry exchangeRateApiRetry(ResilienceProperties properties) {
        ResilienceProperties.RetryProperties retry = properties.retry();
        RetryConfig config = RetryConfig.custom()
                .maxAttempts(retry.maxAttempts())
                .intervalFunction(IntervalFunction.ofExponentialBackoff(retry.waitDuration(), retry.backoffMultiplier()))
                .retryOnException(ResilienceConfig::isTransientFailure)
                .build();
        Retry instance = Retry.of(EXCHANGE_RATE_API, config);
        instance.getEventPublisher().onRetry(event ->
                log.warn("Reintento {} de consulta al proveedor de tipo de cambio", event.getNumberOfRetryAttempts()));
        return instance;
    }

    @Bean
    public CircuitBreaker exchangeRateApiCircuitBreaker(ResilienceProperties properties) {
        ResilienceProperties.CircuitBreakerProperties circuitBreaker = properties.circuitBreaker();
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(circuitBreaker.slidingWindowSize())
                .minimumNumberOfCalls(circuitBreaker.minimumNumberOfCalls())
                .failureRateThreshold(circuitBreaker.failureRateThreshold())
                .waitDurationInOpenState(circuitBreaker.waitDurationInOpenState())
                .permittedNumberOfCallsInHalfOpenState(circuitBreaker.permittedCallsInHalfOpenState())
                .automaticTransitionFromOpenToHalfOpenEnabled(false)
                .recordException(ResilienceConfig::isTransientFailure)
                .build();
        CircuitBreaker instance = CircuitBreaker.of(EXCHANGE_RATE_API, config);
        instance.getEventPublisher().onStateTransition(event ->
                log.warn("Circuit breaker del proveedor de tipo de cambio: {}", event.getStateTransition()));
        return instance;
    }

    public static boolean isTransientFailure(Throwable error) {
        if (error instanceof RetryableException) {
            return true;
        }
        if (error instanceof FeignException feignError) {
            return feignError.status() >= SERVER_ERROR || feignError.status() == TOO_MANY_REQUESTS;
        }
        return false;
    }
}
