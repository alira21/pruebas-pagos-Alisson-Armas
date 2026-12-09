package com.example.payments.commission;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

class DefaultCommissionTierProviderTest {

    private final List<CommissionTier> tiers = new DefaultCommissionTierProvider().activeTiers();

    @Test
    void entregaTresTramosContiguosSinHuecos() {
        assertThat(tiers).hasSize(3);
        for (int i = 1; i < tiers.size(); i++) {
            BigDecimal previousUpper = tiers.get(i - 1).upperInclusive();
            assertThat(tiers.get(i).lowerInclusive())
                    .isEqualByComparingTo(previousUpper.add(new BigDecimal("0.01")));
        }
        assertThat(tiers.get(0).lowerInclusive()).isEqualByComparingTo("0.01");
        assertThat(tiers.get(2).upperInclusive()).isNull();
    }

    @Test
    void lasTasasDecrecenConElMonto() {
        assertThat(tiers).extracting(CommissionTier::rate)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("0.025"), new BigDecimal("0.020"), new BigDecimal("0.015"));
    }
}
