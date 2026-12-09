package com.example.payments.gateway;

/** El gateway rechazó la petición por inválida (HTTP 400). No es reintentable. */
public class InvalidPaymentRequestException extends RuntimeException {

    private final String errorCode;

    public InvalidPaymentRequestException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
