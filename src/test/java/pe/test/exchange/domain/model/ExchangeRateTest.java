package pe.test.exchange.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import pe.test.exchange.domain.exception.InvalidAmountException;
import pe.test.exchange.domain.exception.InvalidCurrencyException;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("ExchangeRate: tipo de cambio y regla de conversión")
class ExchangeRateTest {

    private static final CurrencyCode USD = new CurrencyCode("USD");
    private static final CurrencyCode PEN = new CurrencyCode("PEN");

    @ParameterizedTest(name = "{0} {1} a {3} con tasa {2} = {4}")
    @DisplayName("Convierte y redondea a los decimales de la moneda destino")
    @CsvSource({
            "100,    USD, 3.70,    PEN, 370.00",
            "370,    PEN, 0.2703,  USD, 100.01",
            "100,    EUR, 1.0845,  USD, 108.45",
            "100,    USD, 156.785, JPY, 15678",
            "0.125,  KWD, 3.25,    USD, 0.41"
    })
    void testConvert_RedondeaALosDecimalesDeLaMonedaDestino(String amount, String from, String rate, String to, String expected) {
        CurrencyCode source = new CurrencyCode(from);
        CurrencyCode target = new CurrencyCode(to);

        Money result = new ExchangeRate(source, target, new BigDecimal(rate)).convert(new Money(new BigDecimal(amount), source));

        assertThat(result.currency()).isEqualTo(target);
        assertThat(result.amount()).isEqualTo(new BigDecimal(expected));
    }

    @Test
    @DisplayName("Usa redondeo bancario (HALF_EVEN) en los empates")
    void testConvert_UsaRedondeoBancarioEnEmpates() {
        CurrencyCode jpy = new CurrencyCode("JPY");
        ExchangeRate rate = new ExchangeRate(USD, jpy, new BigDecimal("1.5"));

        assertThat(rate.convert(new Money(new BigDecimal("1"), USD)).amount()).isEqualTo(new BigDecimal("2"));
        assertThat(rate.convert(new Money(new BigDecimal("5"), USD)).amount()).isEqualTo(new BigDecimal("8"));
        assertThat(rate.convert(new Money(new BigDecimal("3"), USD)).amount()).isEqualTo(new BigDecimal("4"));
    }

    @Test
    @DisplayName("La tasa identidad conserva el monto")
    void testIdentity_ConservaElMonto() {
        Money result = ExchangeRate.identity(USD).convert(new Money(new BigDecimal("100"), USD));

        assertThat(result).isEqualTo(new Money(new BigDecimal("100.00"), USD));
    }

    @Test
    @DisplayName("Acepta tasa 1 con cualquier escala para la misma moneda")
    void testConstructor_AceptaTasaUnoParaMismaMoneda() {
        assertThat(new ExchangeRate(USD, USD, new BigDecimal("1.0000")).rate()).isEqualByComparingTo(BigDecimal.ONE);
    }

    @Test
    @DisplayName("Redondea tasas con más de 10 decimales")
    void testConstructor_RedondeaTasasConMasDeDiezDecimales() {
        ExchangeRate rate = new ExchangeRate(USD, PEN, new BigDecimal("3.123456789012345"));

        assertThat(rate.rate()).isEqualTo(new BigDecimal("3.1234567890"));
    }

    @Test
    @DisplayName("Conserva la tasa del proveedor cuando cabe en la escala")
    void testConstructor_ConservaTasaDelProveedor() {
        assertThat(new ExchangeRate(USD, PEN, new BigDecimal("3.7012")).rate()).isEqualTo(new BigDecimal("3.7012"));
    }

    @Test
    @DisplayName("Rechaza una conversión cuyo resultado redondea a cero")
    void testConvert_RechazaResultadoRedondeadoACero() {
        CurrencyCode idr = new CurrencyCode("IDR");
        ExchangeRate rate = new ExchangeRate(idr, USD, new BigDecimal("0.0000613"));

        assertThatThrownBy(() -> rate.convert(new Money(BigDecimal.ONE, idr)))
                .isInstanceOf(InvalidAmountException.class)
                .hasMessageContaining("demasiado pequeño");
    }

    @Test
    @DisplayName("Rechaza una tasa nula, cero o negativa")
    void testConstructor_RechazaTasaNoPositiva() {
        assertThatThrownBy(() -> new ExchangeRate(USD, PEN, BigDecimal.ZERO)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ExchangeRate(USD, PEN, new BigDecimal("-3.70"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ExchangeRate(USD, PEN, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Rechaza monedas origen o destino nulas")
    void testConstructor_RechazaMonedasNulas() {
        assertThatThrownBy(() -> new ExchangeRate(null, PEN, BigDecimal.ONE)).isInstanceOf(InvalidCurrencyException.class);
        assertThatThrownBy(() -> new ExchangeRate(USD, null, BigDecimal.ONE)).isInstanceOf(InvalidCurrencyException.class);
    }

    @Test
    @DisplayName("Rechaza una tasa distinta de 1 entre la misma moneda")
    void testConstructor_RechazaTasaDistintaDeUnoParaMismaMoneda() {
        assertThatThrownBy(() -> new ExchangeRate(USD, USD, new BigDecimal("3.70")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Rechaza convertir un monto en una moneda distinta a la de origen")
    void testConvert_RechazaMontoEnMonedaDistintaAlOrigen() {
        ExchangeRate rate = new ExchangeRate(USD, PEN, new BigDecimal("3.70"));

        assertThatThrownBy(() -> rate.convert(new Money(BigDecimal.TEN, PEN)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
