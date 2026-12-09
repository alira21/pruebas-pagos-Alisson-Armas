package com.example.payments.gateway;

import static au.com.dius.pact.consumer.dsl.LambdaDsl.newJsonBody;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import au.com.dius.pact.consumer.MockServer;
import au.com.dius.pact.consumer.dsl.PactDslWithProvider;
import au.com.dius.pact.consumer.junit5.PactConsumerTestExt;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.RequestResponsePact;
import au.com.dius.pact.core.model.annotations.Pact;

/**
 * CONSUMIDOR (checkout-service) define lo que espera de POST /payments/authorize.
 *
 * Pact levanta un servidor simulado con estas interacciones, el cliente real le hace las
 * peticiones y, si todo coincide, se escribe el contrato en
 *   target/pacts/checkout-service-payment-gateway.json
 * Ese archivo es el que el PROVEEDOR verifica (ver PaymentGatewayProviderPactTest).
 *
 * Se usan matchers (stringType, decimalType, regex) en vez de valores fijos para que el
 * contrato exprese la FORMA de los datos y no ate al proveedor a ejemplos concretos.
 */
@ExtendWith(PactConsumerTestExt.class)
@PactTestFor(providerName = PaymentGatewayConsumerPactTest.PROVIDER, pactVersion = PactSpecVersion.V3)
class PaymentGatewayConsumerPactTest {

    static final String PROVIDER = "payment-gateway";
    static final String CONSUMER = "checkout-service";

    private static final Map<String, String> JSON = Map.of("Content-Type", "application/json");

    // ---------------------------------------------------------------- 1. Pago aprobado (200)
    @Pact(consumer = CONSUMER)
    RequestResponsePact authorizeApproved(PactDslWithProvider builder) {
        return builder
                .given("card tok_visa_4111 has sufficient funds")
                .uponReceiving("a request to authorize a payment with sufficient funds")
                    .method("POST")
                    .path("/payments/authorize")
                    .matchHeader("Content-Type", "application/json.*", "application/json")
                    .body(newJsonBody(o -> {
                        o.stringType("merchantId", "M-001");
                        o.decimalType("amount", new BigDecimal("150.00"));
                        o.stringMatcher("currency", "[A-Z]{3}", "USD");
                        o.stringType("cardToken", "tok_visa_4111");
                    }).build())
                .willRespondWith()
                    .status(200)
                    .matchHeader("Content-Type", "application/json.*", "application/json")
                    .body(newJsonBody(o -> {
                        o.stringType("authorizationId", "auth_9f8e7d");
                        o.stringValue("status", "APPROVED");
                    }).build())
                .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "authorizeApproved")
    void autorizaPagoAprobado(MockServer mockServer) {
        AuthorizationResponse response = client(mockServer)
                .authorize(new AuthorizationRequest("M-001", new BigDecimal("150.00"), "USD", "tok_visa_4111"));

        assertThat(response.approved()).isTrue();
        assertThat(response.authorizationId()).isNotBlank();
        assertThat(response.reasonCode()).isNull();
    }

    // ---------------------------------------------------------------- 2. Pago rechazado (200 + DECLINED)
    @Pact(consumer = CONSUMER)
    RequestResponsePact authorizeDeclined(PactDslWithProvider builder) {
        return builder
                .given("card tok_visa_0002 has insufficient funds")
                .uponReceiving("a request to authorize a payment with insufficient funds")
                    .method("POST")
                    .path("/payments/authorize")
                    .matchHeader("Content-Type", "application/json.*", "application/json")
                    .body(newJsonBody(o -> {
                        o.stringType("merchantId", "M-001");
                        o.decimalType("amount", new BigDecimal("9000.00"));
                        o.stringMatcher("currency", "[A-Z]{3}", "USD");
                        o.stringValue("cardToken", "tok_visa_0002");
                    }).build())
                .willRespondWith()
                    .status(200)
                    .matchHeader("Content-Type", "application/json.*", "application/json")
                    .body(newJsonBody(o -> {
                        o.stringType("authorizationId", "auth_1a2b3c");
                        o.stringValue("status", "DECLINED");
                        o.stringValue("reasonCode", "INSUFFICIENT_FUNDS");
                    }).build())
                .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "authorizeDeclined")
    void unRechazoNoEsUnaExcepcion(MockServer mockServer) {
        AuthorizationResponse response = client(mockServer)
                .authorize(new AuthorizationRequest("M-001", new BigDecimal("9000.00"), "USD", "tok_visa_0002"));

        assertThat(response.approved()).isFalse();
        assertThat(response.status()).isEqualTo(AuthorizationStatus.DECLINED);
        assertThat(response.reasonCode()).isEqualTo("INSUFFICIENT_FUNDS");
    }

    // ---------------------------------------------------------------- 3. Petición inválida (400)
    @Pact(consumer = CONSUMER)
    RequestResponsePact authorizeInvalid(PactDslWithProvider builder) {
        return builder
                .uponReceiving("a request to authorize a payment with a negative amount")
                    .method("POST")
                    .path("/payments/authorize")
                    .matchHeader("Content-Type", "application/json.*", "application/json")
                    .body(newJsonBody(o -> {
                        o.stringType("merchantId", "M-001");
                        o.decimalType("amount", new BigDecimal("-10.00"));
                        o.stringMatcher("currency", "[A-Z]{3}", "USD");
                        o.stringType("cardToken", "tok_visa_4111");
                    }).build())
                .willRespondWith()
                    .status(400)
                    .matchHeader("Content-Type", "application/json.*", "application/json")
                    .body(newJsonBody(o -> {
                        o.stringValue("error", "INVALID_REQUEST");
                        o.stringType("message", "amount must be greater than 0");
                    }).build())
                .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "authorizeInvalid")
    void peticionInvalidaLanzaExcepcionConCodigo(MockServer mockServer) {
        PaymentGatewayClient client = client(mockServer);
        AuthorizationRequest request =
                new AuthorizationRequest("M-001", new BigDecimal("-10.00"), "USD", "tok_visa_4111");

        assertThatThrownBy(() -> client.authorize(request))
                .isInstanceOf(InvalidPaymentRequestException.class)
                .extracting(e -> ((InvalidPaymentRequestException) e).getErrorCode())
                .isEqualTo("INVALID_REQUEST");
    }

    private static PaymentGatewayClient client(MockServer mockServer) {
        return new PaymentGatewayClient(mockServer.getUrl(), Duration.ofSeconds(2));
    }
}
