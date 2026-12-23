package pe.test.exchange.domain.exception;

public class ExchangeRateTimeoutException extends RuntimeException {

    public ExchangeRateTimeoutException(String message) {
        super(message);
    }
}
