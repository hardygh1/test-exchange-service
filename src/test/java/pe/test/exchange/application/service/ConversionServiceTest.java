package pe.test.exchange.application.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pe.test.exchange.application.dto.ConversionRequest;
import pe.test.exchange.application.dto.ConversionResponse;
import pe.test.exchange.domain.exception.ExchangeRateTimeoutException;
import pe.test.exchange.domain.exception.ExchangeRateUnavailableException;
import pe.test.exchange.domain.exception.InvalidAmountException;
import pe.test.exchange.domain.exception.InvalidCurrencyException;
import pe.test.exchange.domain.model.Conversion;
import pe.test.exchange.domain.model.CurrencyCode;
import pe.test.exchange.domain.model.ExchangeRate;
import pe.test.exchange.domain.repository.ConversionRepository;
import pe.test.exchange.domain.service.ExchangeRateProvider;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("ConversionService: caso de uso de conversión")
class ConversionServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-23T15:30:00Z");

    @Mock
    private ExchangeRateProvider exchangeRateProvider;

    @Mock
    private ConversionRepository conversionRepository;

    private ConversionService conversionService;

    @BeforeEach
    void configurar() {
        conversionService = new ConversionService(exchangeRateProvider, conversionRepository,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("Convierte USD a PEN y registra la operación con la fecha actual")
    void testConvert_UsdAPenRegistraLaOperacion() {
        dadaLaTasa("USD", "PEN", "3.70");
        alGuardarDevolverLaConversion();

        ConversionResponse response = conversionService.convert(new ConversionRequest(new BigDecimal("100"), "USD", "PEN"));

        assertThat(response).isEqualTo(new ConversionResponse(new BigDecimal("100.00"), new BigDecimal("370.00"),
                "USD", "PEN", new BigDecimal("3.70")));
        ArgumentCaptor<Conversion> saved = ArgumentCaptor.forClass(Conversion.class);
        verify(conversionRepository).save(saved.capture());
        assertThat(saved.getValue().getOperationDate()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("Convierte PEN a USD")
    void testConvert_PenAUsd() {
        dadaLaTasa("PEN", "USD", "0.2703");
        alGuardarDevolverLaConversion();

        ConversionResponse response = conversionService.convert(new ConversionRequest(new BigDecimal("370"), "PEN", "USD"));

        assertThat(response.montoConvertido()).isEqualTo(new BigDecimal("100.01"));
        assertThat(response.tipoCambio()).isEqualTo(new BigDecimal("0.2703"));
    }

    @Test
    @DisplayName("Convierte entre otras monedas (EUR a JPY, sin decimales)")
    void testConvert_EntreOtrasMonedas() {
        dadaLaTasa("EUR", "JPY", "162.4");
        alGuardarDevolverLaConversion();

        ConversionResponse response = conversionService.convert(new ConversionRequest(new BigDecimal("10.50"), "EUR", "JPY"));

        assertThat(response.montoConvertido()).isEqualTo(new BigDecimal("1705"));
        assertThat(response.monedaDestino()).isEqualTo("JPY");
    }

    @Test
    @DisplayName("Misma moneda usa tasa 1 sin consultar al proveedor")
    void testConvert_MismaMonedaNoConsultaAlProveedor() {
        alGuardarDevolverLaConversion();

        ConversionResponse response = conversionService.convert(new ConversionRequest(new BigDecimal("100"), "USD", "USD"));

        assertThat(response.montoConvertido()).isEqualTo(new BigDecimal("100.00"));
        assertThat(response.tipoCambio()).isEqualByComparingTo(BigDecimal.ONE);
        verifyNoInteractions(exchangeRateProvider);
        verify(conversionRepository).save(any());
    }

    @Test
    @DisplayName("Moneda inválida falla antes de consultar al proveedor")
    void testConvert_MonedaInvalidaNoConsultaAlProveedor() {
        assertThatThrownBy(() -> conversionService.convert(new ConversionRequest(BigDecimal.TEN, "XYZ", "PEN")))
                .isInstanceOf(InvalidCurrencyException.class);

        verifyNoInteractions(exchangeRateProvider, conversionRepository);
    }

    @Test
    @DisplayName("Monto inválido falla antes de consultar al proveedor")
    void testConvert_MontoInvalidoNoConsultaAlProveedor() {
        assertThatThrownBy(() -> conversionService.convert(new ConversionRequest(new BigDecimal("-5"), "USD", "PEN")))
                .isInstanceOf(InvalidAmountException.class);

        verifyNoInteractions(exchangeRateProvider, conversionRepository);
    }

    @Test
    @DisplayName("Monto con más decimales que la moneda origen falla sin consultar al proveedor")
    void testConvert_ExcesoDeDecimalesNoConsultaAlProveedor() {
        assertThatThrownBy(() -> conversionService.convert(new ConversionRequest(new BigDecimal("10.5"), "JPY", "USD")))
                .isInstanceOf(InvalidAmountException.class);

        verifyNoInteractions(exchangeRateProvider, conversionRepository);
    }

    @Test
    @DisplayName("Resultado demasiado pequeño no se registra")
    void testConvert_ResultadoMuyPequenoNoSeRegistra() {
        dadaLaTasa("IDR", "USD", "0.0000613");

        assertThatThrownBy(() -> conversionService.convert(new ConversionRequest(BigDecimal.ONE, "IDR", "USD")))
                .isInstanceOf(InvalidAmountException.class);

        verify(conversionRepository, never()).save(any());
    }

    @Test
    @DisplayName("Moneda no soportada por el proveedor no se registra")
    void testConvert_MonedaNoSoportadaNoSeRegistra() {
        when(exchangeRateProvider.getExchangeRate(any(), any()))
                .thenThrow(new InvalidCurrencyException("Moneda no soportada por el proveedor: PEN"));

        assertThatThrownBy(() -> conversionService.convert(new ConversionRequest(BigDecimal.TEN, "USD", "PEN")))
                .isInstanceOf(InvalidCurrencyException.class);

        verify(conversionRepository, never()).save(any());
    }

    @Test
    @DisplayName("Falla del proveedor no se registra")
    void testConvert_FallaDelProveedorNoSeRegistra() {
        when(exchangeRateProvider.getExchangeRate(any(), any()))
                .thenThrow(new ExchangeRateUnavailableException("No disponible"));

        assertThatThrownBy(() -> conversionService.convert(new ConversionRequest(BigDecimal.TEN, "USD", "PEN")))
                .isInstanceOf(ExchangeRateUnavailableException.class);

        verify(conversionRepository, never()).save(any());
    }

    @Test
    @DisplayName("Timeout del proveedor no se registra")
    void testConvert_TimeoutDelProveedorNoSeRegistra() {
        when(exchangeRateProvider.getExchangeRate(any(), any()))
                .thenThrow(new ExchangeRateTimeoutException("Timeout"));

        assertThatThrownBy(() -> conversionService.convert(new ConversionRequest(BigDecimal.TEN, "USD", "PEN")))
                .isInstanceOf(ExchangeRateTimeoutException.class);

        verify(conversionRepository, never()).save(any());
    }

    private void dadaLaTasa(String from, String to, String rate) {
        CurrencyCode source = new CurrencyCode(from);
        CurrencyCode target = new CurrencyCode(to);
        when(exchangeRateProvider.getExchangeRate(source, target))
                .thenReturn(new ExchangeRate(source, target, new BigDecimal(rate)));
    }

    private void alGuardarDevolverLaConversion() {
        when(conversionRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }
}
