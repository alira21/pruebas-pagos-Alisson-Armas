package com.example.payments.commission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CommissionTierTest {

    private static final CommissionTier TIER =
            new CommissionTier(new BigDecimal("10.00"), new BigDecimal("20.00"), new BigDecimal("0.01"));

    @ParameterizedTest(name = "{0} dentro de [10.00, 20.00]? {1}")
    @CsvSource({"9.99,false", "10.00,true", "15.00,true", "20.00,true", "20.01,false"})
    void containsEsCerradoEnAmbosExtremos(String amount, boolean expected) {
        assertThat(TIER.contains(new BigDecimal(amount))).isEqualTo(expected);
    }

    @Test
    void sinLimiteSuperiorContieneMontosGrandes() {
        CommissionTier open = new CommissionTier(new BigDecimal("100.00"), null, new BigDecimal("0.01"));

        assertThat(open.contains(new BigDecimal("99999999.99"))).isTrue();
        assertThat(open.contains(new BigDecimal("99.99"))).isFalse();
    }

    @Test
    void permiteTramoDeUnSoloValorYTasaCero() {
        CommissionTier point = new CommissionTier(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ZERO);

        assertThat(point.contains(BigDecimal.ONE)).isTrue();
    }

    @Test
    void rechazaLimiteSuperiorMenorAlInferior() {
        assertThatIllegalArgumentException().isThrownBy(
                () -> new CommissionTier(new BigDecimal("10.00"), new BigDecimal("9.99"), BigDecimal.ONE));
    }

    @Test
    void rechazaTasaNegativa() {
        assertThatIllegalArgumentException().isThrownBy(
                () -> new CommissionTier(BigDecimal.ONE, null, new BigDecimal("-0.01")));
    }

    @Test
    void rechazaNulos() {
        assertThatNullPointerException().isThrownBy(() -> new CommissionTier(null, null, BigDecimal.ONE));
        assertThatNullPointerException().isThrownBy(() -> new CommissionTier(BigDecimal.ONE, null, null));
    }
}
