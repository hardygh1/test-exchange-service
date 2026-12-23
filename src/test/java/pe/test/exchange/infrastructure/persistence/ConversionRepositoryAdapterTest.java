package pe.test.exchange.infrastructure.persistence;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import pe.test.exchange.domain.model.Conversion;
import pe.test.exchange.domain.model.CurrencyCode;
import pe.test.exchange.domain.model.ExchangeRate;
import pe.test.exchange.domain.model.Money;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@Import(ConversionRepositoryAdapter.class)
@DisplayName("ConversionRepositoryAdapter: persistencia en H2")
class ConversionRepositoryAdapterTest {

    private static final CurrencyCode USD = new CurrencyCode("USD");
    private static final CurrencyCode PEN = new CurrencyCode("PEN");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-23T15:30:00.123456Z"), ZoneOffset.UTC);

    @Autowired
    private ConversionRepositoryAdapter adapter;

    @Autowired
    private ConversionJpaRepository jpaRepository;

    @Autowired
    private TestEntityManager entityManager;

    @Test
    @DisplayName("Persiste todos los campos de la conversión sin perder precisión")
    void testSave_PersisteTodosLosCampos() {
        Conversion conversion = Conversion.create(new Money(new BigDecimal("100"), USD),
                new ExchangeRate(USD, PEN, new BigDecimal("3.7012345678")), CLOCK);

        Conversion saved = adapter.save(conversion);
        entityManager.flush();
        entityManager.clear();

        assertThat(saved).isEqualTo(conversion);
        ConversionJpaEntity stored = jpaRepository.findById(conversion.getId()).orElseThrow();
        assertThat(stored.getSourceAmount()).isEqualByComparingTo("100");
        assertThat(stored.getSourceCurrency()).isEqualTo("USD");
        assertThat(stored.getTargetCurrency()).isEqualTo("PEN");
        assertThat(stored.getExchangeRate()).isEqualByComparingTo("3.7012345678");
        assertThat(stored.getConvertedAmount()).isEqualByComparingTo("370.12");
        assertThat(stored.getOperationDate()).isEqualTo(Instant.parse("2026-12-23T15:30:00.123456Z"));
    }

    @Test
    @DisplayName("Devuelve la conversión de dominio con los mismos valores guardados")
    void testSave_DevuelveConversionConLosMismosValores() {
        CurrencyCode jpy = new CurrencyCode("JPY");
        Conversion conversion = Conversion.create(new Money(new BigDecimal("100"), USD),
                new ExchangeRate(USD, jpy, new BigDecimal("156.785")), CLOCK);

        Conversion saved = adapter.save(conversion);

        assertThat(saved.getId()).isEqualTo(conversion.getId());
        assertThat(saved.getSourceAmount()).isEqualTo(conversion.getSourceAmount());
        assertThat(saved.getExchangeRate()).isEqualTo(conversion.getExchangeRate());
        assertThat(saved.getConvertedAmount()).isEqualTo(new Money(new BigDecimal("15678"), jpy));
        assertThat(saved.getOperationDate()).isEqualTo(conversion.getOperationDate());
    }

    @Test
    @DisplayName("Cada conversión se guarda como un registro nuevo")
    void testSave_CadaConversionEsUnRegistroNuevo() {
        Money amount = new Money(new BigDecimal("50"), USD);
        ExchangeRate rate = new ExchangeRate(USD, PEN, new BigDecimal("3.70"));

        adapter.save(Conversion.create(amount, rate, CLOCK));
        adapter.save(Conversion.create(amount, rate, CLOCK));

        assertThat(jpaRepository.count()).isEqualTo(2);
    }
}
