package pe.test.exchange.application.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import pe.test.exchange.application.dto.ConversionRequest;
import pe.test.exchange.application.dto.ConversionResponse;
import pe.test.exchange.application.service.ConversionService;
import pe.test.exchange.domain.exception.ExchangeRateTemporarilyUnavailableException;
import pe.test.exchange.domain.exception.ExchangeRateTimeoutException;
import pe.test.exchange.domain.exception.ExchangeRateUnavailableException;
import pe.test.exchange.domain.exception.InvalidAmountException;
import pe.test.exchange.domain.exception.InvalidCurrencyException;

import java.math.BigDecimal;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.notNullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ConversionController.class)
@DisplayName("ConversionController: endpoint POST /api/conversion")
class ConversionControllerTest {

    private static final String URL = "/api/conversion";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ConversionService conversionService;

    @Test
    @DisplayName("Responde 200 con el contrato de la conversión")
    void testConvert_Responde200ConElContrato() throws Exception {
        when(conversionService.convert(new ConversionRequest(new BigDecimal("100"), "USD", "PEN")))
                .thenReturn(new ConversionResponse(new BigDecimal("100.00"), new BigDecimal("370.00"),
                        "USD", "PEN", new BigDecimal("3.70")));

        enviarJson("""
                {"monto": 100, "monedaOrigen": "USD", "monedaDestino": "PEN"}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monto").value(100.00))
                .andExpect(jsonPath("$.montoConvertido").value(370.00))
                .andExpect(jsonPath("$.monedaOrigen").value("USD"))
                .andExpect(jsonPath("$.monedaDestino").value("PEN"))
                .andExpect(jsonPath("$.tipoCambio").value(3.70));
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Responde 400 ante datos inválidos sin llamar al servicio")
    @CsvSource(delimiter = '|', value = {
            "monto nulo           | {\"monedaOrigen\":\"USD\",\"monedaDestino\":\"PEN\"}                     | monto: es obligatorio",
            "monto negativo       | {\"monto\":-10,\"monedaOrigen\":\"USD\",\"monedaDestino\":\"PEN\"}       | monto: debe ser mayor que cero",
            "monto cero           | {\"monto\":0,\"monedaOrigen\":\"USD\",\"monedaDestino\":\"PEN\"}         | monto: debe ser mayor que cero",
            "monto con 5 decimales| {\"monto\":10.12345,\"monedaOrigen\":\"USD\",\"monedaDestino\":\"PEN\"}  | monto: admite como máximo 15 enteros y 4 decimales",
            "origen inválido      | {\"monto\":10,\"monedaOrigen\":\"usd\",\"monedaDestino\":\"PEN\"}        | monedaOrigen: debe ser un código ISO 4217 de 3 letras mayúsculas",
            "destino ausente      | {\"monto\":10,\"monedaOrigen\":\"USD\"}                                  | monedaDestino: es obligatoria"
    })
    void testConvert_Responde400AnteDatosInvalidos(String scenario, String body, String expectedDetail) throws Exception {
        enviarJson(body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detalles", hasItem(expectedDetail)));

        verifyNoInteractions(conversionService);
    }

    @Test
    @DisplayName("Reporta todos los errores de validación ordenados y con estructura completa")
    void testConvert_ReportaErroresDeValidacionOrdenados() throws Exception {
        enviarJson("{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp", notNullValue()))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.mensaje").value("La solicitud contiene datos inválidos"))
                .andExpect(jsonPath("$.detalles", contains(
                        "monedaDestino: es obligatoria",
                        "monedaOrigen: es obligatoria",
                        "monto: es obligatorio")));
    }

    @Test
    @DisplayName("Responde 400 ante un JSON malformado")
    void testConvert_Responde400AnteJsonMalformado() throws Exception {
        enviarJson("{\"monto\": \"cien\"")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("El cuerpo de la solicitud no es un JSON válido"));
    }

    @Test
    @DisplayName("Responde 400 cuando el cuerpo está vacío")
    void testConvert_Responde400AnteCuerpoVacio() throws Exception {
        enviarJson("")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("El cuerpo de la solicitud no es un JSON válido"));

        verifyNoInteractions(conversionService);
    }

    @Test
    @DisplayName("Moneda no soportada responde 400 con el mensaje del dominio")
    void testConvert_MonedaNoSoportadaResponde400() throws Exception {
        cuandoElServicioLanza(new InvalidCurrencyException("Moneda no soportada por el proveedor: ABC"));

        enviarSolicitudValida()
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("Moneda no soportada por el proveedor: ABC"));
    }

    @Test
    @DisplayName("Monto inválido según el dominio responde 400 con su mensaje")
    void testConvert_MontoInvalidoResponde400() throws Exception {
        cuandoElServicioLanza(new InvalidAmountException("El monto admite como máximo 0 decimales para JPY"));

        enviarSolicitudValida()
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("El monto admite como máximo 0 decimales para JPY"));
    }

    @Test
    @DisplayName("Falla del proveedor responde 502")
    void testConvert_FallaDelProveedorResponde502() throws Exception {
        cuandoElServicioLanza(new ExchangeRateUnavailableException("No fue posible obtener el tipo de cambio del proveedor"));

        enviarSolicitudValida()
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.error").value("Bad Gateway"));
    }

    @Test
    @DisplayName("Proveedor temporalmente no disponible (circuito abierto) responde 503")
    void testConvert_CircuitoAbiertoResponde503() throws Exception {
        cuandoElServicioLanza(new ExchangeRateTemporarilyUnavailableException(
                "El proveedor de tipo de cambio no está disponible temporalmente, intente nuevamente en unos segundos"));

        enviarSolicitudValida()
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.error").value("Service Unavailable"));
    }

    @Test
    @DisplayName("Timeout del proveedor responde 504")
    void testConvert_TimeoutDelProveedorResponde504() throws Exception {
        cuandoElServicioLanza(new ExchangeRateTimeoutException("El proveedor de tipo de cambio no respondió a tiempo"));

        enviarSolicitudValida()
                .andExpect(status().isGatewayTimeout())
                .andExpect(jsonPath("$.status").value(504));
    }

    @Test
    @DisplayName("Error de persistencia responde 500 sin exponer detalles internos")
    void testConvert_ErrorDePersistenciaResponde500() throws Exception {
        cuandoElServicioLanza(new DataIntegrityViolationException("constraint CONVERSION_PK violated"));

        enviarSolicitudValida()
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.mensaje").value("No fue posible registrar la conversión"));
    }

    @Test
    @DisplayName("Error inesperado responde 500 con mensaje genérico")
    void testConvert_ErrorInesperadoResponde500() throws Exception {
        cuandoElServicioLanza(new IllegalStateException("detalle interno"));

        enviarSolicitudValida()
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.mensaje").value("Ocurrió un error interno inesperado"));
    }

    @Test
    @DisplayName("Método no permitido conserva el estado 405 de Spring")
    void testConvert_MetodoNoPermitidoResponde405() throws Exception {
        mockMvc.perform(get(URL)).andExpect(status().isMethodNotAllowed());
    }

    @Test
    @DisplayName("Tipo de contenido no soportado conserva el estado 415 de Spring")
    void testConvert_ContentTypeNoSoportadoResponde415() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.TEXT_PLAIN).content("monto=10"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.status").value(415));

        verifyNoInteractions(conversionService);
    }

    private void cuandoElServicioLanza(RuntimeException exception) {
        when(conversionService.convert(any())).thenThrow(exception);
    }

    private ResultActions enviarSolicitudValida() throws Exception {
        return enviarJson("{\"monto\":10,\"monedaOrigen\":\"USD\",\"monedaDestino\":\"PEN\"}");
    }

    private ResultActions enviarJson(String body) throws Exception {
        return mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
