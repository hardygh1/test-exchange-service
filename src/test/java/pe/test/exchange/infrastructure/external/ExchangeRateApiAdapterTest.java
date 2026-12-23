package pe.test.exchange.infrastructure.external;

import feign.FeignException;
import feign.Request;
import feign.RetryableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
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
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("ExchangeRateApiAdapter: integración con exchangerate-api.com")
class ExchangeRateApiAdapterTest {

    private static final String API_KEY = "test-api-key";
    private static final CurrencyCode USD = new CurrencyCode("USD");
    private static final CurrencyCode PEN = new CurrencyCode("PEN");
    private static final Request REQUEST = Request.create(Request.HttpMethod.GET,
            "https://example.test/v6/key/latest/USD", Map.of(), null, StandardCharsets.UTF_8, null);

    @Mock
    private ExchangeRateApiClient client;

    private ExchangeRateApiAdapter adapter;

    @BeforeEach
    void configurar() {
        ResilienceProperties properties = new ResilienceProperties(
                new ResilienceProperties.RetryProperties(3, Duration.ofMillis(1), 1.0),
                new ResilienceProperties.CircuitBreakerProperties(10, 10, 50, Duration.ofSeconds(30), 2));
        ResilienceConfig config = new ResilienceConfig();
        adapter = new ExchangeRateApiAdapter(client, JsonMapper.builder().build(), API_KEY,
                config.exchangeRateApiRetry(properties), config.exchangeRateApiCircuitBreaker(properties));
    }

    @Test
    @DisplayName("Devuelve la tasa de la moneda destino")
    void testGetExchangeRate_DevuelveTasaDeLaMonedaDestino() {
        dadaLaRespuesta(new ExchangeRateApiResponse("success", "USD", Map.of("PEN", new BigDecimal("3.7012")), null));

        ExchangeRate rate = adapter.getExchangeRate(USD, PEN);

        assertThat(rate).isEqualTo(new ExchangeRate(USD, PEN, new BigDecimal("3.7012")));
    }

