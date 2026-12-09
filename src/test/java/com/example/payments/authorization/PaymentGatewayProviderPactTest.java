package com.example.payments.authorization;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.example.payments.gateway.AuthorizationResponse;
import com.example.payments.gateway.AuthorizationStatus;

import au.com.dius.pact.provider.junit5.HttpTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import au.com.dius.pact.provider.spring.junit5.PactVerificationSpringProvider;

/**
 * PROVEEDOR (payment-gateway) verifica que cumple el contrato del consumidor.
 *
 * Pact reproduce cada interacción del archivo src/test/resources/pacts/*.json contra la app
 * real (controlador + validación + serialización JSON) levantada en un puerto aleatorio.
 * Solo se simula la lógica de negocio (PaymentAuthorizer) para preparar cada "provider state".
 *
 * En un equipo real el contrato se publica en un Pact Broker y el proveedor lo descarga con
 * @PactBroker en lugar de @PactFolder.
 */
@Provider("payment-gateway")
@PactFolder("pacts")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PaymentGatewayProviderPactTest {

    @LocalServerPort
    int port;

    @MockitoBean
    PaymentAuthorizer authorizer;

    @BeforeEach
    void target(PactVerificationContext context) {
        context.setTarget(new HttpTestTarget("localhost", port));
    }

    @TestTemplate
    @ExtendWith(PactVerificationSpringProvider.class)
    void verificaElContrato(PactVerificationContext context) {
        context.verifyInteraction();
    }

    @State("card tok_visa_4111 has sufficient funds")
    void fondosSuficientes() {
        when(authorizer.authorize(any()))
                .thenReturn(new AuthorizationResponse("auth_9f8e7d", AuthorizationStatus.APPROVED, null));
    }

    @State("card tok_visa_0002 has insufficient funds")
    void fondosInsuficientes() {
        when(authorizer.authorize(any()))
                .thenReturn(new AuthorizationResponse("auth_1a2b3c", AuthorizationStatus.DECLINED,
                        "INSUFFICIENT_FUNDS"));
    }
}
