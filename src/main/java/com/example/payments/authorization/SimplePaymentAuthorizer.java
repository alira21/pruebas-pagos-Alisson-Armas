package com.example.payments.authorization;

import java.math.BigDecimal;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.example.payments.gateway.AuthorizationRequest;
import com.example.payments.gateway.AuthorizationResponse;
import com.example.payments.gateway.AuthorizationStatus;

/** Implementación de demostración: aprueba hasta 5 000 y rechaza por fondos insuficientes por encima. */
@Component
public class SimplePaymentAuthorizer implements PaymentAuthorizer {

    static final BigDecimal LIMIT = new BigDecimal("5000.00");

    @Override
    public AuthorizationResponse authorize(AuthorizationRequest request) {
        String id = "auth_" + UUID.randomUUID();
        if (request.amount().compareTo(LIMIT) > 0) {
            return new AuthorizationResponse(id, AuthorizationStatus.DECLINED, "INSUFFICIENT_FUNDS");
        }
        return new AuthorizationResponse(id, AuthorizationStatus.APPROVED, null);
    }
}
