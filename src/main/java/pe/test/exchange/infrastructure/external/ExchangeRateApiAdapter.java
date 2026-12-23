package pe.test.exchange.infrastructure.external;

import feign.FeignException;
import feign.RetryableException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.retry.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import pe.test.exchange.domain.exception.ExchangeRateTemporarilyUnavailableException;
import pe.test.exchange.domain.exception.ExchangeRateTimeoutException;
import pe.test.exchange.domain.exception.ExchangeRateUnavailableException;
import pe.test.exchange.domain.exception.InvalidCurrencyException;
import pe.test.exchange.domain.model.CurrencyCode;
import pe.test.exchange.domain.model.ExchangeRate;
import pe.test.exchange.domain.service.ExchangeRateProvider;
import pe.test.exchange.infrastructure.external.dto.ExchangeRateApiResponse;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import java.util.function.Supplier;

@Component
public class ExchangeRateApiAdapter implements ExchangeRateProvider {

    private static final Logger log = LoggerFactory.getLogger(ExchangeRateApiAdapter.class);

    private static final String SUCCESS_RESULT = "success";
    private static final String UNSUPPORTED_CODE_ERROR = "unsupported-code";
    private static final String UNAVAILABLE_MESSAGE = "No fue posible obtener el tipo de cambio del proveedor";
    private static final String CIRCUIT_OPEN_MESSAGE =
            "El proveedor de tipo de cambio no está disponible temporalmente, intente nuevamente en unos segundos";

    private final ExchangeRateApiClient client;
    private final JsonMapper jsonMapper;
    private final String apiKey;
    private final Retry retry;
    private final CircuitBreaker circuitBreaker;

    public ExchangeRateApiAdapter(ExchangeRateApiClient client,
                                  JsonMapper jsonMapper,
                                  @Value("${exchange-rate.api.key}") String apiKey,
                                  Retry exchangeRateApiRetry,
                                  CircuitBreaker exchangeRateApiCircuitBreaker) {
        this.client = client;
        this.jsonMapper = jsonMapper;
        this.apiKey = apiKey;
        this.retry = exchangeRateApiRetry;
        this.circuitBreaker = exchangeRateApiCircuitBreaker;
    }

    @Override
    public ExchangeRate getExchangeRate(CurrencyCode source, CurrencyCode target) {
        ExchangeRateApiResponse response = fetchLatestRates(source);
        BigDecimal rate = extractRate(response, source, target);
        return new ExchangeRate(source, target, rate);
    }

    private ExchangeRateApiResponse fetchLatestRates(CurrencyCode source) {
        Supplier<ExchangeRateApiResponse> call = () -> client.getLatestRates(apiKey, source.value());
        Supplier<ExchangeRateApiResponse> resilientCall =
                Retry.decorateSupplier(retry, CircuitBreaker.decorateSupplier(circuitBreaker, call));
        try {
            return resilientCall.get();
        } catch (CallNotPermittedException e) {
            log.warn("Circuito abierto: se omite la consulta al proveedor para la moneda {}", source.value());
            throw new ExchangeRateTemporarilyUnavailableException(CIRCUIT_OPEN_MESSAGE);
        } catch (RetryableException e) {
            throw translateConnectionError(e, source);
        } catch (FeignException e) {
            String errorType = readErrorType(e);
            log.error("El proveedor respondió HTTP {} (error-type={}) para la moneda {}",
                    e.status(), errorType, source.value());
            throw translateProviderError(errorType, source);
        }
    }

    private RuntimeException translateConnectionError(RetryableException e, CurrencyCode source) {
        Throwable cause = e.getCause();
        if (cause instanceof SocketTimeoutException) {
            log.warn("Timeout al consultar el tipo de cambio para la moneda {}", source.value());
            return new ExchangeRateTimeoutException("El proveedor de tipo de cambio no respondió a tiempo");
        }
        log.error("No se pudo conectar con el proveedor de tipo de cambio para la moneda {} ({})",
                source.value(), cause == null ? "sin causa" : cause.getClass().getSimpleName());
        return new ExchangeRateUnavailableException(UNAVAILABLE_MESSAGE);
    }

    private BigDecimal extractRate(ExchangeRateApiResponse response, CurrencyCode source, CurrencyCode target) {
        if (response == null) {
            throw invalidResponse("respuesta vacía", source);
        }
        if (!SUCCESS_RESULT.equals(response.result())) {
            log.error("El proveedor devolvió result={} (error-type={}) para la moneda {}",
                    response.result(), response.errorType(), source.value());
            throw translateProviderError(response.errorType(), source);
        }
        if (!source.value().equals(response.baseCode()) || response.conversionRates() == null) {
            throw invalidResponse("base o tasas inconsistentes", source);
        }
        BigDecimal rate = response.conversionRates().get(target.value());
        if (rate == null) {
            throw new InvalidCurrencyException("Moneda no soportada por el proveedor: " + target.value());
        }
        if (rate.signum() <= 0) {
            throw invalidResponse("tasa no positiva para " + target.value(), source);
        }
        return rate;
    }

    private RuntimeException translateProviderError(String errorType, CurrencyCode source) {
        if (UNSUPPORTED_CODE_ERROR.equals(errorType)) {
            return new InvalidCurrencyException("Moneda no soportada por el proveedor: " + source.value());
        }
        return new ExchangeRateUnavailableException(UNAVAILABLE_MESSAGE);
    }

    private ExchangeRateUnavailableException invalidResponse(String reason, CurrencyCode source) {
        log.error("Respuesta inválida del proveedor para la moneda {}: {}", source.value(), reason);
        return new ExchangeRateUnavailableException(UNAVAILABLE_MESSAGE);
    }

    private String readErrorType(FeignException e) {
        String body = e.contentUTF8();
        if (body == null || body.isBlank()) {
            return null;
        }
        try {
            return jsonMapper.readValue(body, ExchangeRateApiResponse.class).errorType();
        } catch (JacksonException parseError) {
            return null;
        }
    }
}
