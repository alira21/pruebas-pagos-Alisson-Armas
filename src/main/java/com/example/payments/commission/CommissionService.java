package com.example.payments.commission;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Service;

/**
 * Calcula la comisión de una transacción según tramos (tiers) planos:
 * se toma la tasa del tramo que contiene el monto y se aplica al monto completo.
 *
 * Reglas de negocio:
 *  1. El monto debe ser positivo y tener como máximo 2 decimales.
 *  2. comisión = monto × tasa, redondeada a 2 decimales con HALF_UP.
 *  3. Si la comisión redondeada es menor a MINIMUM_FEE (0.50) se cobra el mínimo.
 *  4. Si la comisión redondeada es mayor a MAXIMUM_FEE (250.00) se cobra el tope.
 *  5. Cada cálculo exitoso se registra en el log de auditoría.
 */
@Service
public class CommissionService {

    public static final BigDecimal MINIMUM_FEE = new BigDecimal("0.50");
    public static final BigDecimal MAXIMUM_FEE = new BigDecimal("250.00");
    static final int MONEY_SCALE = 2;

    private final CommissionTierProvider tierProvider;
    private final CommissionAuditLog auditLog;

    public CommissionService(CommissionTierProvider tierProvider, CommissionAuditLog auditLog) {
        this.tierProvider = tierProvider;
        this.auditLog = auditLog;
    }

    public Commission calculate(String merchantId, BigDecimal amount) {
        validate(merchantId, amount);

        CommissionTier tier = findTier(amount);
        BigDecimal rawFee = amount.multiply(tier.rate()).setScale(MONEY_SCALE, RoundingMode.HALF_UP);

        boolean minimumApplied = rawFee.compareTo(MINIMUM_FEE) < 0;
        boolean capApplied = rawFee.compareTo(MAXIMUM_FEE) > 0;
        BigDecimal fee = minimumApplied ? MINIMUM_FEE : capApplied ? MAXIMUM_FEE : rawFee;

        Commission commission = new Commission(amount, tier.rate(), fee, minimumApplied, capApplied);
        auditLog.record(merchantId, commission);
        return commission;
    }

    private void validate(String merchantId, BigDecimal amount) {
        if (merchantId == null || merchantId.isBlank()) {
            throw new IllegalArgumentException("merchantId es obligatorio");
        }
        Objects.requireNonNull(amount, "amount es obligatorio");
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("amount debe ser mayor que cero");
        }
        if (amount.stripTrailingZeros().scale() > MONEY_SCALE) {
            throw new IllegalArgumentException("amount admite como máximo 2 decimales");
        }
    }

    private CommissionTier findTier(BigDecimal amount) {
        List<CommissionTier> tiers = tierProvider.activeTiers();
        if (tiers == null || tiers.isEmpty()) {
            throw new IllegalStateException("No hay tramos de comisión configurados");
        }
        return tiers.stream()
                .filter(t -> t.contains(amount))
                .min(Comparator.comparing(CommissionTier::lowerInclusive))
                .orElseThrow(() -> new IllegalStateException("Ningún tramo cubre el monto " + amount));
    }
}
