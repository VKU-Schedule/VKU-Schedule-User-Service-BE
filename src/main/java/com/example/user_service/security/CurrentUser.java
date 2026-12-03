package com.example.user_service.security;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Danh tính do API Gateway gắn sau khi kiểm JWT: {@code X-User-Id} (= claim sub) và {@code X-User-Role}.
 * Gateway xoá các header này nếu client tự gửi, nên service chỉ cần tin chúng khi được gọi qua gateway
 * (port của service chỉ mở trên 127.0.0.1, xem docker-compose.yml).
 */
public final class CurrentUser {

    public static final String USER_ID_HEADER = "X-User-Id";
    public static final String ROLE_HEADER = "X-User-Role";

    private CurrentUser() {
    }

    /** Id của sinh viên đang đăng nhập; 401 nếu request không mang danh tính sinh viên. */
    public static long requireStudent(String userId, String role) {
        return require(userId, role, TokenService.ROLE_STUDENT);
    }

    public static long requireAdmin(String userId, String role) {
        return require(userId, role, TokenService.ROLE_ADMIN);
    }

    private static long require(String userId, String role, String expectedRole) {
        if (userId == null || userId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        if (!expectedRole.equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Không có quyền");
        }
        try {
            return Long.parseLong(userId);
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Danh tính không hợp lệ");
        }
    }
}
