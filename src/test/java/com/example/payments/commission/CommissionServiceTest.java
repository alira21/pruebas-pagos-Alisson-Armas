package com.example.payments.commission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("CommissionService")
class CommissionServiceTest {

    private static final String MERCHANT = "M-001";

    @Mock
    private CommissionTierProvider tierProvider;

    @Mock
    private CommissionAuditLog auditLog;

    @Captor
    private ArgumentCaptor<Commission> commissionCaptor;

    @InjectMocks
    private CommissionService service;

    private void givenStandardTiers() {
        when(tierProvider.activeTiers()).thenReturn(DefaultCommissionTierProvider.STANDARD_TIERS);
    }

    private Commission calculate(String amount) {
        return service.calculate(MERCHANT, new BigDecimal(amount));
    }

    // ---------------------------------------------------------------------------------------------
    @Nested
    @DisplayName("Límites entre tramos")
    class TierBoundaries {

        @ParameterizedTest(name = "monto {0} → tasa {1}, comisión {2}")
        @CsvSource({
                // primer tramo [0.01, 1000.00] @ 2.5 %
                "999.99,   0.025, 25.00",
                "1000.00,  0.025, 25.00",   // límite superior incluido
                // segundo tramo [1000.01, 10000.00] @ 2.0 %
                "1000.01,  0.020, 20.00",   // límite inferior incluido
                "9999.99,  0.020, 200.00",
                "10000.00, 0.020, 200.00",  // límite superior incluido
                // tercer tramo [10000.01, ∞) @ 1.5 %
                "10000.01, 0.015, 150.00",  // límite inferior incluido
                "12000.00, 0.015, 180.00"
        })
        void aplicaLaTasaDelTramoCorrecto(String amount, String expectedRate, String expectedFee) {
            givenStandardTiers();

            Commission c = calculate(amount);

            assertThat(c.rate()).isEqualByComparingTo(expectedRate);
            assertThat(c.fee()).isEqualTo(new BigDecimal(expectedFee));
            assertThat(c.amount()).isEqualByComparingTo(amount);
        }
    }

    // ---------------------------------------------------------------------------------------------
    @Nested
    @DisplayName("Redondeo HALF_UP a 2 decimales")
    class Rounding {

        @ParameterizedTest(name = "monto {0} → bruto {1} → {2}")
        @CsvSource({
                "100.10,  2.5025,  2.50",   // tercer decimal < 5 → baja
                "100.20,  2.505,   2.51",   // exactamente ...5 → sube (HALF_EVEN daría 2.50)
                "100.30,  2.5075,  2.51",   // tercer decimal > 5 → sube
                "1234.25, 24.685, 24.69",   // ...5 con dígito previo par → sube (HALF_EVEN daría 24.68)
                "1234.75, 24.695, 24.70",   // ...5 con acarreo
                "10000.01,150.00015,150.00"
        })
        void redondeaHalfUp(String amount, String raw, String expected) {
            givenStandardTiers();

            Commission c = calculate(amount);

            assertThat(new BigDecimal(amount).multiply(c.rate())).isEqualByComparingTo(raw);
            assertThat(c.fee()).isEqualTo(new BigDecimal(expected));
        }

        @Test
        void laComisionSiempreTieneEscala2() {
            givenStandardTiers();

            assertThat(calculate("1000.00").fee().scale()).isEqualTo(2);
            assertThat(calculate("200").fee().scale()).isEqualTo(2);
        }
    }

    // ---------------------------------------------------------------------------------------------
    @Nested
    @DisplayName("Comisión mínima (0.50) y tope (250.00)")
    class MinimumAndCap {

        @ParameterizedTest(name = "monto {0} → comisión {1}, mínimo={2}, tope={3}")
        @CsvSource({
                // mínimo: se evalúa DESPUÉS de redondear
                "0.01,      0.50,   true,  false",
                "19.59,     0.50,   true,  false",   // 0.48975 → 0.49 < 0.50
                "19.80,     0.50,   false, false",   // 0.495   → 0.50 = mínimo, no se marca
                "20.00,     0.50,   false, false",   // exactamente el mínimo
                "20.40,     0.51,   false, false",   // primer valor por encima
                // tope: también se evalúa después de redondear
                "16666.66,  250.00, false, false",   // 249.9999  → 250.00 = tope, no se marca
                "16666.67,  250.00, false, false",   // 250.00005 → 250.00 = tope, no se marca
                "16667.00,  250.00, false, true",    // 250.005   → 250.01 > tope
        })
        void aplicaMinimoYTope(String amount, String fee, boolean min, boolean cap) {
            givenStandardTiers();

            Commission c = calculate(amount);

            assertThat(c.fee()).isEqualTo(new BigDecimal(fee));
            assertThat(c.minimumApplied()).isEqualTo(min);
            assertThat(c.capApplied()).isEqualTo(cap);
        }

