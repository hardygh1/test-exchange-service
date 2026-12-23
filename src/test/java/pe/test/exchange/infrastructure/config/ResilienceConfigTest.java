package pe.test.exchange.infrastructure.config;

import feign.FeignException;
import feign.Request;
import feign.RetryableException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.retry.Retry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("ResilienceConfig: configuración de Retry y Circuit Breaker")
class ResilienceConfigTest {

    private static final Request REQUEST = Request.create(Request.HttpMethod.GET,
            "https://example.test/v6/key/latest/USD", Map.of(), null, StandardCharsets.UTF_8, null);
    private static final ResilienceProperties PROPERTIES = new ResilienceProperties(
            new ResilienceProperties.RetryProperties(3, Duration.ofMillis(500), 2),
            new ResilienceProperties.CircuitBreakerProperties(10, 5, 50, Duration.ofSeconds(30), 2));

    private final ResilienceConfig config = new ResilienceConfig();

    @ParameterizedTest(name = "HTTP {0} es transitorio")
    @DisplayName("Considera transitorios los errores 5xx y 429")
    @ValueSource(ints = {500, 502, 503, 504, 429})
    void testIsTransientFailure_ErroresDelServidorYLimiteSonTransitorios(int status) {
        assertThat(ResilienceConfig.isTransientFailure(errorHttp(status))).isTrue();
    }

    @ParameterizedTest(name = "HTTP {0} no es transitorio")
    @DisplayName("No considera transitorios los errores 4xx del cliente")
    @ValueSource(ints = {400, 401, 403, 404})
    void testIsTransientFailure_ErroresDelClienteNoSonTransitorios(int status) {
        assertThat(ResilienceConfig.isTransientFailure(errorHttp(status))).isFalse();
    }

    @Test
    @DisplayName("Considera transitorios los errores de red y timeout")
    void testIsTransientFailure_ErroresDeRedSonTransitorios() {
        RetryableException timeout = new RetryableException(-1, "Read timed out", Request.HttpMethod.GET,
                new SocketTimeoutException("Read timed out"), (Long) null, REQUEST);

        assertThat(ResilienceConfig.isTransientFailure(timeout)).isTrue();
    }

    @Test
    @DisplayName("No considera transitorias las excepciones ajenas a la llamada HTTP")
    void testIsTransientFailure_OtrasExcepcionesNoSonTransitorias() {
        assertThat(ResilienceConfig.isTransientFailure(new IllegalStateException("error"))).isFalse();
    }

    @Test
    @DisplayName("Construye el Retry con los valores configurados")
    void testExchangeRateApiRetry_UsaLaConfiguracion() {
        Retry retry = config.exchangeRateApiRetry(PROPERTIES);

        assertThat(retry.getName()).isEqualTo(ResilienceConfig.EXCHANGE_RATE_API);
        assertThat(retry.getRetryConfig().getMaxAttempts()).isEqualTo(3);
        assertThat(retry.getRetryConfig().getIntervalBiFunction().apply(1, null)).isEqualTo(500L);
        assertThat(retry.getRetryConfig().getIntervalBiFunction().apply(2, null)).isEqualTo(1000L);
    }

    @Test
    @DisplayName("Construye el Circuit Breaker cerrado y con los valores configurados")
    void testExchangeRateApiCircuitBreaker_UsaLaConfiguracion() {
        CircuitBreaker circuitBreaker = config.exchangeRateApiCircuitBreaker(PROPERTIES);

        assertThat(circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        assertThat(circuitBreaker.getCircuitBreakerConfig().getSlidingWindowSize()).isEqualTo(10);
        assertThat(circuitBreaker.getCircuitBreakerConfig().getMinimumNumberOfCalls()).isEqualTo(5);
        assertThat(circuitBreaker.getCircuitBreakerConfig().getFailureRateThreshold()).isEqualTo(50f);
        assertThat(circuitBreaker.getCircuitBreakerConfig().getPermittedNumberOfCallsInHalfOpenState()).isEqualTo(2);
    }

    private static FeignException errorHttp(int status) {
        return FeignException.errorStatus("getLatestRates", feign.Response.builder()
                .status(status)
                .reason("error")
                .request(REQUEST)
                .headers(Map.of())
                .build());
    }
}
