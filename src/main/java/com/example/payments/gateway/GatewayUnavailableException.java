package com.example.payments.gateway;

/** El gateway no respondió a tiempo, devolvió 5xx o una respuesta ilegible. Es reintentable. */
public class GatewayUnavailableException extends RuntimeException {

    public GatewayUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
