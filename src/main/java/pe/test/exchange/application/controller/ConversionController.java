package pe.test.exchange.application.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pe.test.exchange.application.dto.ConversionRequest;
import pe.test.exchange.application.dto.ConversionResponse;
import pe.test.exchange.application.dto.ErrorResponse;
import pe.test.exchange.application.service.ConversionService;

@RestController
@RequestMapping("/api/conversion")
@Tag(name = "Conversión", description = "Conversión de montos entre monedas")
public class ConversionController {

    private final ConversionService conversionService;

    public ConversionController(ConversionService conversionService) {
        this.conversionService = conversionService;
    }

    @PostMapping
    @Operation(summary = "Convierte un monto y registra la operación")
    @ApiResponse(responseCode = "200", description = "Conversión exitosa")
    @ApiResponse(responseCode = "400", description = "Solicitud inválida o moneda no soportada",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "502", description = "Fallo del proveedor de tipo de cambio",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "503", description = "Proveedor temporalmente no disponible (circuito abierto)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "504", description = "El proveedor no respondió a tiempo",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "500", description = "Error interno",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ConversionResponse convert(@Valid @RequestBody ConversionRequest request) {
        return conversionService.convert(request);
    }
}
