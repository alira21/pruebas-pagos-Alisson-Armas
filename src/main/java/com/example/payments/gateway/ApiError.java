package com.example.payments.gateway;

/** Cuerpo de error del gateway: { "error": "INVALID_REQUEST", "message": "..." } */
public record ApiError(String error, String message) {
}
