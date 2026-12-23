package pe.test.exchange.domain.model;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

public final class Conversion {

    private final UUID id;
    private final Money sourceAmount;
    private final ExchangeRate exchangeRate;
    private final Money convertedAmount;
    private final Instant operationDate;

    private Conversion(UUID id, Money sourceAmount, ExchangeRate exchangeRate,
                       Money convertedAmount, Instant operationDate) {
        this.id = Objects.requireNonNull(id, "id");
        this.sourceAmount = Objects.requireNonNull(sourceAmount, "sourceAmount");
        this.exchangeRate = Objects.requireNonNull(exchangeRate, "exchangeRate");
        this.convertedAmount = Objects.requireNonNull(convertedAmount, "convertedAmount");
        this.operationDate = Objects.requireNonNull(operationDate, "operationDate");
        if (!sourceAmount.currency().isSameAs(exchangeRate.source())
                || !convertedAmount.currency().isSameAs(exchangeRate.target())) {
            throw new IllegalArgumentException("Las monedas de la conversión no coinciden con el tipo de cambio");
        }
    }

    public static Conversion create(Money sourceAmount, ExchangeRate exchangeRate, Clock clock) {
        Money convertedAmount = exchangeRate.convert(sourceAmount);
        Instant operationDate = clock.instant().truncatedTo(ChronoUnit.MICROS);
        return new Conversion(UUID.randomUUID(), sourceAmount, exchangeRate, convertedAmount, operationDate);
    }

    public static Conversion restore(UUID id, Money sourceAmount, ExchangeRate exchangeRate,
                                     Money convertedAmount, Instant operationDate) {
        return new Conversion(id, sourceAmount, exchangeRate, convertedAmount, operationDate);
    }

    public UUID getId() {
        return id;
    }

    public Money getSourceAmount() {
        return sourceAmount;
    }

    public ExchangeRate getExchangeRate() {
        return exchangeRate;
    }

    public Money getConvertedAmount() {
        return convertedAmount;
    }

    public Instant getOperationDate() {
        return operationDate;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || (other instanceof Conversion conversion && id.equals(conversion.id));
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }
}
