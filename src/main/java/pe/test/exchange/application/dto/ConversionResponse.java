package pe.test.exchange.application.dto;

import pe.test.exchange.domain.model.Conversion;

import java.math.BigDecimal;

public record ConversionResponse(
        BigDecimal monto,
        BigDecimal montoConvertido,
        String monedaOrigen,
        String monedaDestino,
        BigDecimal tipoCambio
) {

    public static ConversionResponse from(Conversion conversion) {
        return new ConversionResponse(
                conversion.getSourceAmount().amount(),
                conversion.getConvertedAmount().amount(),
                conversion.getExchangeRate().source().value(),
                conversion.getExchangeRate().target().value(),
                conversion.getExchangeRate().rate()
        );
    }
}
