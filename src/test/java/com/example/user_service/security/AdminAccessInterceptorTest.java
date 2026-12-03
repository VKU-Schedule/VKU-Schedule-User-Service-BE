package com.example.user_service.security;

import com.example.user_service.entity.Admin;
import com.example.user_service.repository.AdminRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AdminAccessInterceptorTest {

    private final AdminRepository repository = mock(AdminRepository.class);
    private final AdminAccessInterceptor interceptor = new AdminAccessInterceptor(repository);

    private boolean call(String userId, String role) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/admin/statistics");
        if (userId != null) request.addHeader(CurrentUser.USER_ID_HEADER, userId);
        if (role != null) request.addHeader(CurrentUser.ROLE_HEADER, role);
        return interceptor.preHandle(request, new MockHttpServletResponse(), new Object());
    }

    private static Admin admin(boolean active) {
        Admin admin = new Admin();
        admin.setId(1L);
        admin.setIsActive(active);
        return admin;
    }

    @Test
    void allowsActiveAdmin() {
        when(repository.findById(1L)).thenReturn(Optional.of(admin(true)));
        assertThat(call("1", "ADMIN")).isTrue();
    }

    @Test
    void rejectsMissingIdentity() {
        assertThatThrownBy(() -> call(null, null))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED));
    }

    @Test
    void rejectsStudent() {
        assertThatThrownBy(() -> call("1", "STUDENT"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void rejectsDisabledOrDeletedAdmin() {
        when(repository.findById(1L)).thenReturn(Optional.of(admin(false)));
        when(repository.findById(2L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> call("1", "ADMIN")).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> call("2", "ADMIN")).isInstanceOf(ResponseStatusException.class);
    }
}
