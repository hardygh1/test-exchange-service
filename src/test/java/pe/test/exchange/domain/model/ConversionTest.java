package pe.test.exchange.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Conversion: entidad de dominio de la operación")
class ConversionTest {

    private static final CurrencyCode USD = new CurrencyCode("USD");
    private static final CurrencyCode PEN = new CurrencyCode("PEN");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-23T15:30:00.123456789Z"), ZoneOffset.UTC);
    private static final ExchangeRate USD_PEN = new ExchangeRate(USD, PEN, new BigDecimal("3.70"));

    @Test
    @DisplayName("Crea la conversión con el monto calculado y la fecha truncada a microsegundos")
    void testCreate_CalculaMontoYFechaDeOperacion() {
        Conversion conversion = Conversion.create(new Money(new BigDecimal("100"), USD), USD_PEN, CLOCK);

        assertThat(conversion.getId()).isNotNull();
        assertThat(conversion.getConvertedAmount()).isEqualTo(new Money(new BigDecimal("370.00"), PEN));
        assertThat(conversion.getExchangeRate()).isEqualTo(USD_PEN);
        assertThat(conversion.getOperationDate()).isEqualTo(Instant.parse("2026-12-23T15:30:00.123456Z"));
    }

    @Test
    @DisplayName("La igualdad se basa en la identidad (id)")
    void testEquals_ComparaPorIdentidad() {
        Money amount = new Money(new BigDecimal("100"), USD);
        Conversion first = Conversion.create(amount, USD_PEN, CLOCK);
        Conversion second = Conversion.create(amount, USD_PEN, CLOCK);
        Conversion restored = Conversion.restore(first.getId(), first.getSourceAmount(), USD_PEN,
                first.getConvertedAmount(), first.getOperationDate());

        assertThat(first).isNotEqualTo(second).isEqualTo(restored).hasSameHashCodeAs(restored);
    }

    @Test
    @DisplayName("Rechaza restaurar con un monto convertido en moneda distinta al destino")
    void testRestore_RechazaMontoConvertidoEnMonedaIncorrecta() {
        Conversion conversion = Conversion.create(new Money(new BigDecimal("100"), USD), USD_PEN, CLOCK);

        assertThatThrownBy(() -> Conversion.restore(conversion.getId(), conversion.getSourceAmount(), USD_PEN,
                new Money(BigDecimal.TEN, USD), conversion.getOperationDate()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Rechaza restaurar con un monto origen en moneda distinta al origen del tipo de cambio")
    void testRestore_RechazaMontoOrigenEnMonedaIncorrecta() {
        Conversion conversion = Conversion.create(new Money(new BigDecimal("100"), USD), USD_PEN, CLOCK);

        assertThatThrownBy(() -> Conversion.restore(conversion.getId(), new Money(BigDecimal.TEN, PEN), USD_PEN,
                conversion.getConvertedAmount(), conversion.getOperationDate()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Rechaza restaurar con datos obligatorios nulos")
    void testRestore_RechazaCamposNulos() {
        Conversion conversion = Conversion.create(new Money(new BigDecimal("100"), USD), USD_PEN, CLOCK);

        assertThatThrownBy(() -> Conversion.restore(null, conversion.getSourceAmount(), USD_PEN,
                conversion.getConvertedAmount(), conversion.getOperationDate()))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> Conversion.restore(conversion.getId(), conversion.getSourceAmount(), USD_PEN,
                conversion.getConvertedAmount(), null))
                .isInstanceOf(NullPointerException.class);
    }
}
