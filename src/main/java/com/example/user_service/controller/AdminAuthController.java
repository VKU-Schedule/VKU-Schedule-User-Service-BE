package com.example.user_service.controller;

import com.example.user_service.dto.AdminLoginRequest;
import com.example.user_service.dto.AdminResponse;
import com.example.user_service.dto.CreateAdminRequest;
import com.example.user_service.dto.LoginResponse;
import com.example.user_service.security.CurrentUser;
import com.example.user_service.security.TokenService;
import com.example.user_service.service.AdminService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/admin/auth")
@RequiredArgsConstructor
public class AdminAuthController {

    private final AdminService adminService;
    private final TokenService tokenService;

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody AdminLoginRequest request) {
        try {
            AdminResponse admin = adminService.login(request);
            TokenService.IssuedToken token = tokenService.issue(admin.getId(), TokenService.ROLE_ADMIN,
                    java.util.Map.of("username", admin.getUsername()));
            return ResponseEntity.ok(new LoginResponse<>(admin, token.token(), token.expiresAt()));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody CreateAdminRequest request) {
        try {
            AdminResponse admin = adminService.createAdmin(request);
            return ResponseEntity.ok(admin);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @GetMapping("/admins")
    public ResponseEntity<List<AdminResponse>> getAllAdmins() {
        return ResponseEntity.ok(adminService.getAllAdmins());
    }

    @GetMapping("/admins/{id}")
    public ResponseEntity<?> getAdmin(@PathVariable Long id) {
        try {
            AdminResponse admin = adminService.getAdminById(id);
            return ResponseEntity.ok(admin);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @DeleteMapping("/admins/{id}")
    public ResponseEntity<?> deleteAdmin(
            @PathVariable Long id,
            @RequestHeader(value = CurrentUser.USER_ID_HEADER, required = false) String userId,
            @RequestHeader(value = CurrentUser.ROLE_HEADER, required = false) String role) {
        if (id == CurrentUser.requireAdmin(userId, role)) {
            return ResponseEntity.badRequest().body("Không thể xoá tài khoản đang đăng nhập");
        }
        try {
            adminService.deleteAdmin(id);
            return ResponseEntity.ok("Admin deleted successfully");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @PutMapping("/admins/{id}/toggle-active")
    public ResponseEntity<?> toggleActive(
            @PathVariable Long id,
            @RequestHeader(value = CurrentUser.USER_ID_HEADER, required = false) String userId,
            @RequestHeader(value = CurrentUser.ROLE_HEADER, required = false) String role) {
        if (id == CurrentUser.requireAdmin(userId, role)) {
            return ResponseEntity.badRequest().body("Không thể khoá tài khoản đang đăng nhập");
        }
        try {
            AdminResponse admin = adminService.toggleActive(id);
            return ResponseEntity.ok(admin);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }
}
