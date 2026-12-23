package pe.test.exchange.application.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public record ConversionRequest(
        @NotNull(message = "es obligatorio")
        @Positive(message = "debe ser mayor que cero")
        @Digits(integer = 15, fraction = 4, message = "admite como máximo 15 enteros y 4 decimales")
        BigDecimal monto,

        @NotNull(message = "es obligatoria")
        @Pattern(regexp = "[A-Z]{3}", message = "debe ser un código ISO 4217 de 3 letras mayúsculas")
        String monedaOrigen,

        @NotNull(message = "es obligatoria")
        @Pattern(regexp = "[A-Z]{3}", message = "debe ser un código ISO 4217 de 3 letras mayúsculas")
        String monedaDestino
) {
}
