package pe.test.exchange.infrastructure.external;

import feign.FeignException;
import feign.Request;
import feign.RetryableException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pe.test.exchange.domain.exception.ExchangeRateTemporarilyUnavailableException;
import pe.test.exchange.domain.exception.ExchangeRateTimeoutException;
import pe.test.exchange.domain.exception.ExchangeRateUnavailableException;
import pe.test.exchange.domain.exception.InvalidCurrencyException;
import pe.test.exchange.domain.model.CurrencyCode;
import pe.test.exchange.domain.model.ExchangeRate;
import pe.test.exchange.infrastructure.config.ResilienceConfig;
import pe.test.exchange.infrastructure.config.ResilienceProperties;
import pe.test.exchange.infrastructure.external.dto.ExchangeRateApiResponse;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("ExchangeRateApiAdapter: resiliencia ante fallos del proveedor")
class ExchangeRateApiAdapterResilienceTest {

    private static final String API_KEY = "test-api-key";
    private static final CurrencyCode USD = new CurrencyCode("USD");
    private static final CurrencyCode PEN = new CurrencyCode("PEN");
    private static final Duration ESPERA_CIRCUITO_ABIERTO = Duration.ofMillis(100);
    private static final Request REQUEST = Request.create(Request.HttpMethod.GET,
            "https://example.test/v6/key/latest/USD", Map.of(), null, StandardCharsets.UTF_8, null);
    private static final ExchangeRateApiResponse RESPUESTA_EXITOSA =
            new ExchangeRateApiResponse("success", "USD", Map.of("PEN", new BigDecimal("3.70")), null);

    @Mock
    private ExchangeRateApiClient client;

    private CircuitBreaker circuitBreaker;

    @Nested
    @DisplayName("Retry")
    class Reintentos {

        @Test
        @DisplayName("Reintenta un error 503 y responde cuando el proveedor se recupera")
        void testGetExchangeRate_ReintentaError503YSeRecupera() {
            ExchangeRateApiAdapter adapter = crearAdaptador(3);
            when(client.getLatestRates(API_KEY, "USD")).thenThrow(error503()).thenReturn(RESPUESTA_EXITOSA);

            ExchangeRate rate = adapter.getExchangeRate(USD, PEN);

            assertThat(rate.rate()).isEqualByComparingTo("3.70");
            verify(client, times(2)).getLatestRates(API_KEY, "USD");
        }

        @Test
        @DisplayName("Reintenta timeouts y responde en el último intento")
        void testGetExchangeRate_ReintentaTimeoutsYRespondeEnElUltimoIntento() {
            ExchangeRateApiAdapter adapter = crearAdaptador(3);
            when(client.getLatestRates(API_KEY, "USD"))
                    .thenThrow(timeout()).thenThrow(timeout()).thenReturn(RESPUESTA_EXITOSA);

            assertThat(adapter.getExchangeRate(USD, PEN).rate()).isEqualByComparingTo("3.70");
            verify(client, times(3)).getLatestRates(API_KEY, "USD");
        }

        @Test
        @DisplayName("Reintenta cuando el proveedor limita las solicitudes (429)")
        void testGetExchangeRate_ReintentaError429() {
            ExchangeRateApiAdapter adapter = crearAdaptador(3);
            when(client.getLatestRates(API_KEY, "USD")).thenThrow(error429()).thenReturn(RESPUESTA_EXITOSA);

            assertThat(adapter.getExchangeRate(USD, PEN).rate()).isEqualByComparingTo("3.70");
            verify(client, times(2)).getLatestRates(API_KEY, "USD");
        }

        @Test
        @DisplayName("Reintenta cuando la conexión es rechazada")
        void testGetExchangeRate_ReintentaConexionRechazada() {
            ExchangeRateApiAdapter adapter = crearAdaptador(3);
            when(client.getLatestRates(API_KEY, "USD")).thenThrow(conexionRechazada()).thenReturn(RESPUESTA_EXITOSA);

            assertThat(adapter.getExchangeRate(USD, PEN).rate()).isEqualByComparingTo("3.70");
            verify(client, times(2)).getLatestRates(API_KEY, "USD");
        }

