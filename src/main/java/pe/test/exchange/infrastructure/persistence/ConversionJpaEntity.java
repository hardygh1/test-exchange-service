package pe.test.exchange.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Persistable;
import pe.test.exchange.domain.model.ExchangeRate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "conversion")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ConversionJpaEntity implements Persistable<UUID> {

    static final int AMOUNT_PRECISION = 19;
    static final int AMOUNT_SCALE = 4;
    static final int RATE_PRECISION = 20;

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "source_amount", nullable = false, precision = AMOUNT_PRECISION, scale = AMOUNT_SCALE)
    private BigDecimal sourceAmount;

    @Column(name = "source_currency", nullable = false, length = 3)
    private String sourceCurrency;

    @Column(name = "target_currency", nullable = false, length = 3)
    private String targetCurrency;

    @Column(name = "exchange_rate", nullable = false, precision = RATE_PRECISION, scale = ExchangeRate.RATE_SCALE)
    private BigDecimal exchangeRate;

    @Column(name = "converted_amount", nullable = false, precision = AMOUNT_PRECISION, scale = AMOUNT_SCALE)
    private BigDecimal convertedAmount;

    @Column(name = "operation_date", nullable = false)
    private Instant operationDate;

    @Transient
    @Getter(AccessLevel.NONE)
    private boolean newEntity = true;

    ConversionJpaEntity(UUID id, BigDecimal sourceAmount, String sourceCurrency, String targetCurrency,
                        BigDecimal exchangeRate, BigDecimal convertedAmount, Instant operationDate) {
        this.id = id;
        this.sourceAmount = sourceAmount;
        this.sourceCurrency = sourceCurrency;
        this.targetCurrency = targetCurrency;
        this.exchangeRate = exchangeRate;
        this.convertedAmount = convertedAmount;
        this.operationDate = operationDate;
    }

    @Override
    public boolean isNew() {
        return newEntity;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.newEntity = false;
    }
}
