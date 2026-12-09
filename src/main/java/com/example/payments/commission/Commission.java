package com.example.payments.commission;

import java.math.BigDecimal;

/**
 * Resultado del cálculo.
 *
 * @param amount      monto de la transacción
 * @param rate        tasa del tramo aplicado
 * @param fee         comisión final (2 decimales, HALF_UP, con mínimo y tope aplicados)
 * @param minimumApplied true si se cobró la comisión mínima
 * @param capApplied     true si se cobró el tope máximo
 */
public record Commission(BigDecimal amount, BigDecimal rate, BigDecimal fee,
                         boolean minimumApplied, boolean capApplied) {
}
