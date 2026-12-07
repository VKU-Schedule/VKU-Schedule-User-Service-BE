package com.example.user_service.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Xác thực nằm ở API Gateway: gateway kiểm JWT, phân quyền theo path, rồi gắn X-User-Id / X-User-Role.
 * Service này không giữ session; quyền theo từng bản ghi (lịch của ai, admin còn hoạt động không)
 * kiểm trong controller / {@link com.example.user_service.security.AdminAccessInterceptor}.
 * CORS cũng do gateway xử lý.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable())
            .formLogin(form -> form.disable())
            .httpBasic(basic -> basic.disable())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/api/admin/**", "/api/student/**", "/api/auth/**").permitAll()
                .requestMatchers("/.well-known/jwks.json", "/.well-known/openid-configuration").permitAll()
                // Tìm môn (Meilisearch): chỉ đọc
                .requestMatchers(HttpMethod.GET, "/api/courses/search", "/api/courses/search/**").permitAll()
                // Lỗi trong controller trả JSON thay vì 403 rỗng
                .requestMatchers("/error").permitAll()
                .anyRequest().denyAll()
            );

        return http.build();
    }
}
