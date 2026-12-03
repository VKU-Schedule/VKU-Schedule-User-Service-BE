package com.example.user_service.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

import java.time.Instant;

/**
 * Kết quả đăng nhập: các trường của tài khoản (user hoặc admin) ở cấp ngoài cùng như trước,
 * thêm {@code token} (JWT, gửi lại trong {@code Authorization: Bearer}) và {@code expiresAt}.
 */
public class LoginResponse<T> {

    @JsonUnwrapped
    private final T account;
    private final String token;
    private final Instant expiresAt;

    public LoginResponse(T account, String token, Instant expiresAt) {
        this.account = account;
        this.token = token;
        this.expiresAt = expiresAt;
    }

    public T getAccount() {
        return account;
    }

    public String getToken() {
        return token;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}