        @Test
        @DisplayName("Agota los reintentos ante errores 5xx y responde proveedor no disponible")
        void testGetExchangeRate_AgotaReintentosYRespondeNoDisponible() {
            ExchangeRateApiAdapter adapter = crearAdaptador(3);
            when(client.getLatestRates(API_KEY, "USD")).thenThrow(error503());

            assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN))
                    .isInstanceOf(ExchangeRateUnavailableException.class);
            verify(client, times(3)).getLatestRates(API_KEY, "USD");
        }

        @Test
        @DisplayName("Agota los reintentos por timeout y responde timeout")
        void testGetExchangeRate_AgotaReintentosPorTimeout() {
            ExchangeRateApiAdapter adapter = crearAdaptador(3);
            when(client.getLatestRates(API_KEY, "USD")).thenThrow(timeout());

            assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN))
                    .isInstanceOf(ExchangeRateTimeoutException.class);
            verify(client, times(3)).getLatestRates(API_KEY, "USD");
        }

        @Test
        @DisplayName("No reintenta una API key inválida (403)")
        void testGetExchangeRate_NoReintentaApiKeyInvalida() {
            ExchangeRateApiAdapter adapter = crearAdaptador(3);
            when(client.getLatestRates(API_KEY, "USD")).thenThrow(error403());

            assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN))
                    .isInstanceOf(ExchangeRateUnavailableException.class);
            verify(client, times(1)).getLatestRates(API_KEY, "USD");
        }

        @Test
        @DisplayName("No reintenta una moneda no soportada por el proveedor")
        void testGetExchangeRate_NoReintentaMonedaNoSoportada() {
            ExchangeRateApiAdapter adapter = crearAdaptador(3);
            when(client.getLatestRates(API_KEY, "USD")).thenThrow(new FeignException.NotFound("not found", REQUEST,
                    "{\"result\":\"error\",\"error-type\":\"unsupported-code\"}".getBytes(StandardCharsets.UTF_8), Map.of()));

            assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN))
                    .isInstanceOf(InvalidCurrencyException.class);
            verify(client, times(1)).getLatestRates(API_KEY, "USD");
        }

        @Test
        @DisplayName("No reintenta una respuesta 200 con result error")
        void testGetExchangeRate_NoReintentaRespuestaConResultError() {
            ExchangeRateApiAdapter adapter = crearAdaptador(3);
            when(client.getLatestRates(API_KEY, "USD"))
                    .thenReturn(new ExchangeRateApiResponse("error", null, null, "quota-reached"));

            assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN))
                    .isInstanceOf(ExchangeRateUnavailableException.class);
            verify(client, times(1)).getLatestRates(API_KEY, "USD");
        }
    }

    @Nested
    @DisplayName("Circuit Breaker")
    class CircuitoDeProteccion {

        @Test
        @DisplayName("Abre el circuito tras fallos transitorios y deja de llamar al proveedor")
        void testGetExchangeRate_AbreCircuitoYDejaDeLlamarAlProveedor() {
            ExchangeRateApiAdapter adapter = crearAdaptador(1);
            when(client.getLatestRates(API_KEY, "USD")).thenThrow(error503());

            provocarFallos(adapter, 4);

            assertThat(circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
            assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN))
                    .isInstanceOf(ExchangeRateTemporarilyUnavailableException.class)
                    .hasMessageContaining("no está disponible temporalmente");
            verify(client, times(4)).getLatestRates(API_KEY, "USD");
        }

        @Test
        @DisplayName("Los reintentos fallidos cuentan para abrir el circuito")
        void testGetExchangeRate_ReintentosFallidosAbrenElCircuito() {
            ExchangeRateApiAdapter adapter = crearAdaptador(2);
            when(client.getLatestRates(API_KEY, "USD")).thenThrow(error503());

            provocarFallos(adapter, 2);

            assertThat(circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
            verify(client, times(4)).getLatestRates(API_KEY, "USD");
        }

        @Test
        @DisplayName("Los errores no transitorios no abren el circuito")
        void testGetExchangeRate_ErroresNoTransitoriosNoAbrenElCircuito() {
            ExchangeRateApiAdapter adapter = crearAdaptador(1);
            when(client.getLatestRates(API_KEY, "USD")).thenThrow(error403());

            provocarFallos(adapter, 6);

            assertThat(circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
            verify(client, times(6)).getLatestRates(API_KEY, "USD");
        }

        @Test
        @DisplayName("El circuito pasa a semiabierto tras el tiempo de espera")
        void testGetExchangeRate_CircuitoPasaASemiabiertoTrasLaEspera() throws InterruptedException {
            ExchangeRateApiAdapter adapter = crearAdaptador(1);
            when(client.getLatestRates(API_KEY, "USD"))
                    .thenThrow(error503(), error503(), error503(), error503())
                    .thenReturn(RESPUESTA_EXITOSA);
            provocarFallos(adapter, 4);

            esperarFinDelCircuitoAbierto();

            assertThat(adapter.getExchangeRate(USD, PEN).rate()).isEqualByComparingTo("3.70");
            assertThat(circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.HALF_OPEN);
        }

        @Test
        @DisplayName("El circuito se cierra cuando el proveedor se recupera")
        void testGetExchangeRate_CircuitoSeCierraTrasLaRecuperacion() throws InterruptedException {
            ExchangeRateApiAdapter adapter = crearAdaptador(1);
            when(client.getLatestRates(API_KEY, "USD"))
                    .thenThrow(error503(), error503(), error503(), error503())
                    .thenReturn(RESPUESTA_EXITOSA);
            provocarFallos(adapter, 4);

            esperarFinDelCircuitoAbierto();
            adapter.getExchangeRate(USD, PEN);
            adapter.getExchangeRate(USD, PEN);

            assertThat(circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
            assertThat(adapter.getExchangeRate(USD, PEN).rate()).isEqualByComparingTo("3.70");
        }

        @Test
        @DisplayName("El circuito vuelve a abrirse si el proveedor sigue fallando en semiabierto")
        void testGetExchangeRate_CircuitoVuelveAAbrirseSiSigueFallando() throws InterruptedException {
            ExchangeRateApiAdapter adapter = crearAdaptador(1);
            when(client.getLatestRates(API_KEY, "USD")).thenThrow(error503());
            provocarFallos(adapter, 4);

            esperarFinDelCircuitoAbierto();
            provocarFallos(adapter, 2);

            assertThat(circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
            assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN))
                    .isInstanceOf(ExchangeRateTemporarilyUnavailableException.class);
        }

        @Test
        @DisplayName("La respuesta con el circuito abierto no expone la API key")
        void testGetExchangeRate_CircuitoAbiertoNoExponeApiKey() {
            ExchangeRateApiAdapter adapter = crearAdaptador(1);
            when(client.getLatestRates(API_KEY, "USD")).thenThrow(error503());
            provocarFallos(adapter, 4);

            assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN))
                    .hasNoCause()
                    .message().doesNotContain(API_KEY);
        }
    }

    private ExchangeRateApiAdapter crearAdaptador(int intentos) {
        ResilienceProperties properties = new ResilienceProperties(
                new ResilienceProperties.RetryProperties(intentos, Duration.ofMillis(1), 1.0),
                new ResilienceProperties.CircuitBreakerProperties(4, 4, 50, ESPERA_CIRCUITO_ABIERTO, 2));
        ResilienceConfig config = new ResilienceConfig();
        circuitBreaker = config.exchangeRateApiCircuitBreaker(properties);
        return new ExchangeRateApiAdapter(client, JsonMapper.builder().build(), API_KEY,
                config.exchangeRateApiRetry(properties), circuitBreaker);
    }

    private static void provocarFallos(ExchangeRateApiAdapter adapter, int cantidad) {
        for (int i = 0; i < cantidad; i++) {
            assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN)).isInstanceOf(RuntimeException.class);
        }
    }

    private static void esperarFinDelCircuitoAbierto() throws InterruptedException {
        Thread.sleep(ESPERA_CIRCUITO_ABIERTO.multipliedBy(2).toMillis());
    }

    private static FeignException error503() {
        return new FeignException.ServiceUnavailable("unavailable", REQUEST, null, Map.of());
    }

    private static FeignException error429() {
        return new FeignException.TooManyRequests("too many requests", REQUEST, null, Map.of());
    }

    private static FeignException error403() {
        return new FeignException.Forbidden("forbidden", REQUEST,
                "{\"result\":\"error\",\"error-type\":\"invalid-key\"}".getBytes(StandardCharsets.UTF_8), Map.of());
    }

    private static RetryableException timeout() {
        return errorReintentable(new SocketTimeoutException("Read timed out"));
    }

    private static RetryableException conexionRechazada() {
        return errorReintentable(new ConnectException("Connection refused"));
    }

    private static RetryableException errorReintentable(Throwable cause) {
        return new RetryableException(-1, cause.getMessage(), Request.HttpMethod.GET, cause, (Long) null, REQUEST);
    }
}
