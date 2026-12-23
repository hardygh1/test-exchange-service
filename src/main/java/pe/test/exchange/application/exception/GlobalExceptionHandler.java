package pe.test.exchange.application.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import pe.test.exchange.application.dto.ErrorResponse;
import pe.test.exchange.domain.exception.ExchangeRateTemporarilyUnavailableException;
import pe.test.exchange.domain.exception.ExchangeRateTimeoutException;
import pe.test.exchange.domain.exception.ExchangeRateUnavailableException;
import pe.test.exchange.domain.exception.InvalidAmountException;
import pe.test.exchange.domain.exception.InvalidCurrencyException;

import java.util.List;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException e) {
        List<String> details = e.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .sorted()
                .toList();
        return build(HttpStatus.BAD_REQUEST, "La solicitud contiene datos inválidos", details);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadableBody(HttpMessageNotReadableException e) {
        return build(HttpStatus.BAD_REQUEST, "El cuerpo de la solicitud no es un JSON válido", List.of());
    }

    @ExceptionHandler({InvalidAmountException.class, InvalidCurrencyException.class})
    public ResponseEntity<ErrorResponse> handleDomainValidation(RuntimeException e) {
        return build(HttpStatus.BAD_REQUEST, e.getMessage(), List.of());
    }

    @ExceptionHandler(ExchangeRateUnavailableException.class)
    public ResponseEntity<ErrorResponse> handleProviderUnavailable(ExchangeRateUnavailableException e) {
        return build(HttpStatus.BAD_GATEWAY, e.getMessage(), List.of());
    }

    @ExceptionHandler(ExchangeRateTemporarilyUnavailableException.class)
    public ResponseEntity<ErrorResponse> handleProviderTemporarilyUnavailable(ExchangeRateTemporarilyUnavailableException e) {
        return build(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage(), List.of());
    }

    @ExceptionHandler(ExchangeRateTimeoutException.class)
    public ResponseEntity<ErrorResponse> handleProviderTimeout(ExchangeRateTimeoutException e) {
        return build(HttpStatus.GATEWAY_TIMEOUT, e.getMessage(), List.of());
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ErrorResponse> handlePersistence(DataAccessException e) {
        log.error("Error al registrar la conversión", e);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "No fue posible registrar la conversión", List.of());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception e) {
        if (e instanceof org.springframework.web.ErrorResponse springError) {
            HttpStatusCode status = springError.getStatusCode();
            return build(status, springError.getBody().getDetail(), List.of());
        }
        log.error("Error inesperado", e);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "Ocurrió un error interno inesperado", List.of());
    }

    private ResponseEntity<ErrorResponse> build(HttpStatusCode status, String message, List<String> details) {
        String reason = status instanceof HttpStatus httpStatus ? httpStatus.getReasonPhrase() : status.toString();
        return ResponseEntity.status(status).body(ErrorResponse.of(status.value(), reason, message, details));
    }
}
