package com.example.user_service.security;

import com.example.user_service.config.SecurityConfig;
import com.example.user_service.repository.AdminRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** /.well-known/* mở không cần token, qua đúng SecurityConfig của service. */
@WebMvcTest(controllers = {JwksController.class, OpenIdConfigurationController.class})
@Import({SecurityConfig.class, JwtKeyProvider.class})
@TestPropertySource(properties = "JWT_ISSUER=https://scheduler-api.graduation.io.vn")
class WellKnownEndpointsTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    AdminRepository adminRepository;

    @Test
    void openIdConfigurationIsPublicAndPointsToJwks() throws Exception {
        mvc.perform(get("/.well-known/openid-configuration"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("$.issuer").value("https://scheduler-api.graduation.io.vn"))
                .andExpect(jsonPath("$.jwks_uri").value("https://scheduler-api.graduation.io.vn/.well-known/jwks.json"))
                .andExpect(jsonPath("$.id_token_signing_alg_values_supported", contains("RS256")))
                .andExpect(jsonPath("$.subject_types_supported", contains("public")))
                .andExpect(jsonPath("$.response_types_supported", contains("id_token")));
    }

    @Test
    void jwksIsPublicAndHasOnlyPublicKey() throws Exception {
        mvc.perform(get("/.well-known/jwks.json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keys", hasSize(1)))
                .andExpect(jsonPath("$.keys[0].kty").value("RSA"))
                .andExpect(jsonPath("$.keys[0].n").exists())
                .andExpect(jsonPath("$.keys[0].d").doesNotExist());
    }

    @Test
    void otherWellKnownPathsStayDenied() throws Exception {
        mvc.perform(get("/.well-known/other"))
                .andExpect(status().isForbidden());
    }

    @Test
    void jwksUriCanBeOverridden() {
        var doc = new OpenIdConfigurationController(
                "https://scheduler-api.graduation.io.vn", "http://user-service:8081/.well-known/jwks.json")
                .openIdConfiguration();
        assertThat(doc.get("issuer")).isEqualTo("https://scheduler-api.graduation.io.vn");
        assertThat(doc.get("jwks_uri")).isEqualTo("http://user-service:8081/.well-known/jwks.json");
    }

    @Test
    void defaultIssuerUnchangedAndTrailingSlashHandled() {
        assertThat(new OpenIdConfigurationController("vku-user-service", "").openIdConfiguration().get("issuer"))
                .isEqualTo("vku-user-service");
        assertThat(new OpenIdConfigurationController("https://example.org/", "").openIdConfiguration().get("jwks_uri"))
                .isEqualTo("https://example.org/.well-known/jwks.json");
    }
}
