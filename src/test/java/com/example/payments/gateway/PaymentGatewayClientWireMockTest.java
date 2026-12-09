package com.example.payments.gateway;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.badRequest;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;

/**
 * WireMock simula el gateway para probar lo que un contrato NO cubre bien:
 * errores de red, timeouts, 5xx, cuerpos corruptos y la forma exacta de la petición enviada.
 * (Pact = "¿hablamos el mismo idioma?"; WireMock = "¿mi cliente se comporta bien cuando el otro falla?")
 */
class PaymentGatewayClientWireMockTest {

    private static final String PATH = "/payments/authorize";
    private static final Duration TIMEOUT = Duration.ofMillis(500);

    @RegisterExtension
    static WireMockExtension gateway = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    private PaymentGatewayClient client;

    private final AuthorizationRequest request =
            new AuthorizationRequest("M-001", new BigDecimal("150.00"), "USD", "tok_visa_4111");

    @BeforeEach
    void setUp() {
        client = new PaymentGatewayClient(gateway.baseUrl(), TIMEOUT);
    }

    @Test
    @DisplayName("200 APPROVED: envía el JSON y cabeceras correctos y mapea la respuesta")
    void aprobado() {
        gateway.stubFor(post(urlEqualTo(PATH))
                .withHeader("Content-Type", containing("application/json"))
                .withRequestBody(equalToJson("""
                        {"merchantId":"M-001","amount":150.00,"currency":"USD","cardToken":"tok_visa_4111"}
                        """))
                .willReturn(okJson("""
                        {"authorizationId":"auth_123","status":"APPROVED"}
                        """)));

        AuthorizationResponse response = client.authorize(request);

        assertThat(response).isEqualTo(new AuthorizationResponse("auth_123", AuthorizationStatus.APPROVED, null));
        gateway.verify(1, postRequestedFor(urlEqualTo(PATH))
                .withHeader("Accept", containing("application/json")));
    }

    @Test
    @DisplayName("200 DECLINED: un rechazo se devuelve como resultado, no como excepción")
    void rechazado() {
        gateway.stubFor(post(PATH).willReturn(okJson("""
                {"authorizationId":"auth_456","status":"DECLINED","reasonCode":"INSUFFICIENT_FUNDS"}
                """)));

        AuthorizationResponse response = client.authorize(request);

        assertThat(response.approved()).isFalse();
        assertThat(response.reasonCode()).isEqualTo("INSUFFICIENT_FUNDS");
    }

    @Test
    @DisplayName("Tolera campos nuevos en la respuesta (lector tolerante)")
    void toleraCamposDesconocidos() {
        gateway.stubFor(post(PATH).willReturn(okJson("""
                {"authorizationId":"auth_1","status":"APPROVED","riskScore":12,"network":"VISA"}
                """)));

        assertThat(client.authorize(request).approved()).isTrue();
    }

    @Test
    @DisplayName("400 con cuerpo JSON → InvalidPaymentRequestException con el código del gateway")
    void peticionInvalida() {
        gateway.stubFor(post(PATH).willReturn(badRequest()
                .withHeader("Content-Type", "application/json")
                .withBody("""
                        {"error":"INVALID_CURRENCY","message":"currency not supported"}
                        """)));

        assertThatThrownBy(() -> client.authorize(request))
                .isInstanceOf(InvalidPaymentRequestException.class)
                .hasMessage("currency not supported")
                .extracting(e -> ((InvalidPaymentRequestException) e).getErrorCode())
                .isEqualTo("INVALID_CURRENCY");
    }

    @Test
    @DisplayName("400 con cuerpo no-JSON → código UNKNOWN")
    void peticionInvalidaSinJson() {
        gateway.stubFor(post(PATH).willReturn(badRequest().withBody("Bad Request")));

        assertThatThrownBy(() -> client.authorize(request))
                .isInstanceOf(InvalidPaymentRequestException.class)
                .extracting(e -> ((InvalidPaymentRequestException) e).getErrorCode())
                .isEqualTo("UNKNOWN");
    }

    @ParameterizedTest(name = "HTTP {0} → GatewayUnavailableException")
    @ValueSource(ints = {500, 502, 503, 504})
    void errores5xx(int status) {
        gateway.stubFor(post(PATH).willReturn(aResponse().withStatus(status)));

        assertThatThrownBy(() -> client.authorize(request))
                .isInstanceOf(GatewayUnavailableException.class)
                .hasMessageContaining(String.valueOf(status));
    }

    @Test
    @DisplayName("Respuesta más lenta que el timeout → GatewayUnavailableException")
    void timeout() {
        gateway.stubFor(post(PATH).willReturn(okJson("""
                {"authorizationId":"auth_1","status":"APPROVED"}
                """).withFixedDelay(1_500)));

        long start = System.nanoTime();
        assertThatThrownBy(() -> client.authorize(request))
                .isInstanceOf(GatewayUnavailableException.class)
                .hasMessageContaining("a tiempo");
        long elapsedMs = Duration.ofNanos(System.nanoTime() - start).toMillis();

        assertThat(elapsedMs).as("debe cortar cerca del timeout, no esperar los 1.5 s").isLessThan(1_400);
    }

    @ParameterizedTest(name = "Falla de red {0} → GatewayUnavailableException")
    @EnumSource(value = Fault.class, names = {"CONNECTION_RESET_BY_PEER", "EMPTY_RESPONSE", "MALFORMED_RESPONSE_CHUNK"})
    void fallasDeRed(Fault fault) {
        gateway.stubFor(post(PATH).willReturn(aResponse().withFault(fault)));

        assertThatThrownBy(() -> client.authorize(request))
                .isInstanceOf(GatewayUnavailableException.class);
    }

    @Test
    @DisplayName("200 con JSON corrupto → GatewayUnavailableException")
    void jsonCorrupto() {
        gateway.stubFor(post(PATH).willReturn(okJson("{not-json")));

        assertThatThrownBy(() -> client.authorize(request))
                .isInstanceOf(GatewayUnavailableException.class);
    }

    @Test
    @DisplayName("200 con estado desconocido → GatewayUnavailableException (no se asume aprobación)")
    void estadoDesconocido() {
        gateway.stubFor(post(PATH).willReturn(okJson("""
                {"authorizationId":"auth_1","status":"PENDING_REVIEW"}
                """)));

        assertThatThrownBy(() -> client.authorize(request))
                .isInstanceOf(GatewayUnavailableException.class);
    }

    @Test
    @DisplayName("No reintenta solo: un 503 produce exactamente una llamada (evita cobros duplicados)")
    void noReintenta() {
        gateway.stubFor(post(PATH).willReturn(aResponse().withStatus(503)));

        assertThatThrownBy(() -> client.authorize(request)).isInstanceOf(GatewayUnavailableException.class);

        gateway.verify(1, postRequestedFor(urlEqualTo(PATH))
                .withRequestBody(equalToJson("{\"cardToken\":\"tok_visa_4111\"}", true, true))
                .withHeader("Content-Type", containing("application/json")));
    }
}
