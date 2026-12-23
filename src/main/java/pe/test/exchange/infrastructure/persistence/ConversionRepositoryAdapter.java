package pe.test.exchange.infrastructure.persistence;

import org.springframework.stereotype.Component;
import pe.test.exchange.domain.model.Conversion;
import pe.test.exchange.domain.model.CurrencyCode;
import pe.test.exchange.domain.model.ExchangeRate;
import pe.test.exchange.domain.model.Money;
import pe.test.exchange.domain.repository.ConversionRepository;

@Component
public class ConversionRepositoryAdapter implements ConversionRepository {

    private final ConversionJpaRepository jpaRepository;

    public ConversionRepositoryAdapter(ConversionJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    public Conversion save(Conversion conversion) {
        ConversionJpaEntity saved = jpaRepository.save(toEntity(conversion));
        return toDomain(saved);
    }

    private static ConversionJpaEntity toEntity(Conversion conversion) {
        ExchangeRate rate = conversion.getExchangeRate();
        return new ConversionJpaEntity(
                conversion.getId(),
                conversion.getSourceAmount().amount(),
                rate.source().value(),
                rate.target().value(),
                rate.rate(),
                conversion.getConvertedAmount().amount(),
                conversion.getOperationDate()
        );
    }

    private static Conversion toDomain(ConversionJpaEntity entity) {
        CurrencyCode source = new CurrencyCode(entity.getSourceCurrency());
        CurrencyCode target = new CurrencyCode(entity.getTargetCurrency());
        return Conversion.restore(
                entity.getId(),
                new Money(entity.getSourceAmount(), source),
                new ExchangeRate(source, target, entity.getExchangeRate()),
                new Money(entity.getConvertedAmount(), target),
                entity.getOperationDate()
        );
    }
}
