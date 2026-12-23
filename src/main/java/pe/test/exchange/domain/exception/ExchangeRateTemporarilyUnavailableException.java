package pe.test.exchange.domain.exception;

public class ExchangeRateTemporarilyUnavailableException extends RuntimeException {

    public ExchangeRateTemporarilyUnavailableException(String message) {
        super(message);
    }
}
