package com.example.user_service.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * OpenID discovery document tối thiểu. JWT authorizer của AWS API Gateway tìm public key qua
 * {@code {issuer}/.well-known/openid-configuration} rồi đọc {@code jwks_uri}.
 * <p>
 * {@code JWT_ISSUER} phải là URL công khai mà API trả về endpoint này (trên AWS:
 * {@code https://scheduler-api.graduation.io.vn}). {@code JWT_JWKS_URI} mặc định là
 * {@code ${JWT_ISSUER}/.well-known/jwks.json}.
 */
@RestController
public class OpenIdConfigurationController {

    private final Map<String, Object> document;

    public OpenIdConfigurationController(@Value("${JWT_ISSUER:vku-user-service}") String issuer,
                                         @Value("${JWT_JWKS_URI:}") String jwksUri) {
        String trimmedIssuer = issuer.endsWith("/") ? issuer.substring(0, issuer.length() - 1) : issuer;
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("issuer", issuer);
        doc.put("jwks_uri", jwksUri == null || jwksUri.isBlank()
                ? trimmedIssuer + "/.well-known/jwks.json"
                : jwksUri);
        doc.put("id_token_signing_alg_values_supported", List.of("RS256"));
        doc.put("subject_types_supported", List.of("public"));
        doc.put("response_types_supported", List.of("id_token"));
        this.document = Map.copyOf(doc);
    }

    @GetMapping(value = "/.well-known/openid-configuration", produces = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> openIdConfiguration() {
        return document;
    }
}
