package com.example.payments.commission;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.stereotype.Component;

/**
 * Tramos por defecto (en producción vendrían de la BD o de configuración):
 *   0.01 – 1 000.00   → 2.5 %
 *   1 000.01 – 10 000.00 → 2.0 %
 *   10 000.01 en adelante → 1.5 %
 */
@Component
public class DefaultCommissionTierProvider implements CommissionTierProvider {

    static final List<CommissionTier> STANDARD_TIERS = List.of(
            new CommissionTier(new BigDecimal("0.01"), new BigDecimal("1000.00"), new BigDecimal("0.025")),
            new CommissionTier(new BigDecimal("1000.01"), new BigDecimal("10000.00"), new BigDecimal("0.020")),
            new CommissionTier(new BigDecimal("10000.01"), null, new BigDecimal("0.015")));

    @Override
    public List<CommissionTier> activeTiers() {
        return STANDARD_TIERS;
    }
}
