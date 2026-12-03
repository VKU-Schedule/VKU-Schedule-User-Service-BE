package com.example.user_service.config;

import org.springframework.boot.web.client.RestTemplateCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RequestIdConfig {

    /** Mọi RestTemplate dựng từ RestTemplateBuilder chuyển tiếp X-Request-Id sang service được gọi. */
    @Bean
    public RestTemplateCustomizer requestIdRestTemplateCustomizer() {
        return restTemplate -> restTemplate.getInterceptors().add(new RequestIdInterceptor());
    }
}
