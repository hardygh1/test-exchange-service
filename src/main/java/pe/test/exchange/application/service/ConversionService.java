package pe.test.exchange.application.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import pe.test.exchange.application.dto.ConversionRequest;
import pe.test.exchange.application.dto.ConversionResponse;
import pe.test.exchange.domain.model.Conversion;
import pe.test.exchange.domain.model.CurrencyCode;
import pe.test.exchange.domain.model.ExchangeRate;
import pe.test.exchange.domain.model.Money;
import pe.test.exchange.domain.repository.ConversionRepository;
import pe.test.exchange.domain.service.ExchangeRateProvider;

import java.time.Clock;

@Service
public class ConversionService {

    private static final Logger log = LoggerFactory.getLogger(ConversionService.class);

    private final ExchangeRateProvider exchangeRateProvider;
    private final ConversionRepository conversionRepository;
    private final Clock clock;

    public ConversionService(ExchangeRateProvider exchangeRateProvider,
                             ConversionRepository conversionRepository,
                             Clock clock) {
        this.exchangeRateProvider = exchangeRateProvider;
        this.conversionRepository = conversionRepository;
        this.clock = clock;
    }

    public ConversionResponse convert(ConversionRequest request) {
        CurrencyCode source = new CurrencyCode(request.monedaOrigen());
        CurrencyCode target = new CurrencyCode(request.monedaDestino());
        Money amount = new Money(request.monto(), source);

        ExchangeRate exchangeRate = resolveExchangeRate(source, target);
        Conversion saved = conversionRepository.save(Conversion.create(amount, exchangeRate, clock));

        log.info("Conversión registrada id={} {}->{}", saved.getId(), source.value(), target.value());
        return ConversionResponse.from(saved);
    }

    private ExchangeRate resolveExchangeRate(CurrencyCode source, CurrencyCode target) {
        if (source.isSameAs(target)) {
            return ExchangeRate.identity(source);
        }
        return exchangeRateProvider.getExchangeRate(source, target);
    }
}
