package pe.test.exchange;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import pe.test.exchange.domain.exception.ExchangeRateTemporarilyUnavailableException;
import pe.test.exchange.domain.exception.ExchangeRateTimeoutException;
import pe.test.exchange.domain.exception.ExchangeRateUnavailableException;
import pe.test.exchange.domain.model.CurrencyCode;
import pe.test.exchange.domain.model.ExchangeRate;
import pe.test.exchange.domain.service.ExchangeRateProvider;
import pe.test.exchange.infrastructure.persistence.ConversionJpaEntity;
import pe.test.exchange.infrastructure.persistence.ConversionJpaRepository;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("Integración: flujo completo de conversión con H2")
class ConversionIntegrationTest {

    private static final CurrencyCode USD = new CurrencyCode("USD");
    private static final CurrencyCode PEN = new CurrencyCode("PEN");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ConversionJpaRepository jpaRepository;

    @MockitoBean
    private ExchangeRateProvider exchangeRateProvider;

    @BeforeEach
    void limpiarBaseDeDatos() {
        jpaRepository.deleteAll();
    }

    @Test
    @DisplayName("Convierte y registra la operación en la base de datos")
    void testConvert_ConvierteYRegistraEnBaseDeDatos() throws Exception {
        when(exchangeRateProvider.getExchangeRate(USD, PEN)).thenReturn(new ExchangeRate(USD, PEN, new BigDecimal("3.70")));

        convertir("100", "USD", "PEN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.montoConvertido").value(370.00))
                .andExpect(jsonPath("$.tipoCambio").value(3.70));

        assertThat(jpaRepository.findAll()).singleElement().satisfies(stored -> {
            assertThat(stored.getSourceAmount()).isEqualByComparingTo("100");
            assertThat(stored.getSourceCurrency()).isEqualTo("USD");
            assertThat(stored.getTargetCurrency()).isEqualTo("PEN");
            assertThat(stored.getExchangeRate()).isEqualByComparingTo("3.70");
            assertThat(stored.getConvertedAmount()).isEqualByComparingTo("370.00");
            assertThat(stored.getOperationDate()).isNotNull();
        });
    }

    @Test
    @DisplayName("Cada conversión exitosa genera un registro nuevo")
    void testConvert_CadaConversionExitosaGeneraUnRegistro() throws Exception {
        when(exchangeRateProvider.getExchangeRate(USD, PEN)).thenReturn(new ExchangeRate(USD, PEN, new BigDecimal("3.70")));

        convertir("100", "USD", "PEN").andExpect(status().isOk());
        convertir("25.50", "USD", "PEN").andExpect(status().isOk());

        assertThat(jpaRepository.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("Misma moneda se registra con tasa 1")
    void testConvert_MismaMonedaSeRegistraConTasaUno() throws Exception {
        convertir("50", "PEN", "PEN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.montoConvertido").value(50.00))
                .andExpect(jsonPath("$.tipoCambio").value(1));

        assertThat(jpaRepository.findAll()).extracting(ConversionJpaEntity::getExchangeRate)
                .singleElement().satisfies(rate -> assertThat(rate).isEqualByComparingTo(BigDecimal.ONE));
    }

    @Test
    @DisplayName("Timeout del proveedor responde 504 y no registra nada")
    void testConvert_TimeoutResponde504SinRegistrar() throws Exception {
        when(exchangeRateProvider.getExchangeRate(any(), any()))
                .thenThrow(new ExchangeRateTimeoutException("El proveedor de tipo de cambio no respondió a tiempo"));

        convertir("100", "USD", "PEN").andExpect(status().isGatewayTimeout());

        assertThat(jpaRepository.count()).isZero();
    }

    @Test
    @DisplayName("Falla del proveedor responde 502 y no registra nada")
    void testConvert_FallaDelProveedorResponde502SinRegistrar() throws Exception {
        when(exchangeRateProvider.getExchangeRate(any(), any()))
                .thenThrow(new ExchangeRateUnavailableException("No fue posible obtener el tipo de cambio del proveedor"));

        convertir("100", "USD", "PEN").andExpect(status().isBadGateway());

        assertThat(jpaRepository.count()).isZero();
    }

    @Test
    @DisplayName("Circuito abierto responde 503 y no registra nada")
    void testConvert_CircuitoAbiertoResponde503SinRegistrar() throws Exception {
        when(exchangeRateProvider.getExchangeRate(any(), any()))
                .thenThrow(new ExchangeRateTemporarilyUnavailableException("El proveedor de tipo de cambio no está disponible temporalmente"));

        convertir("100", "USD", "PEN").andExpect(status().isServiceUnavailable());

        assertThat(jpaRepository.count()).isZero();
    }

    @Test
    @DisplayName("Solicitud inválida responde 400 y no registra nada")
    void testConvert_SolicitudInvalidaResponde400SinRegistrar() throws Exception {
        convertir("-1", "USD", "PEN").andExpect(status().isBadRequest());

        assertThat(jpaRepository.count()).isZero();
    }

    @Test
    @DisplayName("Moneda no monetaria (XAU) responde 400 sin consultar al proveedor")
    void testConvert_MonedaXauResponde400SinConsultarProveedor() throws Exception {
        convertir("10", "XAU", "USD")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("Moneda no soportada para conversión: XAU"));

        verifyNoInteractions(exchangeRateProvider);
        assertThat(jpaRepository.count()).isZero();
    }

    @Test
    @DisplayName("La documentación OpenAPI expone el endpoint de conversión")
    void testApiDocs_ExponeElEndpointDeConversion() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("Exchange Service API"))
                .andExpect(jsonPath("$.paths['/api/conversion'].post").exists());
    }

    private ResultActions convertir(String amount, String from, String to) throws Exception {
        String body = "{\"monto\":%s,\"monedaOrigen\":\"%s\",\"monedaDestino\":\"%s\"}".formatted(amount, from, to);
        return mockMvc.perform(post("/api/conversion").contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
