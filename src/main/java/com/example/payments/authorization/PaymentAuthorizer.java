package com.example.payments.authorization;

import com.example.payments.gateway.AuthorizationRequest;
import com.example.payments.gateway.AuthorizationResponse;

/** Lógica de autorización del lado proveedor (banco/emisor). Se simula en la verificación Pact. */
public interface PaymentAuthorizer {

    AuthorizationResponse authorize(AuthorizationRequest request);
}
