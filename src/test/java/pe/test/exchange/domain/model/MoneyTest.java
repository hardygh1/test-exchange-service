package pe.test.exchange.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import pe.test.exchange.domain.exception.InvalidAmountException;
import pe.test.exchange.domain.exception.InvalidCurrencyException;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Money: monto asociado a una moneda")
class MoneyTest {

    private static final CurrencyCode USD = new CurrencyCode("USD");
    private static final CurrencyCode JPY = new CurrencyCode("JPY");
    private static final CurrencyCode KWD = new CurrencyCode("KWD");

    @Test
    @DisplayName("Normaliza la escala a los decimales de la moneda")
    void testConstructor_NormalizaEscalaALosDecimalesDeLaMoneda() {
        assertThat(new Money(new BigDecimal("100"), USD).amount()).isEqualByComparingTo("100").hasScaleOf(2);
        assertThat(new Money(new BigDecimal("100.00"), JPY).amount()).hasScaleOf(0);
    }

    @Test
    @DisplayName("Montos iguales con distinta escala son iguales")
    void testEquals_MontosConDistintaEscalaSonIguales() {
        assertThat(new Money(new BigDecimal("100"), USD)).isEqualTo(new Money(new BigDecimal("100.00"), USD));
    }

    @Test
    @DisplayName("Acepta ceros a la derecha aunque superen los decimales de la moneda")
    void testConstructor_AceptaCerosALaDerecha() {
        assertThat(new Money(new BigDecimal("100.500"), USD).amount()).isEqualTo(new BigDecimal("100.50"));
    }

    @Test
    @DisplayName("Acepta tres decimales en monedas que los admiten (KWD)")
    void testConstructor_AceptaTresDecimalesEnKwd() {
        assertThat(new Money(new BigDecimal("1.125"), KWD).amount()).isEqualTo(new BigDecimal("1.125"));
    }

    @Test
    @DisplayName("Rechaza un monto nulo")
    void testConstructor_RechazaMontoNulo() {
        assertThatThrownBy(() -> new Money(null, USD))
                .isInstanceOf(InvalidAmountException.class)
                .hasMessage("El monto es obligatorio");
    }

    @ParameterizedTest(name = "rechaza {0}")
    @DisplayName("Rechaza montos cero o negativos")
    @ValueSource(strings = {"0", "0.00", "-1", "-0.01"})
    void testConstructor_RechazaMontoCeroONegativo(String amount) {
        assertThatThrownBy(() -> new Money(new BigDecimal(amount), USD))
                .isInstanceOf(InvalidAmountException.class)
                .hasMessage("El monto debe ser mayor que cero");
    }

    @Test
    @DisplayName("Rechaza más decimales de los que admite la moneda, sin redondear")
    void testConstructor_RechazaExcesoDeDecimales() {
        assertThatThrownBy(() -> new Money(new BigDecimal("100.123"), USD))
                .isInstanceOf(InvalidAmountException.class)
                .hasMessageContaining("2 decimales");
        assertThatThrownBy(() -> new Money(new BigDecimal("100.5"), JPY))
                .isInstanceOf(InvalidAmountException.class)
                .hasMessageContaining("0 decimales");
    }

    @Test
    @DisplayName("Rechaza una moneda nula")
    void testConstructor_RechazaMonedaNula() {
        assertThatThrownBy(() -> new Money(BigDecimal.TEN, null))
                .isInstanceOf(InvalidCurrencyException.class);
    }
}
