package com.example.payments.gateway;

import java.math.BigDecimal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/** Cuerpo de POST /payments/authorize. Lo comparten el cliente (consumidor) y el controlador (proveedor). */
public record AuthorizationRequest(
        @NotBlank String merchantId,
        @NotNull @Positive BigDecimal amount,
        @NotBlank @Pattern(regexp = "[A-Z]{3}") String currency,
        @NotBlank String cardToken) {
}
