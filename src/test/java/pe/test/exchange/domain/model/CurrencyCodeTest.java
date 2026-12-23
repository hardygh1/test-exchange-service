package pe.test.exchange.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import pe.test.exchange.domain.exception.InvalidCurrencyException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("CurrencyCode: código de moneda ISO 4217")
class CurrencyCodeTest {

    @ParameterizedTest(name = "acepta {0}")
    @DisplayName("Acepta códigos ISO 4217 válidos")
    @ValueSource(strings = {"USD", "PEN", "EUR", "JPY"})
    void testConstructor_AceptaCodigosIso(String code) {
        assertThat(new CurrencyCode(code).value()).isEqualTo(code);
    }

    @ParameterizedTest(name = "rechaza \"{0}\"")
    @DisplayName("Rechaza códigos con formato inválido")
    @NullAndEmptySource
    @ValueSource(strings = {"usd", "US", "USDD", "U$D", " USD", "US1"})
    void testConstructor_RechazaFormatoInvalido(String code) {
        assertThatThrownBy(() -> new CurrencyCode(code))
                .isInstanceOf(InvalidCurrencyException.class)
                .hasMessageContaining("3 letras mayúsculas");
    }

    @ParameterizedTest(name = "rechaza {0}")
    @DisplayName("Rechaza monedas inexistentes o no monetarias (oro, código de prueba)")
    @ValueSource(strings = {"XYZ", "XAU", "XXX"})
    void testConstructor_RechazaMonedasInexistentesONoMonetarias(String code) {
        assertThatThrownBy(() -> new CurrencyCode(code))
                .isInstanceOf(InvalidCurrencyException.class)
                .hasMessage("Moneda no soportada para conversión: " + code);
    }

    @Test
    @DisplayName("Expone los decimales oficiales de cada moneda")
    void testFractionDigits_DevuelveDecimalesDeLaMoneda() {
        assertThat(new CurrencyCode("PEN").fractionDigits()).isEqualTo(2);
        assertThat(new CurrencyCode("JPY").fractionDigits()).isZero();
        assertThat(new CurrencyCode("KWD").fractionDigits()).isEqualTo(3);
    }

    @Test
    @DisplayName("Compara monedas por su valor")
    void testIsSameAs_ComparaPorValor() {
        assertThat(new CurrencyCode("USD").isSameAs(new CurrencyCode("USD"))).isTrue();
        assertThat(new CurrencyCode("USD").isSameAs(new CurrencyCode("PEN"))).isFalse();
    }
}
