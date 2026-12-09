package com.example.payments.commission;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Tramo de comisión. El rango es cerrado en ambos extremos: [lowerInclusive, upperInclusive].
 * upperInclusive == null significa "sin límite superior" (último tramo).
 * rate se expresa como fracción: 0.025 = 2.5 %.
 */
public record CommissionTier(BigDecimal lowerInclusive, BigDecimal upperInclusive, BigDecimal rate) {

    public CommissionTier {
        Objects.requireNonNull(lowerInclusive, "lowerInclusive");
        Objects.requireNonNull(rate, "rate");
        if (upperInclusive != null && upperInclusive.compareTo(lowerInclusive) < 0) {
            throw new IllegalArgumentException("upperInclusive no puede ser menor que lowerInclusive");
        }
        if (rate.signum() < 0) {
            throw new IllegalArgumentException("rate no puede ser negativa");
        }
    }

    public boolean contains(BigDecimal amount) {
        boolean aboveLower = amount.compareTo(lowerInclusive) >= 0;
        boolean belowUpper = upperInclusive == null || amount.compareTo(upperInclusive) <= 0;
        return aboveLower && belowUpper;
    }
}