    @Test
    @DisplayName("Moneda destino ausente en las tasas se trata como moneda no soportada")
    void testGetExchangeRate_MonedaDestinoAusenteEsNoSoportada() {
        dadaLaRespuesta(new ExchangeRateApiResponse("success", "USD", Map.of("EUR", BigDecimal.ONE), null));

        assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN))
                .isInstanceOf(InvalidCurrencyException.class)
                .hasMessage("Moneda no soportada por el proveedor: PEN");
    }

    @Test
    @DisplayName("Error HTTP con error-type unsupported-code se trata como moneda no soportada")
    void testGetExchangeRate_ErrorHttpUnsupportedCodeEsNoSoportada() {
        when(client.getLatestRates(API_KEY, "USD")).thenThrow(new FeignException.NotFound("not found", REQUEST,
                "{\"result\":\"error\",\"error-type\":\"unsupported-code\"}".getBytes(StandardCharsets.UTF_8), Map.of()));

        assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN))
                .isInstanceOf(InvalidCurrencyException.class)
                .hasMessage("Moneda no soportada por el proveedor: USD");
    }

    @Test
    @DisplayName("Respuesta 200 con result error y unsupported-code se trata como moneda no soportada")
    void testGetExchangeRate_Respuesta200UnsupportedCodeEsNoSoportada() {
        dadaLaRespuesta(new ExchangeRateApiResponse("error", null, null, "unsupported-code"));

        assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN))
                .isInstanceOf(InvalidCurrencyException.class)
                .hasMessage("Moneda no soportada por el proveedor: USD");
    }

    @Test
    @DisplayName("API key inválida (403) se trata como proveedor no disponible")
    void testGetExchangeRate_ApiKeyInvalidaEsProveedorNoDisponible() {
        when(client.getLatestRates(API_KEY, "USD")).thenThrow(new FeignException.Forbidden("forbidden", REQUEST,
                "{\"result\":\"error\",\"error-type\":\"invalid-key\"}".getBytes(StandardCharsets.UTF_8), Map.of()));

        assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN))
                .isInstanceOf(ExchangeRateUnavailableException.class);
    }

    @Test
    @DisplayName("Error 500 con cuerpo no JSON se trata como proveedor no disponible")
    void testGetExchangeRate_Error500SinJsonEsProveedorNoDisponible() {
        when(client.getLatestRates(API_KEY, "USD")).thenThrow(new FeignException.InternalServerError("error", REQUEST,
                "<html>error</html>".getBytes(StandardCharsets.UTF_8), Map.of()));

        assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN))
                .isInstanceOf(ExchangeRateUnavailableException.class);
    }

    @Test
    @DisplayName("Error HTTP sin cuerpo se trata como proveedor no disponible")
    void testGetExchangeRate_ErrorSinCuerpoEsProveedorNoDisponible() {
        when(client.getLatestRates(API_KEY, "USD")).thenThrow(new FeignException.ServiceUnavailable("unavailable",
                REQUEST, null, Map.of()));

        assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN))
                .isInstanceOf(ExchangeRateUnavailableException.class);
    }

    @Test
    @DisplayName("Respuesta 200 con result error (cuota agotada) se trata como proveedor no disponible")
    void testGetExchangeRate_CuotaAgotadaEsProveedorNoDisponible() {
        dadaLaRespuesta(new ExchangeRateApiResponse("error", null, null, "quota-reached"));

        assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN))
                .isInstanceOf(ExchangeRateUnavailableException.class);
    }

    @Test
    @DisplayName("Timeout de lectura se traduce a timeout del proveedor")
    void testGetExchangeRate_TimeoutDeLecturaEsTimeout() {
        when(client.getLatestRates(API_KEY, "USD")).thenThrow(errorReintentable(new SocketTimeoutException("Read timed out")));

        assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN))
                .isInstanceOf(ExchangeRateTimeoutException.class);
    }

    @Test
    @DisplayName("Conexión rechazada se trata como proveedor no disponible")
    void testGetExchangeRate_ConexionRechazadaEsProveedorNoDisponible() {
        when(client.getLatestRates(API_KEY, "USD")).thenThrow(errorReintentable(new ConnectException("Connection refused")));

        assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN))
                .isInstanceOf(ExchangeRateUnavailableException.class);
    }

    @Test
    @DisplayName("Respuesta vacía se trata como proveedor no disponible")
    void testGetExchangeRate_RespuestaVaciaEsProveedorNoDisponible() {
        dadaLaRespuesta(null);

        assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN))
                .isInstanceOf(ExchangeRateUnavailableException.class);
    }

    @Test
    @DisplayName("Respuesta sin tasas se trata como proveedor no disponible")
    void testGetExchangeRate_RespuestaSinTasasEsProveedorNoDisponible() {
        dadaLaRespuesta(new ExchangeRateApiResponse("success", "USD", null, null));

        assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN))
                .isInstanceOf(ExchangeRateUnavailableException.class);
    }

    @Test
    @DisplayName("Moneda base distinta a la solicitada se trata como proveedor no disponible")
    void testGetExchangeRate_MonedaBaseDistintaEsProveedorNoDisponible() {
        dadaLaRespuesta(new ExchangeRateApiResponse("success", "EUR", Map.of("PEN", new BigDecimal("4.0")), null));

        assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN))
                .isInstanceOf(ExchangeRateUnavailableException.class);
    }

    @Test
    @DisplayName("Tasa cero o negativa se trata como proveedor no disponible")
    void testGetExchangeRate_TasaNoPositivaEsProveedorNoDisponible() {
        dadaLaRespuesta(new ExchangeRateApiResponse("success", "USD", Map.of("PEN", BigDecimal.ZERO), null));

        assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN))
                .isInstanceOf(ExchangeRateUnavailableException.class);
    }

    @Test
    @DisplayName("Las excepciones traducidas no exponen la API key ni la causa original")
    void testGetExchangeRate_ErrorDeConexionNoExponeApiKey() {
        when(client.getLatestRates(API_KEY, "USD")).thenThrow(errorReintentable(new ConnectException("refused")));

        assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN))
                .hasNoCause()
                .message().doesNotContain(API_KEY);
    }

    @Test
    @DisplayName("El timeout traducido tampoco expone la API key")
    void testGetExchangeRate_TimeoutNoExponeApiKey() {
        when(client.getLatestRates(API_KEY, "USD")).thenThrow(errorReintentable(new SocketTimeoutException("timeout")));

        assertThatThrownBy(() -> adapter.getExchangeRate(USD, PEN))
                .hasNoCause()
                .message().doesNotContain(API_KEY);
    }

    private void dadaLaRespuesta(ExchangeRateApiResponse response) {
        when(client.getLatestRates(API_KEY, "USD")).thenReturn(response);
    }

    private static RetryableException errorReintentable(Throwable cause) {
        return new RetryableException(-1, cause.getMessage() + " executing GET " + API_KEY,
                Request.HttpMethod.GET, cause, (Long) null, REQUEST);
    }
}
