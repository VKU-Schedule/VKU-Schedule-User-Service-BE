package com.example.user_service.security;

import com.example.user_service.repository.AdminRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Mọi /api/admin/** (trừ đăng nhập) cần danh tính ADMIN từ gateway, và admin đó phải còn tồn tại và đang hoạt động:
 * token của admin đã bị xoá / khoá bị từ chối ngay, không đợi token hết hạn.
 */
@Component
public class AdminAccessInterceptor implements HandlerInterceptor {

    private final AdminRepository adminRepository;

    public AdminAccessInterceptor(AdminRepository adminRepository) {
        this.adminRepository = adminRepository;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        long adminId = CurrentUser.requireAdmin(
                request.getHeader(CurrentUser.USER_ID_HEADER), request.getHeader(CurrentUser.ROLE_HEADER));
        boolean active = adminRepository.findById(adminId)
                .map(admin -> Boolean.TRUE.equals(admin.getIsActive()))
                .orElse(false);
        if (!active) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Tài khoản admin không còn hoạt động");
        }
        return true;
    }
}
