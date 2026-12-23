package pe.test.exchange.domain.model;

import pe.test.exchange.domain.exception.InvalidCurrencyException;

import java.util.Currency;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public record CurrencyCode(String value) {

    private static final Pattern ISO_FORMAT = Pattern.compile("[A-Z]{3}");

    private static final Set<String> SUPPORTED_CODES = Currency.getAvailableCurrencies().stream()
            .filter(currency -> currency.getDefaultFractionDigits() >= 0)
            .map(Currency::getCurrencyCode)
            .collect(Collectors.toUnmodifiableSet());

    public CurrencyCode {
        if (value == null || !ISO_FORMAT.matcher(value).matches()) {
            throw new InvalidCurrencyException("El código de moneda debe tener 3 letras mayúsculas (ISO 4217)");
        }
        if (!SUPPORTED_CODES.contains(value)) {
            throw new InvalidCurrencyException("Moneda no soportada para conversión: " + value);
        }
    }

    public int fractionDigits() {
        return Currency.getInstance(value).getDefaultFractionDigits();
    }

    public boolean isSameAs(CurrencyCode other) {
        return equals(other);
    }
}
