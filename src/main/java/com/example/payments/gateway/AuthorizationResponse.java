package com.example.payments.gateway;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Respuesta 200 de POST /payments/authorize.
 *
 * @param authorizationId identificador de la autorización
 * @param status          APPROVED | DECLINED
 * @param reasonCode      motivo del rechazo (solo cuando status = DECLINED)
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AuthorizationResponse(String authorizationId, AuthorizationStatus status, String reasonCode) {

    public boolean approved() {
        return status == AuthorizationStatus.APPROVED;
    }
}
