package com.example.payments.gateway;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class GatewayClientConfig {

    @Bean
    PaymentGatewayClient paymentGatewayClient(@Value("${gateway.base-url}") String baseUrl,
                                              @Value("${gateway.timeout}") Duration timeout) {
        return new PaymentGatewayClient(baseUrl, timeout);
    }
}