        @ParameterizedTest(name = "monto {0} supera el tope")
        @ValueSource(strings = {"16667.00", "20000.00", "1000000.00"})
        void aplicaElTope(String amount) {
            givenStandardTiers();

            Commission c = calculate(amount);

            assertThat(c.fee()).isEqualTo(new BigDecimal("250.00"));
            assertThat(c.capApplied()).isTrue();
            assertThat(c.minimumApplied()).isFalse();
        }
    }

    // ---------------------------------------------------------------------------------------------
    @Nested
    @DisplayName("Validación de entradas")
    class Validation {

        @ParameterizedTest
        @ValueSource(strings = {"0", "0.00", "-0.01", "-100"})
        void rechazaMontosNoPositivos(String amount) {
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> calculate(amount))
                    .withMessageContaining("mayor que cero");
            verifyNoInteractions(tierProvider, auditLog);
        }

        @ParameterizedTest
        @ValueSource(strings = {"10.001", "10.005", "0.009"})
        void rechazaMasDeDosDecimales(String amount) {
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> calculate(amount))
                    .withMessageContaining("2 decimales");
            verifyNoInteractions(tierProvider, auditLog);
        }

        @Test
        void aceptaCerosALaDerechaMasAllaDeDosDecimales() {
            givenStandardTiers();

            assertThat(calculate("100.000").fee()).isEqualTo(new BigDecimal("2.50"));
        }

        @Test
        void rechazaMontoNulo() {
            assertThatNullPointerException().isThrownBy(() -> service.calculate(MERCHANT, null));
            verifyNoInteractions(tierProvider, auditLog);
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   "})
        void rechazaMerchantVacio(String merchantId) {
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> service.calculate(merchantId, BigDecimal.TEN))
                    .withMessageContaining("merchantId");
            verifyNoInteractions(tierProvider, auditLog);
        }
    }

    // ---------------------------------------------------------------------------------------------
    @Nested
    @DisplayName("Configuración de tramos (stubs de Mockito)")
    class TierConfiguration {

        @Test
        void fallaSiNoHayTramos() {
            when(tierProvider.activeTiers()).thenReturn(List.of());

            assertThatIllegalStateException().isThrownBy(() -> calculate("10.00"))
                    .withMessageContaining("No hay tramos");
            verify(auditLog, never()).record(anyString(), any());
        }

        @Test
        void fallaSiElProveedorDevuelveNull() {
            when(tierProvider.activeTiers()).thenReturn(null);

            assertThatIllegalStateException().isThrownBy(() -> calculate("10.00"));
            verifyNoInteractions(auditLog);
        }

        @Test
        void fallaSiElMontoCaeEnUnHueco() {
            when(tierProvider.activeTiers()).thenReturn(List.of(
                    tier("0.01", "100.00", "0.03"),
                    tier("200.00", null, "0.01")));

            assertThatIllegalStateException().isThrownBy(() -> calculate("150.00"))
                    .withMessageContaining("150.00");
            verifyNoInteractions(auditLog);
        }

        @Test
        void conTramosSolapadosGanaElDeLimiteInferiorMasBajo() {
            when(tierProvider.activeTiers()).thenReturn(List.of(
                    tier("50.00", null, "0.01"),
                    tier("0.01", "100.00", "0.03")));

            assertThat(calculate("80.00").rate()).isEqualByComparingTo("0.03");
        }

        @Test
        void usaLosTramosQueEntregaElProveedor() {
            when(tierProvider.activeTiers()).thenReturn(List.of(tier("0.01", null, "0.10")));

            assertThat(calculate("100.00").fee()).isEqualTo(new BigDecimal("10.00"));
        }
    }

    // ---------------------------------------------------------------------------------------------
    @Nested
    @DisplayName("Interacciones con colaboradores")
    class Interactions {

        @Test
        void consultaLosTramosUnaVezYAuditaElResultado() {
            givenStandardTiers();

            Commission result = calculate("500.00");

            verify(tierProvider, times(1)).activeTiers();
            verify(auditLog).record(eq(MERCHANT), commissionCaptor.capture());
            verifyNoMoreInteractions(tierProvider, auditLog);

            Commission audited = commissionCaptor.getValue();
            assertThat(audited).isSameAs(result);
            assertThat(audited.fee()).isEqualTo(new BigDecimal("12.50"));
            assertThat(audited.rate()).isEqualByComparingTo("0.025");
            assertThat(audited.minimumApplied()).isFalse();
            assertThat(audited.capApplied()).isFalse();
        }
    }

    private static CommissionTier tier(String lower, String upper, String rate) {
        return new CommissionTier(new BigDecimal(lower), upper == null ? null : new BigDecimal(upper),
                new BigDecimal(rate));
    }
}
