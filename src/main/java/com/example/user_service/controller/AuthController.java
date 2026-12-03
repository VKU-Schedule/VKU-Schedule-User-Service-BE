package com.example.user_service.controller;

import com.example.user_service.dto.LoginResponse;
import com.example.user_service.entity.User;
import com.example.user_service.repository.UserRepository;
import com.example.user_service.security.CurrentUser;
import com.example.user_service.security.TokenService;
import com.example.user_service.service.UserService;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Collections;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final UserService userService;
    private final UserRepository userRepository;
    private final TokenService tokenService;
    
    @Value("${spring.security.oauth2.client.registration.google.client-id:}")
    private String googleClientId;

    /** Sinh viên đang đăng nhập (theo X-User-Id do gateway gắn từ JWT). */
    @GetMapping("/user")
    public ResponseEntity<User> getCurrentUser(
            @RequestHeader(value = CurrentUser.USER_ID_HEADER, required = false) String userId,
            @RequestHeader(value = CurrentUser.ROLE_HEADER, required = false) String role) {
        long id = CurrentUser.requireStudent(userId, role);
        return userRepository.findById(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(401).build());
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody Map<String, String> payload) {
        try {
            String credential = payload.get("credential");
            
            if (credential == null || credential.isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("message", "Credential is required"));
            }

            // Verify Google ID token
            GoogleIdTokenVerifier verifier = new GoogleIdTokenVerifier.Builder(
                new NetHttpTransport(), 
                GsonFactory.getDefaultInstance()
            )
            .setAudience(Collections.singletonList(googleClientId))
            .build();

            GoogleIdToken idToken = verifier.verify(credential);
            
            if (idToken == null) {
                return ResponseEntity.status(401)
                    .body(Map.of("message", "Invalid credential"));
            }

            GoogleIdToken.Payload googlePayload = idToken.getPayload();
            String email = googlePayload.getEmail();
            String name = (String) googlePayload.get("name");
            String picture = (String) googlePayload.get("picture");

            // Validate VKU email
            if (email == null || !email.endsWith("@vku.udn.vn")) {
                return ResponseEntity.status(403)
                    .body(Map.of("message", "Chỉ chấp nhận email @vku.udn.vn"));
            }

            // Find or create user
            User user = userService.findOrCreateUser(email, name, picture);
            TokenService.IssuedToken token = tokenService.issue(user.getId(), TokenService.ROLE_STUDENT,
                    Map.of("email", user.getEmail(), "name", user.getName()));
            return ResponseEntity.ok(new LoginResponse<>(user, token.token(), token.expiresAt()));

        } catch (Exception e) {
            log.error("Đăng nhập Google thất bại", e);
            return ResponseEntity.status(500)
                .body(Map.of("message", "Đăng nhập thất bại, vui lòng thử lại"));
        }
    }
}
