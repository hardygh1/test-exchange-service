package pe.test.exchange.domain.model;

import pe.test.exchange.domain.exception.InvalidAmountException;
import pe.test.exchange.domain.exception.InvalidCurrencyException;

import java.math.BigDecimal;

public record Money(BigDecimal amount, CurrencyCode currency) {

    public Money {
        if (currency == null) {
            throw new InvalidCurrencyException("La moneda es obligatoria");
        }
        if (amount == null) {
            throw new InvalidAmountException("El monto es obligatorio");
        }
        if (amount.signum() <= 0) {
            throw new InvalidAmountException("El monto debe ser mayor que cero");
        }
        int allowedDecimals = currency.fractionDigits();
        if (amount.stripTrailingZeros().scale() > allowedDecimals) {
            throw new InvalidAmountException(
                    "El monto admite como máximo " + allowedDecimals + " decimales para " + currency.value());
        }
        amount = amount.setScale(allowedDecimals);
    }
}
