package com.example.payments.authorization;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.example.payments.gateway.ApiError;
import com.example.payments.gateway.AuthorizationRequest;
import com.example.payments.gateway.AuthorizationResponse;

/** Lado PROVEEDOR del contrato: implementa POST /payments/authorize. */
@RestController
public class AuthorizationController {

    private final PaymentAuthorizer authorizer;

    public AuthorizationController(PaymentAuthorizer authorizer) {
        this.authorizer = authorizer;
    }

    @PostMapping(path = "/payments/authorize",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public AuthorizationResponse authorize(@Valid @RequestBody AuthorizationRequest request) {
        return authorizer.authorize(request);
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiError invalid(Exception e) {
        String message = e instanceof MethodArgumentNotValidException m && m.getFieldError() != null
                ? m.getFieldError().getField() + " " + m.getFieldError().getDefaultMessage()
                : "Cuerpo de la petición inválido";
        return new ApiError("INVALID_REQUEST", message);
    }
}
