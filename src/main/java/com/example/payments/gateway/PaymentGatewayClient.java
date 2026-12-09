package com.example.payments.gateway;

import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;

import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Cliente HTTP (consumidor) del gateway de pagos.
 *
 * Mapeo de respuestas:
 *   200          → AuthorizationResponse (APPROVED o DECLINED; un rechazo NO es excepción)
 *   400          → InvalidPaymentRequestException (con el código de error del gateway)
 *   5xx          → GatewayUnavailableException
 *   timeout / IO / cuerpo ilegible → GatewayUnavailableException
 */
public class PaymentGatewayClient {

    static final String AUTHORIZE_PATH = "/payments/authorize";

    private final RestClient restClient;
    private final ObjectMapper objectMapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    public PaymentGatewayClient(String baseUrl, Duration timeout) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(timeout)
                .version(HttpClient.Version.HTTP_1_1)
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(timeout);

        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .build();
    }

    public AuthorizationResponse authorize(AuthorizationRequest request) {
        try {
            AuthorizationResponse response = restClient.post()
                    .uri(AUTHORIZE_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .onStatus(HttpStatusCode::is4xxClientError, (req, res) -> {
                        ApiError error = readError(res.getBody().readAllBytes());
                        throw new InvalidPaymentRequestException(error.error(), error.message());
                    })
                    .onStatus(HttpStatusCode::is5xxServerError, (req, res) -> {
                        throw new GatewayUnavailableException(
                                "Gateway respondió " + res.getStatusCode().value(), null);
                    })
                    .body(AuthorizationResponse.class);
            if (response == null || response.status() == null) {
                throw new GatewayUnavailableException("Respuesta vacía del gateway", null);
            }
            return response;
        } catch (InvalidPaymentRequestException | GatewayUnavailableException e) {
            throw e;
        } catch (ResourceAccessException e) {
            throw new GatewayUnavailableException("Gateway inaccesible o sin respuesta a tiempo", e);
        } catch (RestClientException e) {
            throw new GatewayUnavailableException("Respuesta del gateway ilegible", e);
        }
    }

    private ApiError readError(byte[] body) {
        try {
            return objectMapper.readValue(body, ApiError.class);
        } catch (IOException e) {
            return new ApiError("UNKNOWN", new String(body));
        }
    }
}
