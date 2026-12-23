package pe.test.exchange.domain.model;

import pe.test.exchange.domain.exception.InvalidAmountException;
import pe.test.exchange.domain.exception.InvalidCurrencyException;

import java.math.BigDecimal;
import java.math.RoundingMode;

public record ExchangeRate(CurrencyCode source, CurrencyCode target, BigDecimal rate) {

    public static final int RATE_SCALE = 10;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_EVEN;

    public ExchangeRate {
        if (source == null || target == null) {
            throw new InvalidCurrencyException("Las monedas origen y destino son obligatorias");
        }
        if (rate == null || rate.signum() <= 0) {
            throw new IllegalArgumentException("El tipo de cambio debe ser mayor que cero");
        }
        if (source.isSameAs(target) && rate.compareTo(BigDecimal.ONE) != 0) {
            throw new IllegalArgumentException("El tipo de cambio entre la misma moneda debe ser 1");
        }
        if (rate.scale() > RATE_SCALE) {
            rate = rate.setScale(RATE_SCALE, ROUNDING);
        }
    }

    public static ExchangeRate identity(CurrencyCode currency) {
        return new ExchangeRate(currency, currency, BigDecimal.ONE);
    }

    public Money convert(Money money) {
        if (!money.currency().isSameAs(source)) {
            throw new IllegalArgumentException("La moneda del monto no coincide con la moneda origen del tipo de cambio");
        }
        BigDecimal converted = money.amount().multiply(rate).setScale(target.fractionDigits(), ROUNDING);
        if (converted.signum() == 0) {
            throw new InvalidAmountException("El monto es demasiado pequeño para convertirse a " + target.value());
        }
        return new Money(converted, target);
    }
}
